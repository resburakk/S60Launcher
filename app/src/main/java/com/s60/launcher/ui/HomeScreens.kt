package com.s60.launcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.s60.launcher.Actions
import com.s60.launcher.AppEntry
import com.s60.launcher.AppRepository
import com.s60.launcher.NetState
import com.s60.launcher.NotifInfo
import com.s60.launcher.NotifStore
import com.s60.launcher.Prefs
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val TR = Locale("tr", "TR")

@Composable
fun HomeScreen(
    repo: AppRepository,
    prefs: Prefs,
    operator: String,
    onOpenMenu: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenMedia: () -> Unit,
) {
    val ctx = LocalContext.current
    val now by rememberNow()
    val battery by rememberBattery()
    val is24 = android.text.format.DateFormat.is24HourFormat(ctx)
    val shortcuts = repo.shortcuts(prefs)
    val left = repo.leftSoftkey(prefs)
    val right = repo.rightSoftkey(prefs)
    val leftIsMedia = prefs.leftSoftkey == Prefs.KEY_MEDIA
    val rightIsMedia = prefs.rightSoftkey == Prefs.KEY_MEDIA
    val signal by rememberPolled(5000) { NetState.signalLevel(ctx) }
    val wlan by rememberPolled(4000) { NetState.wlanStatus(ctx) }
    val barHidden = !prefs.showStatusBar
    val notifPerm by rememberPolled(3000) { NotifStore.hasPermission(ctx) }
    val notifs = NotifStore.items.value
    var selected by remember(prefs.homeStyle) { mutableIntStateOf(-1) }

    fun tapShortcut(i: Int) {
        if (prefs.singleTapOpen || selected == i) {
            selected = i
            Actions.launch(ctx, shortcuts[i])
        } else selected = i
    }

    val swipe = prefs.swipeUpForMenu
    Column(
        Modifier
            .fillMaxSize()
            .metalBackground()
            .pointerInput(Unit) { detectTapGestures(onLongPress = { onOpenSettings() }) }
            .pointerInput(Unit) {
                var total = 0f
                detectHorizontalDragGestures(
                    onDragStart = { total = 0f },
                    onDragEnd = { if (kotlin.math.abs(total) > 160f) onOpenMedia() },
                    onHorizontalDrag = { _, dx -> total += dx }
                )
            }
            .pointerInput(swipe) {
                if (!swipe) return@pointerInput
                var total = 0f
                detectVerticalDragGestures(
                    onDragStart = { total = 0f },
                    onDragEnd = { if (total < -120f) onOpenMenu() },
                    onVerticalDrag = { _, dy -> total += dy }
                )
            }
    ) {
        // çubuk gizliyken kamera deliğinin altında kal
        Box(
            Modifier.weight(1f).fillMaxWidth().windowInsetsPadding(
                WindowInsets.statusBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Top)
            )
        ) {
            val extras = HomeExtras(
                signal = signal,
                wlan = wlan,
                showSearch = prefs.showSearchRow,
                showWlan = prefs.showWlanRow,
                onSearch = onOpenSearch,
                onWlan = { NetState.openWifiPanel(ctx) },
                showNotifs = barHidden,
                notifPerm = notifPerm,
                notifs = notifs,
                repo = repo,
                barVisible = prefs.shortcutBarVisible,
                barRadius = prefs.shortcutBarRadius,
            )
            if (prefs.homeStyle == Prefs.STYLE_N96) {
                N96Home(now, is24, operator, battery, shortcuts, selected, ::tapShortcut, extras)
            } else {
                N95Home(now, is24, operator, battery, shortcuts, selected, ::tapShortcut, extras)
            }
        }
        val centerLabel = if (!prefs.singleTapOpen && selected in shortcuts.indices) "Aç" else "Menü"
        SoftkeyBar(
            left = if (leftIsMedia) "Multimedya" else left?.label ?: "",
            center = centerLabel,
            right = if (rightIsMedia) "Multimedya" else right?.label ?: "",
            onLeft = { if (leftIsMedia) onOpenMedia() else left?.let { Actions.launch(ctx, it) } },
            onCenter = {
                if (centerLabel == "Aç") Actions.launch(ctx, shortcuts[selected]) else onOpenMenu()
            },
            onRight = { if (rightIsMedia) onOpenMedia() else right?.let { Actions.launch(ctx, it) } },
            onRightLong = { Actions.voiceAssistant(ctx) },
        )
    }
}

private class HomeExtras(
    val signal: Int,
    val wlan: String,
    val showSearch: Boolean,
    val showWlan: Boolean,
    val onSearch: () -> Unit,
    val onWlan: () -> Unit,
    val showNotifs: Boolean,
    val notifPerm: Boolean,
    val notifs: List<NotifInfo>,
    val repo: AppRepository,
    val barVisible: Boolean,
    val barRadius: Int,
)

/** Bildirim çubuğu gizliyken: son bildirimler ana ekranda (S60 bekleme ekranındaki "1 yeni mesaj" gibi) */
@Composable
private fun NotifLines(extras: HomeExtras) {
    if (!extras.showNotifs) return
    val ctx = LocalContext.current
    if (!extras.notifPerm) {
        Row(
            Modifier.fillMaxWidth().clickable { NotifStore.openPermissionSettings(ctx) }.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            S60Text("✉", size = 15.sp, color = Color(0xFF9AD0FF))
            Spacer(Modifier.width(10.dp))
            S60Text("Bildirimleri burada görmek için izin ver", size = 14.sp, color = Color(0xFF9AD0FF))
        }
        return
    }
    val list = extras.notifs
    if (list.isEmpty()) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            S60Text("✉", size = 15.sp, color = S60.textDim)
            Spacer(Modifier.width(10.dp))
            S60Text("Yeni bildirim yok", size = 14.sp, color = S60.textDim)
        }
        return
    }
    list.take(4).forEach { n ->
        val app = extras.repo.apps.value.firstOrNull { it.pkg == n.pkg }
        Row(
            Modifier
                .fillMaxWidth()
                .clickable { NotifStore.open(ctx, n) }
                .padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (app != null) AppIcon(app, 20.dp) else Spacer(Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                S60Text(
                    n.appLabel + if (n.title.isNotBlank()) ": " + n.title else "",
                    size = 14.sp, weight = FontWeight.Medium
                )
                if (n.text.isNotBlank()) S60Text(n.text, size = 12.sp, color = S60.textDim)
            }
        }
    }
    Row(
        Modifier.fillMaxWidth().clickable { NotifStore.expandPanel(ctx) }.padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        S60Text(
            if (list.size > 4) "Tüm bildirimler (${list.size}) ›" else "Bildirim panelini aç ›",
            size = 13.sp, color = Color(0xFF9AD0FF)
        )
    }
}

/** Bekleme ekranındaki "Ara" satırı (N95 8GB'de eklenen arama şeridi) */
@Composable
private fun SearchRow(onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SearchGlyph(18.dp)
        Spacer(Modifier.width(10.dp))
        S60Text("Ara", size = 15.sp, color = S60.textDim)
    }
}

/** "WLAN: ..." satırı, dokununca Wi-Fi paneli açılır */
@Composable
private fun WlanRow(status: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        WlanGlyph(18.dp, on = status == "Bağlı")
        Spacer(Modifier.width(10.dp))
        S60Text("WLAN: $status", size = 15.sp, color = S60.textDim)
    }
}

// ---------------- N95 düzeni: büyük saat + yatay kısayol şeridi ----------------

@Composable
private fun N95Home(
    now: Long,
    is24: Boolean,
    operator: String,
    battery: BatteryInfo,
    shortcuts: List<AppEntry>,
    selected: Int,
    onTap: (Int) -> Unit,
    extras: HomeExtras,
) {
    val ctx = LocalContext.current
    val timeFmt = remember(is24) { SimpleDateFormat(if (is24) "HH:mm" else "h:mm", TR) }
    val dateFmt = remember { SimpleDateFormat("EEE dd.MM.yyyy", TR) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SignalBars(extras.signal)
            Spacer(Modifier.width(8.dp))
            S60Text(
                timeFmt.format(Date(now)), size = 54.sp, weight = FontWeight.Light,
                color = Color(0xFFE8E8E8)
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                S60Text(operator, size = 22.sp, weight = FontWeight.Medium)
                Spacer(Modifier.height(4.dp))
                S60Text(dateFmt.format(Date(now)), size = 14.sp, color = S60.textDim)
            }
            BatteryBars(battery)
        }
        Spacer(Modifier.height(18.dp))

        // kısayol şeridi
        Panel(Modifier.fillMaxWidth(), visible = extras.barVisible, radius = extras.barRadius.dp) {
            Row(
                Modifier.fillMaxWidth().padding(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (shortcuts.isEmpty()) {
                    S60Text("Kısayol yok — Ayarlar'dan ekle", size = 14.sp, color = S60.textDim, modifier = Modifier.padding(12.dp))
                }
                // eşit genişlikte hücreler: 7 simge (N95 8GB) dar ekranda da sığar
                shortcuts.forEachIndexed { i, app ->
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        Box(
                            Modifier
                                .s60Highlight(i == selected)
                                .clickable { onTap(i) }
                                .padding(5.dp)
                        ) { AppIcon(app, if (shortcuts.size > 7) 32.dp else 38.dp) }
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        if (extras.showSearch) SearchRow(extras.onSearch)
        if (extras.showWlan) WlanRow(extras.wlan, extras.onWlan)
        NotifLines(extras)
        Spacer(Modifier.height(2.dp))

        // bilgi satırları (S60'daki "WLAN" satırının yerine gerçek bilgiler)
        val alarm = remember(now / 60000) { Actions.nextAlarm(ctx) }
        val alarmText = if (alarm != null)
            "Alarm: " + SimpleDateFormat(if (is24) "EEE HH:mm" else "EEE h:mm a", TR).format(Date(alarm))
        else "Alarm kurulu değil"
        InfoLine(alarmText)
        InfoLine("Pil: %${battery.level}" + if (battery.charging) "  •  Şarj oluyor" else "")
        if (selected in shortcuts.indices) InfoLine(shortcuts[selected].label, bright = true)
    }
}

@Composable
private fun InfoLine(text: String, bright: Boolean = false) {
    Row(Modifier.padding(vertical = 4.dp, horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(8.dp).background(
                Brush.verticalGradient(listOf(Color(0xFF9AD0FF), Color(0xFF2F7FD0))),
                androidx.compose.foundation.shape.CircleShape
            )
        )
        Spacer(Modifier.width(10.dp))
        S60Text(text, size = 15.sp, color = if (bright) S60.text else S60.textDim)
    }
}

// ---------------- N96 düzeni: analog saat + dikey "Kısayollar" listesi ----------------

@Composable
private fun N96Home(
    now: Long,
    is24: Boolean,
    operator: String,
    battery: BatteryInfo,
    shortcuts: List<AppEntry>,
    selected: Int,
    onTap: (Int) -> Unit,
    extras: HomeExtras,
) {
    val dateFmt = remember { SimpleDateFormat("EEE dd.MM.yyyy", TR) }
    val timeFmt = remember(is24) { SimpleDateFormat(if (is24) "HH:mm" else "h:mm", TR) }
    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SignalBars(extras.signal)
            Spacer(Modifier.width(8.dp))
            AnalogClock(now, 48.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                S60Text(operator, size = 21.sp, weight = FontWeight.Bold)
                S60Text(dateFmt.format(Date(now)) + "   " + timeFmt.format(Date(now)), size = 13.sp, color = S60.textDim)
            }
            BatteryBars(battery)
        }
        Spacer(Modifier.height(12.dp))
        Box(
            Modifier.fillMaxWidth().height(1.dp)
                .background(Brush.horizontalGradient(listOf(Color(0x00FFFFFF), Color(0x55FFFFFF), Color(0x00FFFFFF))))
        )
        Spacer(Modifier.height(6.dp))
        if (extras.showSearch) SearchRow(extras.onSearch)
        if (extras.showWlan) WlanRow(extras.wlan, extras.onWlan)
        NotifLines(extras)
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 4.dp)) {
            StarBadge()
            Spacer(Modifier.width(10.dp))
            S60Text("Kısayollar", size = 17.sp, weight = FontWeight.Bold)
        }
        Spacer(Modifier.height(6.dp))
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            if (shortcuts.isEmpty()) {
                S60Text("Kısayol yok — Ayarlar'dan ekle", size = 14.sp, color = S60.textDim, modifier = Modifier.padding(12.dp))
            }
            shortcuts.forEachIndexed { i, app ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .s60Highlight(i == selected)
                        .clickable { onTap(i) }
                        .padding(horizontal = 8.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AppIcon(app, 30.dp)
                    Spacer(Modifier.width(14.dp))
                    S60Text(app.label, size = 16.sp)
                }
                if (i != selected && i + 1 != selected && i < shortcuts.lastIndex) {
                    Box(Modifier.fillMaxWidth().padding(start = 52.dp).height(1.dp).background(Color(0x22FFFFFF)))
                }
            }
        }
    }
}

@Composable
private fun StarBadge() {
    androidx.compose.foundation.Canvas(Modifier.size(22.dp)) {
        val r = size.minDimension / 2
        drawCircle(Brush.verticalGradient(listOf(Color(0xFF7FC4FF), Color(0xFF1C5FA8))), r)
        val path = androidx.compose.ui.graphics.Path()
        for (k in 0 until 10) {
            val ang = Math.toRadians((-90 + k * 36).toDouble())
            val rr = if (k % 2 == 0) r * 0.7f else r * 0.3f
            val x = center.x + (rr * kotlin.math.cos(ang)).toFloat()
            val y = center.y + (rr * kotlin.math.sin(ang)).toFloat()
            if (k == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        drawPath(path, Color.White)
    }
}
