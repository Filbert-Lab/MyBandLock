package app.mybandlock

import android.content.Context
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

internal data class NetworkProfile(
    val ssid: String,
    val allowedBssids: Set<String>,
    val targetBand: TargetBand,
    val fallbackMode: FallbackMode,
    val security: Security,
    val created: Long,
    val remembered: Boolean
)

internal data class StoredConfig(
    val lockEnabled: Boolean = true,
    val profiles: List<NetworkProfile> = emptyList()
)

/**
 * Encrypted local store for profiles and opt-in credentials.
 * Passwords never leave this class into UI state and are bound to the encrypted config blob via AAD.
 */
internal class ProfileStore(context: Context) {
    private val file = AtomicFile(File(context.noBackupFilesDir, "profile"))
    private val cipher = CredentialCipher()
    private val v1ContextId = "mybandlock/metadata/1"
    private val v2ContextId = "mybandlock/metadata/2"

    @Synchronized
    fun load(): StoredConfig {
        if (!file.baseFile.exists()) return StoredConfig()
        val record = readRaw()
        return decode(record)
    }

    @Synchronized
    fun saveProfile(profile: NetworkProfile, password: String?, lockEnabled: Boolean? = null) {
        val existingRecord = if (file.baseFile.exists()) runCatching { readRaw() }.getOrNull() else null
        val existingConfig = existingRecord?.let { runCatching { decode(it) }.getOrNull() } ?: StoredConfig()
        val existingPasswords = extractPasswords(existingRecord, existingConfig)

        val nextProfiles = existingConfig.profiles.filterNot { it.ssid == profile.ssid } + profile
        val nextConfig = StoredConfig(
            lockEnabled = lockEnabled ?: existingConfig.lockEnabled,
            profiles = nextProfiles
        )
        val nextPasswords = existingPasswords.toMutableMap()
        if (profile.remembered && profile.security != Security.OPEN) {
            val resolvedPassword = password ?: existingPasswords[profile.ssid]
            require(!resolvedPassword.isNullOrEmpty())
            nextPasswords[profile.ssid] = resolvedPassword
        } else {
            nextPasswords.remove(profile.ssid)
        }
        writeConfig(nextConfig, nextPasswords)
    }

    @Synchronized
    fun updateProfile(ssid: String, transform: (NetworkProfile) -> NetworkProfile) {
        if (!file.baseFile.exists()) return
        val record = readRaw()
        val current = decode(record)
        val passwords = extractPasswords(record, current).toMutableMap()
        val nextProfiles = current.profiles.map { if (it.ssid == ssid) transform(it) else it }
        nextProfiles.forEach { if (!it.remembered) passwords.remove(it.ssid) }
        writeConfig(current.copy(profiles = nextProfiles), passwords)
    }

    @Synchronized
    fun setLockEnabled(enabled: Boolean) {
        if (!file.baseFile.exists()) return
        val record = readRaw()
        val current = decode(record)
        if (current.lockEnabled == enabled) return
        val passwords = extractPasswords(record, current)
        writeConfig(current.copy(lockEnabled = enabled), passwords)
    }

    @Synchronized
    fun removeProfile(ssid: String) {
        if (!file.baseFile.exists()) return
        val record = readRaw()
        val current = decode(record)
        val remaining = current.profiles.filterNot { it.ssid == ssid }
        if (remaining.isEmpty()) {
            clear()
            return
        }
        val passwords = extractPasswords(record, current).toMutableMap()
        passwords.remove(ssid)
        writeConfig(current.copy(profiles = remaining), passwords)
    }

    @Synchronized
    fun passwordFor(profile: NetworkProfile): String? {
        if (profile.security == Security.OPEN) return ""
        if (!profile.remembered || !file.baseFile.exists()) return null
        val record = readRaw()
        val decoded = decode(record)
        val index = decoded.profiles.indexOfFirst { it.ssid == profile.ssid }
        require(index >= 0 && decoded.profiles[index] == profile && decoded.profiles[index].remembered)
        return decryptPassword(record, index, profile.ssid)
    }

    @Synchronized
    fun clear() {
        try {
            cipher.destroy()
        } finally {
            file.delete()
            check(!file.baseFile.exists())
        }
    }

    private fun writeConfig(config: StoredConfig, passwords: Map<String, String>) {
        if (config.profiles.isEmpty()) {
            clear()
            return
        }
        val profilesJson = JSONArray()
        for (p in config.profiles) {
            profilesJson.put(
                JSONObject()
                    .put("ssid", p.ssid)
                    .put("bssids", JSONArray(p.allowedBssids.map { it.lowercase() }))
                    .put("targetBand", p.targetBand.name)
                    .put("fallbackMode", p.fallbackMode.name)
                    .put("security", p.security.name)
                    .put("created", p.created)
                    .put("remembered", p.remembered)
            )
        }
        val metadata = JSONObject()
            .put("version", 2)
            .put("lockEnabled", config.lockEnabled)
            .put("profiles", profilesJson)
        val sealed = cipher.encrypt(metadata.toString().encodeToByteArray(), v2ContextId)
        val secrets = JSONObject()
        config.profiles.forEachIndexed { idx, p ->
            if (p.remembered && p.security != Security.OPEN) {
                val pw = passwords[p.ssid]
                require(!pw.isNullOrEmpty())
                secrets.put(idx.toString(), cipher.encrypt(pw.encodeToByteArray(), indexedSecretAad(idx, sealed)))
            }
        }
        val record = JSONObject()
            .put("version", 2)
            .put("metadata", sealed)
        if (secrets.length() > 0) {
            record.put("secrets", secrets)
        }
        val stream = file.startWrite()
        try {
            stream.write(record.toString().encodeToByteArray())
            file.finishWrite(stream)
        } catch (failure: Exception) {
            file.failWrite(stream)
            throw failure
        }
        check(decode(readRaw()) == config)
    }

    private fun readRaw() = JSONObject(file.readFully().decodeToString())

    private fun decode(record: JSONObject): StoredConfig {
        val version = record.optInt("version", 1)
        val sealed = record.getString("metadata")
        if (version == 1) {
            val bytes = cipher.decrypt(sealed, v1ContextId)
            val json = try { JSONObject(bytes.decodeToString()) } finally { bytes.fill(0) }
            val addresses = json.getJSONArray("bssids")
            val bssids = (0 until addresses.length()).map { addresses.getString(it).lowercase() }.toSet()
            val security = Security.valueOf(json.getString("security"))
            val profile = NetworkProfile(
                ssid = json.getString("ssid"),
                allowedBssids = bssids,
                targetBand = TargetBand.FAST_FIRST,
                fallbackMode = FallbackMode.SAFE_FALLBACK,
                security = security,
                created = json.getLong("created"),
                remembered = json.getBoolean("remembered")
            )
            return StoredConfig(lockEnabled = true, profiles = listOf(profile))
        }
        val bytes = cipher.decrypt(sealed, v2ContextId)
        val json = try { JSONObject(bytes.decodeToString()) } finally { bytes.fill(0) }
        val list = json.getJSONArray("profiles")
        val profiles = (0 until list.length()).map { idx ->
            val obj = list.getJSONObject(idx)
            val addresses = obj.getJSONArray("bssids")
            NetworkProfile(
                ssid = obj.getString("ssid"),
                allowedBssids = (0 until addresses.length()).map { addresses.getString(it).lowercase() }.toSet(),
                targetBand = TargetBand.valueOf(obj.getString("targetBand")),
                fallbackMode = FallbackMode.valueOf(obj.getString("fallbackMode")),
                security = Security.valueOf(obj.getString("security")),
                created = obj.getLong("created"),
                remembered = obj.getBoolean("remembered")
            )
        }
        return StoredConfig(
            lockEnabled = json.optBoolean("lockEnabled", true),
            profiles = profiles
        )
    }

    private fun extractPasswords(record: JSONObject?, config: StoredConfig): Map<String, String> {
        if (record == null) return emptyMap()
        val result = mutableMapOf<String, String>()
        config.profiles.forEachIndexed { idx, p ->
            if (p.remembered && p.security != Security.OPEN) {
                decryptPassword(record, idx, p.ssid)?.let { result[p.ssid] = it }
            }
        }
        return result
    }

    private fun decryptPassword(record: JSONObject, index: Int, ssid: String): String? {
        val version = record.optInt("version", 1)
        val sealed = record.getString("metadata")
        if (version == 1) {
            val encoded = record.optString("secret", "").ifEmpty { return null }
            val bytes = cipher.decrypt(encoded, "secret/$sealed")
            return try { bytes.decodeToString() } finally { bytes.fill(0) }
        }
        val secrets = record.optJSONObject("secrets") ?: return null
        val indexed = secrets.optString(index.toString(), "")
        val (encoded, aad) = if (indexed.isNotEmpty()) {
            indexed to indexedSecretAad(index, sealed)
        } else {
            val legacy = secrets.optString(ssid, "").ifEmpty { return null }
            legacy to "secret/$ssid/$sealed"
        }
        val bytes = cipher.decrypt(encoded, aad)
        return try { bytes.decodeToString() } finally { bytes.fill(0) }
    }

    private fun indexedSecretAad(index: Int, sealed: String) = "secret/$index/$sealed"
}
