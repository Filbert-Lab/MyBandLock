package app.mybandlock

import android.view.View
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy

@Composable
internal fun ConfigureDialog(
    state: ScreenState,
    choose: (Security) -> Unit,
    close: () -> Unit,
    save: (String, Boolean) -> Unit
) {
    val mode = state.security ?: return
    val modes = commonModes(state.selected)
    var expanded by remember { mutableStateOf(false) }
    // Explicitly avoid rememberSaveable, including rememberTextFieldState's automatic saver.
    val password = remember(mode) { TextFieldState() }
    var rememberPassword by remember(mode) { mutableStateOf(false) }
    var acceptOpen by remember(mode) { mutableStateOf(false) }
    DisposableEffect(password) { onDispose { password.clearText() } }
    AlertDialog(
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
        onDismissRequest = close,
        title = { Text("Atur kunci Wi-Fi") },
        text = {
            // The dialog owns a separate window from MainActivity.
            val dialogView = LocalView.current
            SideEffect {
                dialogView.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
            }
            Column(Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(state.selected.first().ssid.displayName(), style = MaterialTheme.typography.titleMedium)
                Hint("${state.selected.size} BSSID dipilih. Android menentukan koneksi akhir.")
                Box {
                    OutlinedButton({ expanded = true }, Modifier.fillMaxWidth()) {
                        Text("Keamanan  ·  ${mode.label}  ▾")
                    }
                    DropdownMenu(expanded, { expanded = false }) {
                        modes.forEach { option ->
                            DropdownMenuItem(text = { Text(option.label) },
                                onClick = { expanded = false; choose(option) })
                        }
                    }
                }
                if (mode == Security.OPEN) {
                    Hint("Jaringan terbuka tidak mengenkripsi lalu lintas Wi-Fi. Hanya lanjutkan jika jaringan ini tepercaya.")
                    Option(acceptOpen, { acceptOpen = it }, "Saya memahami risikonya")
                } else {
                    SecureTextField(
                        state = password,
                        modifier = Modifier.fillMaxWidth(),
                        textObfuscationMode = TextObfuscationMode.Hidden,
                        label = { Text("Sandi Wi-Fi") },
                        supportingText = { Text("8–63 karakter ASCII") }
                    )
                    Option(rememberPassword, { rememberPassword = it }, "Simpan terenkripsi di perangkat")
                    Hint("Android menyimpan saran beserta sandi. Opsi ini menyimpan salinan di aplikasi untuk pengiriman ulang.")
                }
            }
        },
        dismissButton = { TextButton(close) { Text("Batal") } },
        confirmButton = {
            Button(
                onClick = {
                    save(password.text.toString(), rememberPassword)
                    password.clearText()
                },
                enabled = !state.busy && validPassword(mode, password.text) &&
                    (mode != Security.OPEN || acceptOpen)
            ) { Text("Kirim saran") }
        }
    )
}

@Composable
private fun Option(value: Boolean, update: (Boolean) -> Unit, text: String) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(value, role = Role.Checkbox,
        onValueChange = update), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(value, null)
        Spacer(Modifier.width(12.dp))
        Text(text)
    }
}
