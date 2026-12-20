package app.mybandlock

import android.content.Context
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

internal data class Profile(
    val ssid: String,
    val bssids: Set<String>,
    val security: Security,
    val created: Long,
    val remembered: Boolean
)

/** Called serially on an IO dispatcher. The password is never part of the UI model. */
internal class ProfileStore(context: Context) {
    private val file = AtomicFile(File(context.noBackupFilesDir, "profile"))
    private val cipher = CredentialCipher()
    private val contextId = "mybandlock/metadata/1"

    fun save(profile: Profile, password: String) {
        val metadata = JSONObject()
            .put("ssid", profile.ssid)
            .put("bssids", JSONArray(profile.bssids.toList()))
            .put("security", profile.security.name)
            .put("created", profile.created)
            .put("remembered", profile.remembered)
        val sealed = cipher.encrypt(metadata.toString().encodeToByteArray(), contextId)
        val record = JSONObject().put("metadata", sealed)
        if (profile.remembered) {
            require(profile.security != Security.OPEN && password.isNotEmpty())
            record.put("secret", cipher.encrypt(password.encodeToByteArray(), "secret/$sealed"))
        }
        val stream = file.startWrite()
        try {
            stream.write(record.toString().encodeToByteArray())
            file.finishWrite(stream)
        } catch (failure: Exception) {
            file.failWrite(stream)
            throw failure
        }
        check(load() == profile)
    }

    private fun read() = JSONObject(file.readFully().decodeToString())

    private fun decode(record: JSONObject): Profile {
        val bytes = cipher.decrypt(record.getString("metadata"), contextId)
        val json = try { JSONObject(bytes.decodeToString()) } finally { bytes.fill(0) }
        val addresses = json.getJSONArray("bssids")
        return Profile(
            json.getString("ssid"),
            (0 until addresses.length()).map { addresses.getString(it) }.toSet(),
            Security.valueOf(json.getString("security")),
            json.getLong("created"),
            json.getBoolean("remembered")
        )
    }

    fun load(): Profile? = if (file.baseFile.exists()) decode(read()) else null

    // Only explicit reapplication of this exact authenticated profile can retrieve the secret.
    fun passwordFor(profile: Profile): String {
        val record = read()
        require(profile.remembered && decode(record) == profile)
        val sealed = record.getString("metadata")
        val bytes = cipher.decrypt(record.getString("secret"), "secret/$sealed")
        return try { bytes.decodeToString() } finally { bytes.fill(0) }
    }

    fun clear() {
        try {
            cipher.destroy()
        } finally {
            file.delete()
            check(!file.baseFile.exists())
        }
    }
}
