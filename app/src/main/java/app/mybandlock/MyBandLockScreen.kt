package app.mybandlock

/*
 * DIRECTION CONTRACT (seed key: ce98aa32; mode: operate; platform: android)
 * THESIS: MyBandLock reads as a calm, precision RF instrument instead of a cluttered teal settings form;
 *         live band telemetry and single-tap lock control lead on Status, while nearby scanning lives cleanly on Jaringan.
 * OWN-WORLD: Refero Styles Apple Light (Frost #F5F5F7, White #FFFFFF, Carbon #1D1D1F, Apple Blue #0071E3)
 *            and Apple Watch Ultra Dark (Absolute Black #000000, Carbon #161618, Polar White #F5F5F7,
 *            Battery Green #00D959 strictly for live RF telemetry), 24/28dp tiles, 0.5dp hairlines, full-pill CTAs.
 * STORY: Open app -> confirm band, signal bars, and lock state in 1 second -> switch mode or lock a network in 2 taps.
 * FIRST VIEWPORT: Minimal top bar -> 28dp live telemetry hero with 4-bar RSSI meter & 3-column readout ->
 *                 active lock switch & concise network card -> thumb-reachable 2-tab Material 3 navigation.
 * FORM: User-pinned Apple + Apple Watch Ultra instrument language fused with native Android Material 3 (seed ce98aa32).
 * FINISH: unreviewed and undocumented is unfinished; this build ends with the finish review, the verdict, DESIGN.md, and every shipping raster carrying its provenance.
 */

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.DateFormat
import java.util.Date

// Preserve the exact SSID for the framework. Avoid control characters in displayed network names.
internal fun String.displayName() = replace(Regex("""[\p{Cc}\p{Cf}]"""), "\uFFFD")
    .ifBlank { "SSID tersembunyi" }

internal enum class AppTab(val label: String) {
    STATUS("Status"),
    NETWORKS("Jaringan")
}

@Composable
internal fun MyBandLockScreen(
    state: ScreenState,
    model: BandViewModel,
    denied: Boolean,
    requestLocation: () -> Unit,
    requestBackgroundLocation: () -> Unit,
    requestNotifications: () -> Unit,
    appSettings: () -> Unit,
    locationSettings: () -> Unit,
    wifiSettings: () -> Unit,
    batterySettings: () -> Unit,
    initialTab: AppTab = AppTab.STATUS
) = BandTheme {
    var activeTab by remember(initialTab) { mutableStateOf(initialTab) }
    var resetAll by remember { mutableStateOf(false) }
    var retypeProfile by remember { mutableStateOf<NetworkProfile?>(null) }
    var hideOptionalChecklist by remember { mutableStateOf(false) }

    val colors = MaterialTheme.colorScheme
    val tokens = LocalBandTokens.current
    val statusListState = rememberLazyListState()
    val scanListState = rememberLazyListState()

    // Jump to Status tab automatically after activating a lock if user has feedback.
    LaunchedEffect(state.message) {
        if (state.message != null) {
            if (activeTab == AppTab.STATUS) statusListState.scrollToItem(0)
            else scanListState.scrollToItem(0)
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(colors.background)) {
        val useRail = maxWidth >= 680.dp

        Row(Modifier.fillMaxSize()) {
            if (useRail) {
                NavigationRail(
                    containerColor = colors.background,
                    modifier = Modifier.statusBarsPadding().navigationBarsPadding()
                ) {
                    Spacer(Modifier.height(16.dp))
                    AppTab.entries.forEach { tab ->
                        val selected = activeTab == tab
                        NavigationRailItem(
                            selected = selected,
                            onClick = { activeTab = tab },
                            icon = { TabIcon(tab, selected) },
                            label = { Text(tab.label, style = MaterialTheme.typography.labelMedium) },
                            colors = NavigationRailItemDefaults.colors(
                                selectedIconColor = colors.primary,
                                selectedTextColor = colors.primary,
                                indicatorColor = colors.primaryContainer,
                                unselectedIconColor = colors.onSurfaceVariant,
                                unselectedTextColor = colors.onSurfaceVariant
                            )
                        )
                    }
                }
                VerticalDivider(thickness = 0.5.dp, color = tokens.hairline)
            }

            Scaffold(
                containerColor = colors.background,
                topBar = {
                    TopHeaderBar(
                        onWifiSettings = wifiSettings
                    )
                },
                bottomBar = {
                    Column {
                        if (activeTab == AppTab.NETWORKS && state.selected.isNotEmpty()) {
                            Surface(
                                color = colors.surface,
                                border = BorderStroke(0.5.dp, tokens.hairline)
                            ) {
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 20.dp, vertical = 12.dp)
                                        .let { if (useRail) it.navigationBarsPadding() else it },
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Text(
                                        "${state.selected.size} BSSID dipilih",
                                        Modifier.weight(1f),
                                        style = MaterialTheme.typography.titleSmall,
                                        color = colors.onSurface
                                    )
                                    Button(
                                        onClick = model::startConfigureFromSelected,
                                        shape = CircleShape,
                                        enabled = !state.busy,
                                        contentPadding = PaddingValues(horizontal = 22.dp, vertical = 12.dp),
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Text("Atur kunci", maxLines = 1)
                                    }
                                }
                            }
                        }
                        if (!useRail) {
                            HorizontalDivider(thickness = 0.5.dp, color = tokens.hairline)
                            NavigationBar(
                                containerColor = colors.background,
                                tonalElevation = 0.dp
                            ) {
                                AppTab.entries.forEach { tab ->
                                    val selected = activeTab == tab
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { activeTab = tab },
                                        icon = { TabIcon(tab, selected) },
                                        label = {
                                            Text(
                                                tab.label,
                                                style = MaterialTheme.typography.labelMedium,
                                                maxLines = 1
                                            )
                                        },
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = colors.primary,
                                            selectedTextColor = colors.primary,
                                            indicatorColor = colors.primaryContainer,
                                            unselectedIconColor = colors.onSurfaceVariant,
                                            unselectedTextColor = colors.onSurfaceVariant
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            ) { insets ->
                Box(
                    Modifier
                        .fillMaxSize()
                        .padding(insets),
                    contentAlignment = Alignment.TopCenter
                ) {
                    AnimatedContent(targetState = activeTab, label = "tab_content") { tab ->
                        when (tab) {
                            AppTab.STATUS -> StatusTabContent(
                                state = state,
                                listState = statusListState,
                                denied = denied,
                                hideOptionalChecklist = hideOptionalChecklist,
                                onDismissOptional = { hideOptionalChecklist = true },
                                onDismissMessage = { model.notice(null) },
                                onOpenNetworks = {
                                    activeTab = AppTab.NETWORKS
                                    if (state.access.ready && state.groups.isEmpty() && !state.scanning) {
                                        model.scan()
                                    }
                                },
                                requestLocation = requestLocation,
                                requestBackgroundLocation = requestBackgroundLocation,
                                requestNotifications = requestNotifications,
                                appSettings = appSettings,
                                locationSettings = locationSettings,
                                wifiSettings = wifiSettings,
                                batterySettings = batterySettings,
                                onToggleMaster = model::setLockEnabled,
                                onChangeBand = model::changeProfileBand,
                                onChangeFallback = model::changeProfileFallback,
                                onForceRepin = model::forceRepin,
                                onRetype = { retypeProfile = it },
                                onRemoveOne = model::removeNetwork,
                                onUnlockAll = { resetAll = true },
                                onRestartWatcher = model::restartWatcher
                            )
                            AppTab.NETWORKS -> NetworksTabContent(
                                state = state,
                                listState = scanListState,
                                denied = denied,
                                onDismissMessage = { model.notice(null) },
                                onScan = model::scan,
                                onQuickLock = model::startConfigureForSsid,
                                onSelectPoint = model::select,
                                requestLocation = requestLocation,
                                appSettings = appSettings,
                                locationSettings = locationSettings,
                                wifiSettings = wifiSettings
                            )
                        }
                    }
                }
            }
        }
    }

    state.draft?.let { draft ->
        ConfigureDialog(
            draft = draft,
            busy = state.busy,
            chooseBand = model::updateDraftBand,
            chooseFallback = model::updateDraftFallback,
            chooseSecurity = model::updateDraftSecurity,
            close = model::dismissDraft,
            save = { pw, active ->
                model.applyDraft(pw, active)
                activeTab = AppTab.STATUS
            }
        )
    }

    retypeProfile?.let { profile ->
        RetypePasswordDialog(
            profile = profile,
            busy = state.busy,
            close = { retypeProfile = null },
            submit = { pw ->
                retypeProfile = null
                model.retypePassword(profile.ssid, pw)
            }
        )
    }

    if (resetAll) {
        AlertDialog(
            onDismissRequest = { resetAll = false },
            shape = RoundedCornerShape(28.dp),
            containerColor = colors.surface,
            title = { Text("Hapus semua kunci & data?", style = MaterialTheme.typography.titleLarge) },
            text = {
                Text(
                    "Pemantau latar belakang dihentikan, semua saran Wi-Fi MyBandLock dihapus, dan seluruh sandi terenkripsi serta kunci Keystore dimusnahkan.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant
                )
            },
            dismissButton = {
                TextButton(
                    onClick = { resetAll = false },
                    shape = CircleShape,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) { Text("Batal") }
            },
            confirmButton = {
                Button(
                    onClick = { resetAll = false; model.unlockAll() },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.error,
                        contentColor = colors.onError
                    ),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) { Text("Hapus semua") }
            }
        )
    }
}

@Composable
private fun TabIcon(tab: AppTab, selected: Boolean) {
    val color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    when (tab) {
        AppTab.STATUS -> LockGlyph(color = color, size = 21.dp)
        AppTab.NETWORKS -> WifiGlyph(color = color, size = 21.dp)
    }
}

@Composable
private fun TopHeaderBar(onWifiSettings: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val tokens = LocalBandTokens.current
    Surface(color = colors.background) {
        Row(
            Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Image(
                painter = painterResource(R.drawable.ic_launcher),
                contentDescription = null,
                modifier = Modifier
                    .size(32.dp)
                    .clip(RoundedCornerShape(8.dp))
            )
            Spacer(Modifier.width(10.dp))
            Text(
                "MyBandLock",
                Modifier.weight(1f),
                style = MaterialTheme.typography.titleLarge,
                color = colors.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            OutlinedButton(
                onClick = onWifiSettings,
                shape = CircleShape,
                border = BorderStroke(0.8.dp, tokens.hairline),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                modifier = Modifier.heightIn(min = 40.dp)
            ) {
                SettingsGlyph(color = tokens.linkBlue, size = 16.dp)
                Spacer(Modifier.width(6.dp))
                Text(
                    "Wi-Fi",
                    color = tokens.linkBlue,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun StatusTabContent(
    state: ScreenState,
    listState: androidx.compose.foundation.lazy.LazyListState,
    denied: Boolean,
    hideOptionalChecklist: Boolean,
    onDismissOptional: () -> Unit,
    onDismissMessage: () -> Unit,
    onOpenNetworks: () -> Unit,
    requestLocation: () -> Unit,
    requestBackgroundLocation: () -> Unit,
    requestNotifications: () -> Unit,
    appSettings: () -> Unit,
    locationSettings: () -> Unit,
    wifiSettings: () -> Unit,
    batterySettings: () -> Unit,
    onToggleMaster: (Boolean) -> Unit,
    onChangeBand: (String, TargetBand) -> Unit,
    onChangeFallback: (String, FallbackMode) -> Unit,
    onForceRepin: (String) -> Unit,
    onRetype: (NetworkProfile) -> Unit,
    onRemoveOne: (String) -> Unit,
    onUnlockAll: () -> Unit,
    onRestartWatcher: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val diagnostic = activeDiagnostic(state)
    val needsOptional = !state.access.backgroundReady || !state.access.ignoringBatteryOptimizations

    LazyColumn(
        Modifier
            .widthIn(max = 640.dp)
            .fillMaxWidth(),
        state = listState,
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item { StatusHero(state) }

        state.message?.let { message ->
            item { MessagePill(message, onDismissMessage) }
        }

        if (diagnostic != null) {
            item {
                DiagnosticCard(
                    diagnostic = diagnostic,
                    wifiSettings = wifiSettings,
                    onRestartWatcher = onRestartWatcher,
                    onRetypePassword = { ssid ->
                        state.config.profiles.find { it.ssid == ssid }?.let(onRetype)
                    }
                )
            }
        }

        if (!state.access.ready || (needsOptional && !hideOptionalChecklist)) {
            item {
                AccessChecklistCard(
                    access = state.access,
                    denied = denied,
                    hasProfiles = state.config.profiles.isNotEmpty(),
                    onDismissOptional = onDismissOptional,
                    requestLocation = requestLocation,
                    requestBackgroundLocation = requestBackgroundLocation,
                    requestNotifications = requestNotifications,
                    appSettings = appSettings,
                    locationSettings = locationSettings,
                    wifiSettings = wifiSettings,
                    batterySettings = batterySettings
                )
            }
        }

        if (state.config.profiles.isNotEmpty() || state.registration != Registration.NONE) {
            item {
                MasterLockCard(
                    lockEnabled = state.config.lockEnabled,
                    serviceRunning = state.runtime.serviceRunning,
                    hasActiveProfile = state.config.profiles.any { it.remembered },
                    busy = state.busy,
                    showSwitch = state.config.profiles.isNotEmpty(),
                    onToggle = onToggleMaster
                )
            }
            if (state.config.profiles.isEmpty() && state.registration != Registration.NONE) {
                item {
                    SurfaceCard {
                        Text(
                            "Sisa saran Wi-Fi terdeteksi tanpa profil lokal. Hapus semua untuk membersihkan status Android.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant
                        )
                    }
                }
            }
            items(state.config.profiles, key = { it.ssid }) { profile ->
                LockedNetworkCard(
                    profile = profile,
                    lockEnabled = state.config.lockEnabled,
                    netState = state.runtime.states[profile.ssid] ?: NetworkLockState(),
                    connection = state.connection,
                    hasSixGhz = profile.targetBand == TargetBand.SIX_ONLY ||
                        state.groups[profile.ssid].orEmpty().any { it.band == Band.SIX },
                    accessReady = state.access.ready,
                    busy = state.busy,
                    onChangeBand = { onChangeBand(profile.ssid, it) },
                    onChangeFallback = { onChangeFallback(profile.ssid, it) },
                    onForceRepin = { onForceRepin(profile.ssid) },
                    onRetype = { onRetype(profile) },
                    onRemoveOne = { onRemoveOne(profile.ssid) }
                )
            }
            item {
                OutlinedButton(
                    onClick = onUnlockAll,
                    enabled = !state.busy,
                    shape = CircleShape,
                    border = BorderStroke(1.dp, colors.error.copy(alpha = 0.45f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.error),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                ) {
                    Text("Unlock & Remove All", maxLines = 1)
                }
            }
        } else if (state.access.ready) {
            item {
                SurfaceCard {
                    Text(
                        "Belum ada jaringan yang dikunci",
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.onSurface
                    )
                    Text(
                        "Pilih jaringan Wi-Fi dual-band atau mesh untuk mengunci koneksi di 5 GHz atau 6 GHz dan mencegah HP turun ke 2,4 GHz.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant
                    )
                    Button(
                        onClick = onOpenNetworks,
                        shape = CircleShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 50.dp)
                    ) {
                        Text("Pilih jaringan untuk dikunci", maxLines = 1)
                    }
                }
            }
        }

        item {
            Text(
                "100% Offline  ·  Tanpa izin internet  ·  Tanpa root",
                Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                color = colors.onSurfaceVariant,
                style = MaterialTheme.typography.labelMedium,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun NetworksTabContent(
    state: ScreenState,
    listState: androidx.compose.foundation.lazy.LazyListState,
    denied: Boolean,
    onDismissMessage: () -> Unit,
    onScan: () -> Unit,
    onQuickLock: (String) -> Unit,
    onSelectPoint: (AccessPoint) -> Unit,
    requestLocation: () -> Unit,
    appSettings: () -> Unit,
    locationSettings: () -> Unit,
    wifiSettings: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    LazyColumn(
        Modifier
            .widthIn(max = 640.dp)
            .fillMaxWidth(),
        state = listState,
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        state.message?.let { message ->
            item { MessagePill(message, onDismissMessage) }
        }

        if (!state.access.ready) {
            item {
                AccessChecklistCard(
                    access = state.access,
                    denied = denied,
                    hasProfiles = false,
                    onDismissOptional = {},
                    requestLocation = requestLocation,
                    requestBackgroundLocation = {},
                    requestNotifications = {},
                    appSettings = appSettings,
                    locationSettings = locationSettings,
                    wifiSettings = wifiSettings,
                    batterySettings = appSettings
                )
            }
        } else {
            item {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Jaringan sekitar",
                            style = MaterialTheme.typography.headlineSmall,
                            color = colors.onBackground
                        )
                        Text(
                            state.scanNotice
                                ?: "Ketuk Kunci untuk kunci otomatis, atau pilih BSSID tertentu.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant
                        )
                    }
                    Button(
                        onClick = onScan,
                        enabled = !state.scanning && !state.busy,
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                        modifier = Modifier.heightIn(min = 44.dp)
                    ) {
                        if (state.scanning) {
                            CircularProgressIndicator(
                                Modifier.size(15.dp),
                                strokeWidth = 2.dp,
                                color = colors.onPrimary
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Memindai", maxLines = 1)
                        } else {
                            RefreshGlyph(color = colors.onPrimary, size = 15.dp)
                            Spacer(Modifier.width(6.dp))
                            Text("Pindai", maxLines = 1)
                        }
                    }
                }
            }

            if (state.groups.isEmpty() && !state.scanning) {
                item {
                    SurfaceCard {
                        Text(
                            "Belum ada hasil pemindaian",
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.onSurface
                        )
                        Text(
                            "Ketuk Pindai untuk mendeteksi jaringan 2,4 GHz, 5 GHz, dan 6 GHz beserta kekuatan sinyalnya.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant
                        )
                    }
                }
            }

            items(state.groups.entries.toList(), key = { it.key }) { (ssid, points) ->
                NetworkScanCard(
                    ssid = ssid,
                    points = points,
                    state = state,
                    onQuickLock = { onQuickLock(ssid) },
                    onSelectPoint = onSelectPoint
                )
            }

            if (state.hiddenApCount > 0) {
                item {
                    Text(
                        "${state.hiddenApCount} titik akses tersembunyi (mesh/backhaul) tidak ditampilkan.",
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 2.dp),
                        color = colors.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

@Composable
private fun StatusHero(state: ScreenState) {
    val tokens = LocalBandTokens.current
    val colors = MaterialTheme.colorScheme
    val connection = state.connection
    val matchedProfile = connection?.ssid?.let { ssid -> state.config.profiles.find { it.ssid == ssid } }
    val matchedRuntime = matchedProfile?.let { state.runtime.states[it.ssid] }
    val matchedBand = connection != null && matchedProfile != null && connection.matches(matchedProfile)

    val (pillLabel, pillBg, pillFg, dotColor) = when {
        !state.access.wifi -> Quad("Wi-Fi mati", tokens.neutralPill, tokens.neutralPillText, colors.onSurfaceVariant)
        !state.access.ready -> Quad("Izin diperlukan", tokens.warningOrangeContainer, tokens.warningOrange, tokens.warningOrange)
        connection == null -> Quad("Belum terhubung", tokens.neutralPill, tokens.neutralPillText, colors.onSurfaceVariant)
        matchedRuntime?.authFailed == true -> Quad("Sandi ditolak", colors.errorContainer, colors.onErrorContainer, colors.error)
        matchedRuntime?.savedCopyBlocking == true -> Quad("Profil lama aktif", tokens.warningOrangeContainer, tokens.warningOrange, tokens.warningOrange)
        matchedProfile != null && state.config.lockEnabled && matchedBand ->
            Quad("Terkunci", tokens.signalGreenContainer, tokens.signalGreen, tokens.signalGreen)
        matchedProfile != null && state.config.lockEnabled && matchedRuntime?.fallbackSince != null ->
            Quad("Fallback", tokens.warningOrangeContainer, tokens.warningOrange, tokens.warningOrange)
        matchedProfile != null && state.config.lockEnabled ->
            Quad("Menyesuaikan", tokens.warningOrangeContainer, tokens.warningOrange, tokens.warningOrange)
        else -> Quad("Terhubung", tokens.neutralPill, tokens.neutralPillText, tokens.signalGreen)
    }

    val title = when {
        !state.access.wifi -> "Wi-Fi tidak aktif"
        !state.access.ready -> "Lengkapi akses"
        connection == null -> "Tidak ada Wi-Fi"
        else -> connection.ssid?.displayName() ?: "Identitas tersembunyi"
    }

    Surface(
        shape = RoundedCornerShape(28.dp),
        color = tokens.heroBackground,
        border = BorderStroke(0.8.dp, tokens.heroBorder),
        modifier = Modifier.animateContentSize()
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Surface(shape = CircleShape, color = pillBg) {
                    Row(
                        Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Canvas(Modifier.size(7.dp)) { drawCircle(dotColor) }
                        Text(
                            pillLabel,
                            color = pillFg,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
                if (connection != null) {
                    BandPill(band(connection.frequency), emphasized = band(connection.frequency).selectable)
                }
            }

            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    title,
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.displaySmall,
                    color = tokens.heroTitle,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (connection != null) {
                    SignalBars(
                        rssi = connection.rssi,
                        activeColor = if (matchedBand || band(connection.frequency).selectable) tokens.signalGreen else tokens.warningOrange,
                        inactiveColor = tokens.heroDivider,
                        modifier = Modifier.size(width = 28.dp, height = 20.dp)
                    )
                }
            }

            if (connection != null) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TelemetryCell("Frekuensi", "${connection.frequency}", "MHz", Modifier.weight(1f))
                    TelemetryCell("Sinyal", "${connection.rssi}", "dBm", Modifier.weight(1f))
                    TelemetryCell(
                        "Tautan",
                        if (connection.linkSpeedMbps > 0) "${connection.linkSpeedMbps}" else "—",
                        if (connection.linkSpeedMbps > 0) "Mbps" else "",
                        Modifier.weight(1f)
                    )
                }

                HorizontalDivider(thickness = 0.5.dp, color = tokens.heroDivider)

                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        connection.bssid ?: "BSSID tidak tersedia",
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.heroSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    val source = when (connection.viaSuggestion) {
                        true -> "Saran MyBandLock"
                        false -> "Profil Android"
                        null -> null
                    }
                    if (source != null) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            source,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (connection.viaSuggestion == true) tokens.signalGreen else tokens.warningOrange,
                            maxLines = 1
                        )
                    }
                }

                if (matchedProfile != null && matchedRuntime != null && (!matchedBand || matchedRuntime.authFailed)) {
                    val liveText = networkStatusLabel(state.config.lockEnabled, matchedProfile, matchedRuntime, connection)
                    Text(
                        liveText,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (matchedRuntime.authFailed) colors.error else tokens.warningOrange
                    )
                }
            } else {
                Text(
                    if (state.access.ready) "Aktifkan kunci pada tab Jaringan atau tunggu Android menyambung ke Wi-Fi."
                    else "Izinkan lokasi presisi dan aktifkan Wi-Fi untuk membaca band, frekuensi, dan kekuatan sinyal secara langsung.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = tokens.heroSecondary
                )
            }
        }
    }
}

private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

@Composable
private fun TelemetryCell(label: String, value: String, unit: String, modifier: Modifier = Modifier) {
    val tokens = LocalBandTokens.current
    Column(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(tokens.segmentedTrack)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = tokens.heroSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            value,
            style = MaterialTheme.typography.titleMedium.copy(
                fontFamily = FontFamily.Monospace,
                fontFeatureSettings = "tnum"
            ),
            color = tokens.heroTitle,
            maxLines = 1
        )
        if (unit.isNotEmpty()) {
            Text(
                unit,
                style = MaterialTheme.typography.labelSmall,
                color = tokens.heroSecondary,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun MasterLockCard(
    lockEnabled: Boolean,
    serviceRunning: Boolean,
    hasActiveProfile: Boolean,
    busy: Boolean,
    showSwitch: Boolean,
    onToggle: (Boolean) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val tokens = LocalBandTokens.current
    SurfaceCard {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    "Kunci latar belakang",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.onSurface
                )
                Text(
                    when {
                        !lockEnabled -> "Dijeda · Wi-Fi mengikuti pilihan standar Android"
                        serviceRunning -> "Pemantau aktif · menjaga band tetap terkunci"
                        hasActiveProfile -> "Menyiapkan pemantau latar belakang…"
                        else -> "Mode saran statis terdaftar"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (lockEnabled && serviceRunning) tokens.signalGreen else colors.onSurfaceVariant
                )
            }
            if (showSwitch) {
                Switch(
                    checked = lockEnabled,
                    onCheckedChange = onToggle,
                    enabled = !busy
                )
            }
        }
    }
}

@Composable
private fun LockedNetworkCard(
    profile: NetworkProfile,
    lockEnabled: Boolean,
    netState: NetworkLockState,
    connection: Connection?,
    hasSixGhz: Boolean,
    accessReady: Boolean,
    busy: Boolean,
    onChangeBand: (TargetBand) -> Unit,
    onChangeFallback: (FallbackMode) -> Unit,
    onForceRepin: () -> Unit,
    onRetype: () -> Unit,
    onRemoveOne: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val tokens = LocalBandTokens.current
    val statusText = networkStatusLabel(lockEnabled, profile, netState, connection)
    val bandChoices = buildList {
        add(TargetBand.FAST_FIRST)
        add(TargetBand.FIVE_ONLY)
        if (hasSixGhz) add(TargetBand.SIX_ONLY)
        add(TargetBand.TWO_FOUR_ONLY)
    }

    SurfaceCard {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    profile.ssid.displayName(),
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    "${profile.security.label}  ·  ${
                        DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                            .format(Date(profile.created))
                    }",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant
                )
            }
            Surface(shape = CircleShape, color = colors.primaryContainer) {
                Text(
                    profile.targetBand.shortLabel,
                    Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
                    color = colors.onPrimaryContainer,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                statusText,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = if (netState.authFailed) colors.error else colors.onSurface
            )
            val pinnedLabel = netState.pinnedBssid ?: profile.allowedBssids.joinToString(", ").ifEmpty { null }
            if (pinnedLabel != null) {
                Text(
                    "Pin BSSID: $pinnedLabel",
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant
                )
            }
            if (netState.totalRepins > 0) {
                Text(
                    "Pemulihan otomatis: ${netState.totalRepins}×",
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.signalGreen
                )
            }
        }

        if (profile.remembered) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Target band", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                SegmentedPillBar(
                    options = bandChoices,
                    selected = profile.targetBand,
                    label = { it.shortLabel },
                    enabled = !busy,
                    onSelect = onChangeBand
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Saat sinyal target hilang", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                SegmentedPillBar(
                    options = FallbackMode.entries,
                    selected = profile.fallbackMode,
                    label = { it.label },
                    enabled = !busy,
                    onSelect = onChangeFallback
                )
            }
        }

        HorizontalDivider(thickness = 0.5.dp, color = tokens.hairline)

        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (profile.remembered) {
                OutlinedButton(
                    onClick = onForceRepin,
                    enabled = !busy && accessReady && lockEnabled,
                    shape = CircleShape,
                    border = BorderStroke(1.dp, tokens.linkBlue.copy(alpha = 0.5f)),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier.heightIn(min = 44.dp)
                ) {
                    Text("Paksa kunci", color = tokens.linkBlue, maxLines = 1)
                }
            }
            if (profile.security != Security.OPEN) {
                TextButton(
                    onClick = onRetype,
                    enabled = !busy,
                    shape = CircleShape,
                    modifier = Modifier.heightIn(min = 44.dp)
                ) { Text("Sandi", maxLines = 1) }
            }
            Spacer(Modifier.weight(1f))
            TextButton(
                onClick = onRemoveOne,
                enabled = !busy,
                shape = CircleShape,
                colors = ButtonDefaults.textButtonColors(contentColor = colors.error),
                modifier = Modifier.heightIn(min = 44.dp)
            ) { Text("Hapus", maxLines = 1) }
        }
    }
}

@Composable
internal fun <T> SegmentedPillBar(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    enabled: Boolean,
    onSelect: (T) -> Unit
) {
    val tokens = LocalBandTokens.current
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .clip(CircleShape)
            .background(tokens.segmentedTrack)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        options.forEach { option ->
            val isSelected = option == selected
            Box(
                Modifier
                    .weight(1f)
                    .heightIn(min = 40.dp)
                    .clip(CircleShape)
                    .background(if (isSelected) tokens.segmentedSelected else Color.Transparent)
                    .clickable(enabled = enabled && !isSelected) { onSelect(option) }
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    label(option),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (isSelected) tokens.segmentedSelectedText else colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun NetworkScanCard(
    ssid: String,
    points: List<AccessPoint>,
    state: ScreenState,
    onQuickLock: () -> Unit,
    onSelectPoint: (AccessPoint) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val tokens = LocalBandTokens.current
    val alreadyLocked = state.config.profiles.any { it.ssid == ssid }
    val hasSupported = points.any { it.supportedForBand.isNotEmpty() }
    val bandsSummary = points.map { it.band }.distinct()
        .sortedByDescending { it.ordinal }
        .joinToString(" · ") { it.label }

    SurfaceCard {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    ssid.displayName(),
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    if (alreadyLocked) "$bandsSummary  ·  Tersimpan" else bandsSummary,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (alreadyLocked) tokens.signalGreen else colors.onSurfaceVariant
                )
            }
            if (hasSupported) {
                if (alreadyLocked) {
                    OutlinedButton(
                        onClick = onQuickLock,
                        enabled = !state.busy && !state.scanning,
                        shape = CircleShape,
                        border = BorderStroke(1.dp, tokens.linkBlue.copy(alpha = 0.55f)),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        modifier = Modifier.heightIn(min = 42.dp)
                    ) { Text("Atur", color = tokens.linkBlue, maxLines = 1) }
                } else {
                    FilledTonalButton(
                        onClick = onQuickLock,
                        enabled = !state.busy && !state.scanning,
                        shape = CircleShape,
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = colors.primaryContainer,
                            contentColor = tokens.linkBlue
                        ),
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
                        modifier = Modifier.heightIn(min = 42.dp)
                    ) { Text("Kunci", fontWeight = FontWeight.SemiBold, maxLines = 1) }
                }
            }
        }

        points.forEachIndexed { index, point ->
            if (index > 0) HorizontalDivider(thickness = 0.5.dp, color = tokens.hairline)
            val checked = point in state.selected
            val allowed = !state.busy && !state.scanning && point.supportedForBand.isNotEmpty()
            val isCurrentAp = state.connection?.bssid.equals(point.bssid, ignoreCase = true)

            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .toggleable(checked, allowed, Role.Checkbox) { onSelectPoint(point) }
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                SignalBars(
                    rssi = point.rssi,
                    activeColor = if (point.band.selectable) tokens.signalGreen else colors.onSurfaceVariant,
                    inactiveColor = tokens.hairline
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        BandPill(point.band, emphasized = point.band.selectable)
                        Text(
                            "${point.frequency} MHz · ${point.rssi} dBm",
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontFamily = FontFamily.Monospace,
                                fontFeatureSettings = "tnum"
                            ),
                            color = colors.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            point.bssid,
                            fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                            maxLines = 1
                        )
                        Text(
                            "·",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant
                        )
                        Text(
                            when {
                                point.modes.isEmpty() -> "Tak didukung"
                                point.modes.size == 2 -> "WPA3 / WPA2"
                                else -> point.modes.first().label
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isCurrentAp) tokens.signalGreen else colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                SelectionDot(checked = checked, enabled = allowed)
            }
        }
    }
}

@Composable
private fun SelectionDot(checked: Boolean, enabled: Boolean) {
    val colors = MaterialTheme.colorScheme
    val tokens = LocalBandTokens.current
    Box(
        Modifier
            .size(24.dp)
            .clip(CircleShape)
            .background(if (checked) colors.primary else Color.Transparent)
            .border(
                width = if (checked) 0.dp else 1.5.dp,
                color = when {
                    checked -> Color.Transparent
                    enabled -> colors.outline
                    else -> tokens.hairline
                },
                shape = CircleShape
            ),
        contentAlignment = Alignment.Center
    ) {
        if (checked) {
            CheckGlyph(color = colors.onPrimary, size = 14.dp)
        }
    }
}

@Composable
private fun MessagePill(message: String, onDismiss: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colors.primaryContainer,
        contentColor = colors.onPrimaryContainer
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                message,
                Modifier
                    .weight(1f)
                    .padding(vertical = 8.dp),
                style = MaterialTheme.typography.bodyMedium
            )
            TextButton(
                onClick = onDismiss,
                shape = CircleShape,
                modifier = Modifier.heightIn(min = 44.dp)
            ) { Text("Tutup", color = colors.onPrimaryContainer) }
        }
    }
}

private sealed interface Diagnostic {
    data object ApprovalPending : Diagnostic
    data object ApprovalRejected : Diagnostic
    data class AuthFailed(val ssid: String) : Diagnostic
    data class SavedCopyBlocking(val ssid: String) : Diagnostic
    data object ServiceRefused : Diagnostic
}

private fun activeDiagnostic(state: ScreenState): Diagnostic? {
    val rt = state.runtime
    if (rt.approval == SuggestionApproval.REJECTED) return Diagnostic.ApprovalRejected
    if (rt.approval == SuggestionApproval.PENDING) return Diagnostic.ApprovalPending
    val failed = state.config.profiles.firstOrNull { rt.states[it.ssid]?.authFailed == true }
    if (failed != null) return Diagnostic.AuthFailed(failed.ssid)
    val blocking = state.config.profiles.firstOrNull { rt.states[it.ssid]?.savedCopyBlocking == true }
    if (blocking != null) return Diagnostic.SavedCopyBlocking(blocking.ssid)
    val conn = state.connection
    if (state.config.lockEnabled && conn != null && conn.viaSuggestion == false) {
        val matched = state.config.profiles.find { it.ssid == conn.ssid && it.remembered }
        if (matched != null && !conn.matches(matched)) {
            return Diagnostic.SavedCopyBlocking(matched.ssid)
        }
    }
    if (rt.serviceRefused && state.config.lockEnabled && state.config.profiles.any { it.remembered }) {
        return Diagnostic.ServiceRefused
    }
    return null
}

@Composable
private fun DiagnosticCard(
    diagnostic: Diagnostic,
    wifiSettings: () -> Unit,
    onRestartWatcher: () -> Unit,
    onRetypePassword: (String) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val tokens = LocalBandTokens.current
    val isError = diagnostic is Diagnostic.ApprovalRejected || diagnostic is Diagnostic.AuthFailed
    val container = if (isError) colors.errorContainer else tokens.warningOrangeContainer
    val accent = if (isError) colors.onErrorContainer else tokens.warningOrange

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = container,
        contentColor = accent
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AlertGlyph(color = accent, size = 18.dp)
                Text(
                    when (diagnostic) {
                        Diagnostic.ApprovalPending -> "Setujui saran Wi-Fi Android"
                        Diagnostic.ApprovalRejected -> "Saran Wi-Fi diblokir Android"
                        is Diagnostic.AuthFailed -> "Sandi Wi-Fi ditolak router"
                        is Diagnostic.SavedCopyBlocking -> "Profil Wi-Fi lama menghalangi"
                        Diagnostic.ServiceRefused -> "Pemantau latar belakang tertahan"
                    },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = accent
                )
            }
            Text(
                when (diagnostic) {
                    Diagnostic.ApprovalPending ->
                        "Tarik panel notifikasi Android lalu ketuk Izinkan pada permintaan saran Wi-Fi MyBandLock."
                    Diagnostic.ApprovalRejected ->
                        "Android memblokir saran dari MyBandLock. Buka Setelan Wi-Fi lalu izinkan kembali kontrol jaringan."
                    is Diagnostic.AuthFailed ->
                        "Router menolak sandi untuk ${diagnostic.ssid.displayName()}. Periksa huruf besar/kecil lalu ketik ulang."
                    is Diagnostic.SavedCopyBlocking ->
                        "HP masih tersambung lewat profil lama \"${diagnostic.ssid.displayName()}\" milik Android. Buka Setelan Wi-Fi → pilih jaringan ini → ketuk Lupakan."
                    Diagnostic.ServiceRefused ->
                        "Android mencegah pemantau berjalan di latar belakang. Aktifkan izin Lokasi sepanjang waktu dan baterai tanpa batas."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = accent
            )
            when (diagnostic) {
                Diagnostic.ApprovalPending -> Unit
                Diagnostic.ApprovalRejected, is Diagnostic.SavedCopyBlocking -> {
                    Button(
                        onClick = wifiSettings,
                        shape = CircleShape,
                        modifier = Modifier.heightIn(min = 44.dp)
                    ) { Text("Buka Setelan Wi-Fi", maxLines = 1) }
                }
                is Diagnostic.AuthFailed -> {
                    Button(
                        onClick = { onRetypePassword(diagnostic.ssid) },
                        shape = CircleShape,
                        modifier = Modifier.heightIn(min = 44.dp)
                    ) { Text("Ketik ulang sandi", maxLines = 1) }
                }
                Diagnostic.ServiceRefused -> {
                    Button(
                        onClick = onRestartWatcher,
                        shape = CircleShape,
                        modifier = Modifier.heightIn(min = 44.dp)
                    ) { Text("Aktifkan ulang pemantau", maxLines = 1) }
                }
            }
        }
    }
}

@Composable
private fun AccessChecklistCard(
    access: Access,
    denied: Boolean,
    hasProfiles: Boolean,
    onDismissOptional: () -> Unit,
    requestLocation: () -> Unit,
    requestBackgroundLocation: () -> Unit,
    requestNotifications: () -> Unit,
    appSettings: () -> Unit,
    locationSettings: () -> Unit,
    wifiSettings: () -> Unit,
    batterySettings: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    SurfaceCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (!access.ready) "Siapkan akses wajib" else "Pengaturan latar belakang",
                Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium,
                color = colors.onSurface
            )
            if (access.ready) {
                TextButton(
                    onClick = onDismissOptional,
                    shape = CircleShape,
                    modifier = Modifier.heightIn(min = 40.dp)
                ) { Text("Nanti") }
            }
        }
        Text(
            if (!access.ready) {
                "Android mewajibkan lokasi presisi untuk membaca nama dan BSSID Wi-Fi. MyBandLock 100% offline dan tidak melacak posisi."
            } else {
                "Lengkapi pengaturan berikut agar pemantau tetap berjalan stabil saat layar mati atau aplikasi ditutup."
            },
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant
        )
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (!access.ready) {
                RequirementRow(access.precise, "Izin lokasi presisi")
                RequirementRow(access.location, "Layanan lokasi perangkat")
                RequirementRow(access.wifi, "Wi-Fi aktif")
            }
            if (access.ready || hasProfiles) {
                RequirementRow(access.backgroundLocation, "Lokasi sepanjang waktu")
                RequirementRow(access.notifications, "Notifikasi status & peringatan")
                RequirementRow(access.ignoringBatteryOptimizations, "Penggunaan baterai tanpa batas")
            }
        }
        when {
            !access.precise -> {
                if (!denied) {
                    Button(
                        onClick = requestLocation,
                        shape = CircleShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) { Text("Izinkan lokasi presisi", maxLines = 1) }
                } else {
                    Text(
                        "Buka Izin → Lokasi, lalu aktifkan Lokasi presisi.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                }
                OutlinedButton(
                    onClick = appSettings,
                    shape = CircleShape,
                    border = BorderStroke(1.dp, LocalBandTokens.current.linkBlue.copy(alpha = 0.5f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = LocalBandTokens.current.linkBlue),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                ) { Text("Setelan aplikasi", maxLines = 1) }
            }
            !access.location -> {
                Button(
                    onClick = locationSettings,
                    shape = CircleShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                ) { Text("Aktifkan lokasi perangkat", maxLines = 1) }
            }
            !access.wifi -> {
                Button(
                    onClick = wifiSettings,
                    shape = CircleShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                ) { Text("Buka setelan Wi-Fi", maxLines = 1) }
            }
            !access.backgroundLocation -> {
                Button(
                    onClick = requestBackgroundLocation,
                    shape = CircleShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                ) { Text("Izinkan lokasi sepanjang waktu", maxLines = 1) }
            }
            !access.notifications -> {
                Button(
                    onClick = requestNotifications,
                    shape = CircleShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                ) { Text("Izinkan notifikasi", maxLines = 1) }
            }
            !access.ignoringBatteryOptimizations -> {
                OutlinedButton(
                    onClick = batterySettings,
                    shape = CircleShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                ) { Text("Atur baterai di Info Aplikasi", maxLines = 1) }
                Text(
                    "Buka Baterai pada halaman Info Aplikasi lalu pilih Tanpa pembatasan agar sistem Android tidak menghentikan pemantau.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun RequirementRow(ok: Boolean, title: String) {
    val tokens = LocalBandTokens.current
    val colors = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(
            Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(if (ok) tokens.signalGreenContainer else tokens.neutralPill),
            contentAlignment = Alignment.Center
        ) {
            if (ok) {
                CheckGlyph(color = tokens.signalGreen, size = 13.dp)
            } else {
                Canvas(Modifier.size(6.dp)) { drawCircle(colors.onSurfaceVariant.copy(alpha = 0.5f)) }
            }
        }
        Text(
            title,
            Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurface
        )
        Text(
            if (ok) "Siap" else "Belum",
            style = MaterialTheme.typography.labelMedium,
            color = if (ok) tokens.signalGreen else colors.onSurfaceVariant
        )
    }
}

@Composable
private fun BandPill(band: Band, emphasized: Boolean) {
    val tokens = LocalBandTokens.current
    val bg = if (emphasized) tokens.signalGreenContainer else tokens.neutralPill
    val fg = if (emphasized) tokens.signalGreen else tokens.neutralPillText
    Surface(shape = CircleShape, color = bg) {
        Text(
            band.label,
            Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            color = fg,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

@Composable
private fun SurfaceCard(content: @Composable ColumnScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    val tokens = LocalBandTokens.current
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = colors.surface,
        border = BorderStroke(0.6.dp, tokens.hairline)
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content
        )
    }
}

@Composable
internal fun Hint(text: String) = Text(
    text,
    style = MaterialTheme.typography.bodySmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant
)
