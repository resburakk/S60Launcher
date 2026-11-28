package com.s60.launcher.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.sp
import com.s60.launcher.AppRepository
import com.s60.launcher.DeviceState
import com.s60.launcher.NetState
import com.s60.launcher.NotifInfo
import com.s60.launcher.NotifStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Sistem bildirim çubuğu gizlenince en üstte görünen S60 tarzı durum şeridi.
 * Sol: sinyal, mobil veri, bildirim simgeleri — Sağ: sessiz/BT/alarm/WLAN/pil/saat.
 * Ortada kamera deliği için boşluk bırakılır. Dokununca sistem bildirim paneli açılır.
 */
@Composable
fun StatusStrip(repo: AppRepository) {
    val ctx = LocalContext.current
    val density = LocalDensity.current
    val now by rememberNow()
    val battery by rememberBattery()
    val signal by rememberPolled(5000) { NetState.signalLevel(ctx) }
    val wlan by rememberPolled(4000) { NetState.wlanStatus(ctx) }
    val ringer by rememberPolled(3000) { DeviceState.ringer(ctx) }
    val bt by rememberPolled(5000) { DeviceState.bluetoothOn(ctx) }
    val mobile by rememberPolled(5000) { DeviceState.mobileData(ctx) }
    val airplane by rememberPolled(5000) { DeviceState.airplane(ctx) }
    val alarm by rememberPolled(30_000) { com.s60.launcher.Actions.nextAlarm(ctx) != null }
    val notifs = NotifStore.items.value
    val is24 = android.text.format.DateFormat.is24HourFormat(ctx)
    val fmt = remember(is24) { SimpleDateFormat(if (is24) "HH:mm" else "h:mm", Locale("tr", "TR")) }

    val cutoutTop = with(density) { WindowInsets.displayCutout.getTop(density).toDp() }
    val h = max(28.dp, cutoutTop)

    Column(
        Modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color(0xFF0A0A0A), Color(0xFF262626))))
            .clickable { NotifStore.expandPanel(ctx) }
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(h)
                .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // sol grup
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                if (airplane) S60Text("✈", size = 13.sp) else MiniSignal(signal)
                if (mobile) S60Text("⇅", size = 12.sp, color = Color(0xFF9AD0FF))
                NotifIcons(notifs, repo)
            }
            // kamera deliği için orta boşluk
            Spacer(Modifier.width(56.dp))
            // sağ grup
            Row(
                Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End)
            ) {
                if (ringer != null) Tag(if (ringer == "Titreşim") "TİT" else if (ringer == "Sessiz") "SES" else "RE")
                if (bt) Tag("BT")
                if (alarm) AnalogClock(now, 13.dp)
                if (wlan == "Bağlı") WlanGlyph(14.dp, on = true)
                S60Text("%${battery.level}", size = 12.sp, color = if (battery.charging) Color(0xFF8BE36B) else S60.text)
                MiniBattery(battery)
                S60Text(fmt.format(Date(now)), size = 13.sp, weight = FontWeight.Medium)
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFF555555)))
    }
}

@Composable
private fun NotifIcons(notifs: List<NotifInfo>, repo: AppRepository) {
    val pkgs = notifs.map { it.pkg }.distinct()
    val shown = pkgs.take(4)
    shown.forEach { pkg ->
        val app = repo.apps.value.firstOrNull { it.pkg == pkg }
        if (app != null) AppIcon(app, 15.dp)
        else Box(Modifier.size(7.dp).background(Color(0xFFDADADA), RoundedCornerShape(50)))
    }
    if (pkgs.size > shown.size) S60Text("+${pkgs.size - shown.size}", size = 11.sp, color = S60.textDim)
}

@Composable
private fun Tag(text: String) {
    Box(
        Modifier
            .border(1.dp, Color(0xFF9A9A9A), RoundedCornerShape(3.dp))
            .padding(horizontal = 3.dp)
    ) { S60Text(text, size = 9.sp, weight = FontWeight.Bold) }
}

/** Yatay küçük sinyal çubukları (5 adet) */
@Composable
private fun MiniSignal(level: Int, size: Dp = 16.dp) {
    Canvas(Modifier.size(size, 12.dp)) {
        val n = 5
        val gap = this.size.width * 0.06f
        val bw = (this.size.width - gap * (n - 1)) / n
        for (i in 0 until n) {
            val bh = this.size.height * (i + 1) / n
            drawRect(
                if (level >= 0 && i <= level) Color(0xFFEDEDED) else Color(0xFF4A4A4A),
                topLeft = Offset(i * (bw + gap), this.size.height - bh),
                size = Size(bw, bh)
            )
        }
    }
}

@Composable
private fun MiniBattery(info: BatteryInfo) {
    Canvas(Modifier.size(20.dp, 10.dp)) {
        val w = size.width
        val h = size.height
        val body = w * 0.88f
        drawRect(Color(0xFFBDBDBD), Offset.Zero, Size(body, h), style = androidx.compose.ui.graphics.drawscope.Stroke(1.5f))
        drawRect(Color(0xFFBDBDBD), Offset(body, h * 0.3f), Size(w - body, h * 0.4f))
        val fill = (body - 4f) * (info.level / 100f)
        val c = when {
            info.charging -> Color(0xFF8BE36B)
            info.level <= 15 -> Color(0xFFFF5A5A)
            else -> Color(0xFFEDEDED)
        }
        drawRect(c, Offset(2f, 2f), Size(fill.coerceAtLeast(0f), h - 4f))
    }
}
