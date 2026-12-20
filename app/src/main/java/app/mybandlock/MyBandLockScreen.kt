package app.mybandlock

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.DateFormat
import java.util.Date

// Preserve the exact SSID for the framework. Avoid control characters in displayed network names.
internal fun String.displayName() = replace(Regex("""[\p{Cc}\p{Cf}]"""), "�")
    .ifBlank { "SSID tersembunyi" }

@Composable
internal fun MyBandLockScreen(
    state: ScreenState,
    model: BandViewModel,
    denied: Boolean,
    requestPermission: () -> Unit,
    appSettings: () -> Unit,
    locationSettings: () -> Unit,
    wifiSettings: () -> Unit
) = BandTheme {
    var configure by remember(state.selected) { mutableStateOf(false) }
    var reset by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val list = rememberLazyListState()
    LaunchedEffect(state.message, state.registration) {
        if (state.message != null || state.registration == Registration.REGISTERED) {
            list.scrollToItem(0)
        }
    }
    Scaffold(
        containerColor = colors.background,
        bottomBar = {
            if (state.selected.isNotEmpty()) {
                Surface(shadowElevation = 6.dp) {
                    Button(
                        { configure = true }, Modifier.navigationBarsPadding().padding(16.dp)
                            .fillMaxWidth().heightIn(min = 50.dp),
                        enabled = !state.busy
                    ) { Text("Atur kunci  ·  ${state.selected.size} BSSID") }
                }
            }
        }
    ) { insets ->
        Box(Modifier.fillMaxSize().padding(insets), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                Modifier.widthIn(max = 640.dp).fillMaxWidth(),
                state = list,
                contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 30.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Image(painterResource(R.drawable.ic_launcher), null, Modifier.size(36.dp))
                        Spacer(Modifier.width(10.dp))
                        Text("MyBandLock", Modifier.weight(1f), fontSize = 22.sp,
                            fontWeight = FontWeight.Bold, letterSpacing = (-0.6).sp)
                        TextButton(wifiSettings) { Text("Setelan Wi-Fi") }
                    }
                }
                item { Status(state) }
                state.message?.let { message ->
                    item {
                        Surface(shape = RoundedCornerShape(14.dp), color = colors.primaryContainer) {
                            Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(message, Modifier.weight(1f).padding(vertical = 12.dp),
                                    style = MaterialTheme.typography.bodyMedium)
                                TextButton({ model.notice(null) }) { Text("Tutup") }
                            }
                        }
                    }
                }
                if (!state.access.ready) {
                    item {
                        Checklist(state.access, denied, requestPermission, appSettings,
                            locationSettings, wifiSettings)
                    }
                }
                if (state.registration != Registration.NONE && (!state.busy || state.profile != null)) {
                    item { ProfilePanel(state, wifiSettings, model::reapply) { reset = true } }
                }
                if (state.access.ready) {
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Jaringan sekitar", Modifier.weight(1f),
                                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Button(model::scan, enabled = !state.scanning && !state.busy) {
                                if (state.scanning) {
                                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                    Spacer(Modifier.width(8.dp))
                                }
                                Text(if (state.scanning) "Memindai" else "Pindai")
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Hint(state.scanNotice ?: when {
                            state.registration != Registration.NONE -> "Hapus profil aktif untuk memilih BSSID lain."
                            state.groups.isEmpty() -> "Pindai untuk memilih satu atau beberapa BSSID 5 atau 6 GHz pada jaringan yang sama."
                            else -> "Pilih BSSID 5 atau 6 GHz. Jaringan 2.4 GHz hanya ditampilkan."
                        })
                    }
                    items(state.groups.entries.toList()) { (ssid, points) ->
                        NetworkGroup(ssid, points, state, model::select)
                    }
                }
                item {
                    Text("Tanpa akses internet  ·  Tanpa root", Modifier.fillMaxWidth(),
                        color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelMedium,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
        }
    }
    if (configure && state.security != null) {
        ConfigureDialog(state, model::choose, { configure = false }) { password, save ->
            configure = false
            model.applySelection(password, save)
        }
    }
    if (reset) {
        AlertDialog(
            onDismissRequest = { reset = false },
            title = { Text("Hapus semua saran?") },
            text = { Text("Profil dan sandi yang disimpan MyBandLock akan dihapus. Koneksi Wi-Fi saat ini mungkin terputus.") },
            dismissButton = { TextButton({ reset = false }) { Text("Batal") } },
            confirmButton = {
                TextButton({ reset = false; model.unlock() }) { Text("Hapus semua", color = colors.error) }
            }
        )
    }
}

@Composable
private fun Status(state: ScreenState) {
    val connection = state.connection
    val title = when {
        !state.access.wifi -> "Wi-Fi mati"
        !state.access.precise || !state.access.location -> "Akses diperlukan"
        connection == null -> "Belum terhubung"
        else -> connection.ssid?.displayName() ?: "Identitas tersembunyi"
    }
    Surface(color = Pine, contentColor = Color.White, shape = RoundedCornerShape(24.dp)) {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Canvas(Modifier.size(8.dp)) { drawCircle(if (connection != null) Mint else Color(0xFFC7D5D2)) }
                Spacer(Modifier.width(8.dp))
                Text("KONEKSI SAAT INI", Modifier.weight(1f), color = Color(0xFFCBDFDA),
                    style = MaterialTheme.typography.labelSmall, letterSpacing = 1.4.sp)
                if (connection != null) BandBadge(band(connection.frequency))
            }
            Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            if (connection != null) {
                Text(connection.bssid ?: "BSSID tidak tersedia", fontFamily = FontFamily.Monospace,
                    color = Color(0xFFD8EBE5), style = MaterialTheme.typography.bodyMedium)
                Text("${connection.frequency} MHz    ·    ${connection.rssi} dBm")
                if (state.profile != null && state.registration == Registration.REGISTERED) {
                    HorizontalDivider(color = Color.White.copy(alpha = 0.17f))
                    val match = connection.matches(state.profile)
                    Text(if (match) "Terhubung ke BSSID pilihan" else "Koneksi di luar pilihan",
                        color = if (match) Mint else Color(0xFFFFD194), fontWeight = FontWeight.Medium)
                }
            } else {
                Text(if (state.access.ready) "Pilih jaringan di Setelan Wi-Fi."
                    else "Lengkapi akses untuk melihat nama Wi-Fi, frekuensi, dan kekuatan sinyal.",
                    color = Color(0xFFCBDFDA), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun Checklist(access: Access, denied: Boolean, ask: () -> Unit, app: () -> Unit,
                      location: () -> Unit, wifi: () -> Unit) {
    Panel {
        Heading("Siapkan pemindaian")
        Hint("Android mewajibkan lokasi presisi untuk membaca nama dan BSSID Wi-Fi sekitar. MyBandLock tidak melacak posisi atau mengirim data.")
        Requirement(access.precise, "Izin lokasi presisi")
        Requirement(access.location, "Layanan lokasi perangkat")
        Requirement(access.wifi, "Wi-Fi aktif")
        when {
            !access.precise -> {
                if (!denied) Button(ask, Modifier.fillMaxWidth()) { Text("Izinkan lokasi presisi") }
                else Hint("Buka Izin → Lokasi, lalu aktifkan lokasi presisi saat aplikasi digunakan.")
                OutlinedButton(app, Modifier.fillMaxWidth()) { Text("Setelan aplikasi") }
            }
            !access.location -> Button(location, Modifier.fillMaxWidth()) { Text("Buka setelan lokasi") }
            !access.wifi -> Button(wifi, Modifier.fillMaxWidth()) { Text("Buka setelan Wi-Fi") }
        }
    }
}

@Composable
private fun Requirement(ok: Boolean, title: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        val colors = MaterialTheme.colorScheme
        Text(if (ok) "✓" else "–", Modifier.background(
            if (ok) colors.primaryContainer else colors.surfaceContainerHigh, CircleShape
        ).size(24.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            color = if (ok) colors.primary else colors.onSurfaceVariant)
        Spacer(Modifier.width(10.dp))
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(if (ok) "Siap" else "Perlu akses", style = MaterialTheme.typography.labelMedium,
            color = if (ok) colors.primary else colors.onSurfaceVariant)
    }
}

@Composable
private fun ProfilePanel(state: ScreenState, settings: () -> Unit, reapply: () -> Unit, unlock: () -> Unit) {
    Panel {
        Heading(when (state.registration) {
            Registration.REGISTERED -> "Saran terdaftar"
            Registration.MISSING -> "Saran tidak aktif"
            else -> "Profil perlu diperiksa"
        })
        val profile = state.profile
        if (profile != null) {
            Text(profile.ssid.displayName(), fontWeight = FontWeight.SemiBold)
            Hint("${profile.security.label}  ·  ${DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(profile.created))}")
            Text(profile.bssids.joinToString("\n"), fontFamily = FontFamily.Monospace,
                style = MaterialTheme.typography.bodyMedium)
        }
        if (state.registration == Registration.REGISTERED) {
            Hint("Android memilih koneksi akhir. Izinkan saran Wi-Fi MyBandLock jika muncul permintaan sistem.")
            Hint("Jika profil lama lebih diprioritaskan, simpan dulu sandinya. Di Setelan Wi-Fi, pilih jaringan lama dengan nama yang sama lalu ketuk Lupakan.")
            TextButton(settings) { Text("Buka Setelan Wi-Fi") }
        } else {
            Hint("Saran Android dan data lokal belum cocok. Periksa izin atau hapus profil lalu pilih ulang.")
        }
        if (profile?.remembered == true && state.registration in listOf(Registration.MISSING, Registration.REGISTERED)) {
            OutlinedButton(reapply, Modifier.fillMaxWidth(), enabled = state.access.ready && !state.busy) {
                Text("Kirim ulang dengan sandi tersimpan")
            }
        }
        Button(unlock, Modifier.fillMaxWidth(), enabled = !state.busy,
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error,
                contentColor = MaterialTheme.colorScheme.onError)) { Text("Unlock & Remove All") }
    }
}

@Composable
private fun NetworkGroup(ssid: String, points: List<AccessPoint>, state: ScreenState, select: (AccessPoint) -> Unit) {
    Panel {
        Heading(ssid.displayName())
        points.forEachIndexed { index, point ->
            if (index > 0) HorizontalDivider()
            val checked = point in state.selected
            val allowed = !state.busy && !state.scanning && point.supported.isNotEmpty() &&
                state.registration == Registration.NONE
            Row(Modifier.fillMaxWidth().toggleable(checked, allowed, Role.Checkbox) { select(point) }
                .padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        BandBadge(point.band)
                        Spacer(Modifier.width(8.dp))
                        Hint("${point.frequency} MHz · ${point.rssi} dBm")
                    }
                    Text(point.bssid, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium)
                    Hint(when {
                        point.modes.isEmpty() -> "Keamanan tidak didukung"
                        point.modes.size == 2 -> "WPA3 / WPA2"
                        else -> point.modes.first().label
                    })
                }
                Checkbox(checked, onCheckedChange = null, enabled = allowed)
            }
        }
    }
}

@Composable
private fun BandBadge(band: Band) {
    Text(band.label, Modifier.background(
        if (band.selectable) Mint else Color(0xFFDDE6E3), RoundedCornerShape(8.dp)
    ).padding(horizontal = 9.dp, vertical = 4.dp), color = Pine,
        style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
}

@Composable
private fun Panel(content: @Composable ColumnScope.() -> Unit) {
    Surface(shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content)
    }
}

@Composable
private fun Heading(title: String) = Text(title, style = MaterialTheme.typography.titleMedium,
    fontWeight = FontWeight.Bold)

@Composable
internal fun Hint(text: String) = Text(text, style = MaterialTheme.typography.bodyMedium,
    color = MaterialTheme.colorScheme.onSurfaceVariant)
