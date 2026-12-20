package app.mybandlock

import android.view.View
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy

@Composable
internal fun ConfigureDialog(
    draft: ConfigureDraft,
    busy: Boolean,
    chooseBand: (TargetBand) -> Unit,
    chooseFallback: (FallbackMode) -> Unit,
    chooseSecurity: (Security) -> Unit,
    close: () -> Unit,
    save: (String, Boolean) -> Unit
) {
    val mode = draft.security
    val colors = MaterialTheme.colorScheme
    val tokens = LocalBandTokens.current
    var expanded by remember { mutableStateOf(false) }
    // Explicitly avoid rememberSaveable, including rememberTextFieldState's automatic saver.
    val password = remember(mode) { TextFieldState() }
    var activeBackground by remember(draft.ssid, draft.selectedBssids) { mutableStateOf(true) }
    var acceptOpen by remember(mode) { mutableStateOf(false) }
    DisposableEffect(password) { onDispose { password.clearText() } }

    AlertDialog(
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
        onDismissRequest = close,
        shape = RoundedCornerShape(28.dp),
        containerColor = colors.surface,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Atur kunci Wi-Fi", style = MaterialTheme.typography.titleLarge)
                Text(
                    draft.ssid.displayName(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant
                )
            }
        },
        text = {
            // The dialog owns a separate window from MainActivity.
            val dialogView = LocalView.current
            SideEffect {
                dialogView.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
            }
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Hint(
                    if (draft.selectedBssids.isEmpty()) {
                        "Otomatis memilih titik akses terkuat pada band target dan melakukan smart roaming antar node mesh."
                    } else {
                        "Membatasi kunci pada ${draft.selectedBssids.size} BSSID pilihan."
                    }
                )

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Target band", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Medium)
                    SegmentedPillBar(
                        options = draft.availableBands,
                        selected = draft.targetBand,
                        label = { it.shortLabel },
                        enabled = !busy,
                        onSelect = chooseBand
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Saat sinyal target hilang", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Medium)
                    SegmentedPillBar(
                        options = FallbackMode.entries,
                        selected = draft.fallbackMode,
                        label = { it.label },
                        enabled = !busy,
                        onSelect = chooseFallback
                    )
                    Hint(
                        if (draft.targetBand == TargetBand.FIVE_ONLY && draft.fallbackMode == FallbackMode.STRICT)
                            "Kunci latar belakang mencoba kembali ke 5 GHz meski sinyal lemah. Wi-Fi bisa terputus. Jika gagal, percobaan dijeda 1, 3, lalu 10 menit. Android tetap menentukan koneksi."
                        else draft.fallbackMode.description
                    )
                }

                Box {
                    OutlinedButton(
                        onClick = { expanded = true },
                        shape = CircleShape,
                        border = BorderStroke(0.8.dp, tokens.hairline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) {
                        Text(
                            "Keamanan  ·  ${mode.label}",
                            Modifier.weight(1f),
                            color = colors.onSurface
                        )
                        ChevronDownGlyph(color = colors.onSurfaceVariant, size = 16.dp)
                    }
                    DropdownMenu(expanded, { expanded = false }) {
                        draft.availableModes.forEach { option ->
                            DropdownMenuItem(
                                text = { Text(option.label) },
                                onClick = { expanded = false; chooseSecurity(option) }
                            )
                        }
                    }
                }

                if (mode == Security.OPEN) {
                    Hint("Jaringan terbuka tidak mengenkripsi lalu lintas Wi-Fi. Hanya lanjutkan jika jaringan ini tepercaya.")
                    OptionRow(acceptOpen, { acceptOpen = it }, "Saya memahami risikonya")
                } else {
                    SecureTextField(
                        state = password,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        textObfuscationMode = TextObfuscationMode.Hidden,
                        label = { Text("Sandi Wi-Fi") },
                        supportingText = { Text("8–63 karakter ASCII") }
                    )
                    if (draft.selectedBssids.isNotEmpty()) {
                        OptionRow(
                            activeBackground,
                            { activeBackground = it },
                            "Kunci aktif latar belakang & simpan sandi terenkripsi"
                        )
                    }
                    Hint(
                        if (activeBackground || draft.selectedBssids.isEmpty()) {
                            "Sandi dienkripsi lokal dengan Android Keystore agar pemulihan dari 2,4 GHz, smart roaming, dan fallback berjalan otomatis. Dihapus total saat Unlock."
                        } else {
                            "Mode saran statis: sandi tidak disimpan di aplikasi, tetapi pemulihan otomatis saat firmware pindah ke 2,4 GHz tidak aktif."
                        }
                    )
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = close,
                shape = CircleShape,
                modifier = Modifier.heightIn(min = 48.dp)
            ) { Text("Batal") }
        },
        confirmButton = {
            Button(
                onClick = {
                    val effectiveActive = activeBackground || draft.selectedBssids.isEmpty()
                    save(password.text.toString(), effectiveActive)
                    password.clearText()
                },
                shape = CircleShape,
                enabled = !busy && validPassword(mode, password.text) &&
                    (mode != Security.OPEN || acceptOpen),
                modifier = Modifier.heightIn(min = 48.dp)
            ) { Text("Aktifkan kunci", maxLines = 1) }
        }
    )
}

@Composable
internal fun RetypePasswordDialog(
    profile: NetworkProfile,
    busy: Boolean,
    close: () -> Unit,
    submit: (String) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val password = remember(profile.ssid) { TextFieldState() }
    DisposableEffect(password) { onDispose { password.clearText() } }

    AlertDialog(
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
        onDismissRequest = close,
        shape = RoundedCornerShape(28.dp),
        containerColor = colors.surface,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Perbarui sandi Wi-Fi", style = MaterialTheme.typography.titleLarge)
                Text(
                    profile.ssid.displayName(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant
                )
            }
        },
        text = {
            val dialogView = LocalView.current
            SideEffect {
                dialogView.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
            }
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Hint("Ketik ulang sandi Wi-Fi yang benar (peka huruf besar/kecil). Sandi disimpan terenkripsi lokal via Android Keystore.")
                SecureTextField(
                    state = password,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    textObfuscationMode = TextObfuscationMode.Hidden,
                    label = { Text("Sandi Wi-Fi baru") },
                    supportingText = { Text("8–63 karakter ASCII") }
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = close,
                shape = CircleShape,
                modifier = Modifier.heightIn(min = 48.dp)
            ) { Text("Batal") }
        },
        confirmButton = {
            Button(
                onClick = {
                    submit(password.text.toString())
                    password.clearText()
                },
                shape = CircleShape,
                enabled = !busy && validPassword(profile.security, password.text),
                modifier = Modifier.heightIn(min = 48.dp)
            ) { Text("Simpan & kunci ulang", maxLines = 1) }
        }
    )
}

@Composable
private fun OptionRow(value: Boolean, update: (Boolean) -> Unit, text: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(value, role = Role.Checkbox, onValueChange = update),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(value, null)
        Spacer(Modifier.width(12.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}
