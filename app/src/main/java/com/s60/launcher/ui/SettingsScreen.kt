package com.s60.launcher.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.s60.launcher.Actions
import com.s60.launcher.AppEntry
import com.s60.launcher.AppRepository
import com.s60.launcher.Prefs
import com.s60.launcher.RunningApps
import com.s60.launcher.WallpaperStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import com.s60.launcher.NotifStore

private sealed class SetOverlay {
    data class Choice(val title: String, val options: List<String>, val selected: Int, val onPick: (Int) -> Unit) : SetOverlay()
    data class TextInput(val title: String, val initial: String, val onOk: (String) -> Unit) : SetOverlay()
}

private sealed class Picker {
    data class Multi(val title: String, val max: Int, val initial: List<String>, val onDone: (List<String>) -> Unit) : Picker()
    data class Single(val title: String, val onPick: (String?) -> Unit) : Picker()
}

private data class SettingRow(val title: String, val value: String, val onClick: () -> Unit)

@Composable
fun SettingsScreen(repo: AppRepository, prefs: Prefs, onExit: () -> Unit) {
    val ctx = LocalContext.current
    val now by rememberNow()
    val is24 = android.text.format.DateFormat.is24HourFormat(ctx)
    var overlay by remember { mutableStateOf<SetOverlay?>(null) }
    var picker by remember { mutableStateOf<Picker?>(null) }
    var selected by remember { mutableStateOf(-1) }

    val scope = rememberCoroutineScope()
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            if (WallpaperStore.importFrom(ctx, uri)) {
                prefs.wallpaper = 3
                WallpaperStore.load(ctx, prefs)
            } else {
                android.widget.Toast.makeText(ctx, "Resim alınamadı", android.widget.Toast.LENGTH_SHORT).show()
            }
        }
    }
    fun pickWallpaper() = pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))

    val p = picker
    if (p != null) {
        AppPicker(repo, p, onClose = { picker = null })
        return
    }

    BackHandler { if (overlay != null) overlay = null else onExit() }

    fun onOff(b: Boolean) = if (b) "Açık" else "Kapalı"
    fun appName(key: String?, default: AppEntry?): String = when {
        key == null -> (default?.label ?: "Yok") + " (varsayılan)"
        key.isEmpty() -> "Yok"
        key == Prefs.KEY_MEDIA -> "Multimedya menüsü"
        else -> repo.find(key)?.label ?: "Yok"
    }

    val rows = listOf(
        SettingRow("Ana ekran düzeni", if (prefs.homeStyle == Prefs.STYLE_N96) "N96 — kısayol listesi" else "N95 — büyük saat + kısayol şeridi") {
            overlay = SetOverlay.Choice(
                "Ana ekran düzeni",
                listOf("N95 — büyük saat + kısayol şeridi", "N96 — kısayol listesi"),
                if (prefs.homeStyle == Prefs.STYLE_N96) 1 else 0
            ) { prefs.homeStyle = if (it == 1) Prefs.STYLE_N96 else Prefs.STYLE_N95 }
        },
        SettingRow("Operatör adı", prefs.operatorName.ifBlank { "Otomatik (${Actions.systemOperator(ctx)})" }) {
            overlay = SetOverlay.TextInput("Operatör adı (boş = otomatik)", prefs.operatorName) { prefs.operatorName = it }
        },
        SettingRow("N95 kısayolları", "${(prefs.shortcutsN95 ?: repo.defaultN95Shortcuts()).size} uygulama (en fazla 8)") {
            picker = Picker.Multi("N95 kısayolları", 8, prefs.shortcutsN95 ?: repo.defaultN95Shortcuts()) { prefs.shortcutsN95 = it }
        },
        SettingRow("N96 kısayolları", "${(prefs.shortcutsN96 ?: repo.defaultN96Shortcuts()).size} uygulama (en fazla 12)") {
            picker = Picker.Multi("N96 kısayolları", 12, prefs.shortcutsN96 ?: repo.defaultN96Shortcuts()) { prefs.shortcutsN96 = it }
        },
        SettingRow("Sol yazılım tuşu", appName(prefs.leftSoftkey, repo.defaultLeft())) {
            picker = Picker.Single("Sol yazılım tuşu") { prefs.leftSoftkey = it }
        },
        SettingRow("Sağ yazılım tuşu", appName(prefs.rightSoftkey, repo.defaultRight())) {
            picker = Picker.Single("Sağ yazılım tuşu") { prefs.rightSoftkey = it }
        },
        SettingRow(
            "Duvar kağıdı",
            when (prefs.wallpaper) {
                1 -> if (WallpaperStore.defaultResId(ctx) != 0) "1 — Varsayılan" else "1 — Varsayılan (henüz eklenmedi, metal gösteriliyor)"
                3 -> "3 — Galeriden seçilen"
                else -> "2 — Fırçalanmış metal"
            }
        ) {
            overlay = SetOverlay.Choice(
                "Duvar kağıdı",
                listOf("1 — Varsayılan", "2 — Fırçalanmış metal", "3 — Galeriden seç…"),
                prefs.wallpaper - 1
            ) {
                when (it) {
                    0 -> prefs.wallpaper = 1
                    1 -> prefs.wallpaper = 2
                    else -> pickWallpaper()
                }
                Unit
            }
        },
        SettingRow("Duvar kağıdı karartma", "%${prefs.wallpaperDim}") {
            val opts = listOf(0, 15, 25, 40, 55)
            overlay = SetOverlay.Choice("Duvar kağıdı karartma", opts.map { "%$it" }, opts.indexOf(prefs.wallpaperDim)) {
                prefs.wallpaperDim = opts[it]
            }
        },
        SettingRow("Kısayol barı (N95)", if (prefs.shortcutBarVisible) "Görünür" else "Görünmez") {
            prefs.shortcutBarVisible = !prefs.shortcutBarVisible
        },
        SettingRow("Kısayol barı köşeleri", radiusName(prefs.shortcutBarRadius)) {
            val opts = listOf(4, 12, 20, 28, 40)
            overlay = SetOverlay.Choice("Kısayol barı köşeleri", opts.map { radiusName(it) }, opts.indexOf(prefs.shortcutBarRadius)) {
                prefs.shortcutBarRadius = opts[it]
            }
        },
        SettingRow("Menü görünümü", MENU_VIEWS.firstOrNull { it.first == prefs.menuView }?.second ?: "Izgara") {
            overlay = SetOverlay.Choice(
                "Menü görünümü", MENU_VIEWS.map { it.second },
                MENU_VIEWS.indexOfFirst { it.first == prefs.menuView }
            ) { prefs.menuView = MENU_VIEWS[it].first }
        },
        SettingRow("Izgarada 12 simge sığdır", onOff(prefs.fitTwelve) + if (prefs.fitTwelve) " — 3 x 4, S60 gibi" else "") {
            prefs.fitTwelve = !prefs.fitTwelve
        },
        SettingRow("Simge animasyonu", onOff(prefs.iconAnimation)) { prefs.iconAnimation = !prefs.iconAnimation },
        SettingRow("Yazı tipi", if (prefs.s60Font) "S60 tarzı (dar)" else "Sistem") { prefs.s60Font = !prefs.s60Font },
        SettingRow("Yazı boyutu", listOf("Küçük", "Normal", "Büyük")[prefs.textSize.coerceIn(0, 2)]) {
            overlay = SetOverlay.Choice("Yazı boyutu", listOf("Küçük", "Normal", "Büyük"), prefs.textSize) { prefs.textSize = it }
        },
        SettingRow("Ekran döndürme", if (prefs.autoRotate) "Otomatik (yatay da olur)" else "Sadece dikey") {
            prefs.autoRotate = !prefs.autoRotate
        },
        SettingRow(
            "Mavi nokta (son açılan uygulamalar)",
            when {
                !prefs.showRunningDots -> "Kapalı"
                RunningApps.hasPermission(ctx) -> "Açık"
                else -> "Açık — Kullanım erişimi izni gerekli (dokun)"
            }
        ) {
            if (prefs.showRunningDots && !RunningApps.hasPermission(ctx)) {
                overlay = SetOverlay.Choice("Mavi nokta", listOf("Kullanım erişimi izni ver", "Mavi noktayı kapat"), -1) {
                    if (it == 0) RunningApps.openPermissionSettings(ctx) else prefs.showRunningDots = false
                }
            } else prefs.showRunningDots = !prefs.showRunningDots
        },
        SettingRow("Ana ekranda Arama satırı", onOff(prefs.showSearchRow)) { prefs.showSearchRow = !prefs.showSearchRow },
        SettingRow("Ana ekranda WLAN satırı", onOff(prefs.showWlanRow)) { prefs.showWlanRow = !prefs.showWlanRow },
        SettingRow("Menü sütun sayısı", "${prefs.menuColumns}") {
            overlay = SetOverlay.Choice("Menü sütun sayısı", listOf("3 (S60 5. sürüm)", "4", "5"), prefs.menuColumns - 3) {
                prefs.menuColumns = it + 3
            }
        },
        SettingRow("Simge boyutu", listOf("Küçük", "Orta", "Büyük")[prefs.iconSize.coerceIn(0, 2)]) {
            overlay = SetOverlay.Choice("Simge boyutu", listOf("Küçük", "Orta", "Büyük"), prefs.iconSize) { prefs.iconSize = it }
        },
        SettingRow("Tek dokunuşla aç", onOff(prefs.singleTapOpen) + if (prefs.singleTapOpen) "" else " — önce seç, sonra aç") {
            prefs.singleTapOpen = !prefs.singleTapOpen
        },
        SettingRow("Otomatik klasörler", onOff(prefs.autoFolders)) { prefs.autoFolders = !prefs.autoFolders },
        SettingRow("Yukarı kaydırınca menü", onOff(prefs.swipeUpForMenu)) { prefs.swipeUpForMenu = !prefs.swipeUpForMenu },
        SettingRow(
            "Ekran çerçevesi (OLED siyah kenar)",
            if (!prefs.blackBars) "Kapalı"
            else if (prefs.frameMode == 2) "N96 oranı (3:4)" else "Kenarlar"
        ) {
            overlay = SetOverlay.Choice(
                "Ekran çerçevesi",
                listOf("Kapalı (tam ekran)", "N96 oranı — 240 x 320 (3:4)", "Kenarlar — üst/alt ve yan yüzde"),
                if (!prefs.blackBars) 0 else if (prefs.frameMode == 2) 1 else 2
            ) {
                when (it) {
                    0 -> prefs.blackBars = false
                    1 -> { prefs.blackBars = true; prefs.frameMode = 2 }
                    else -> { prefs.blackBars = true; prefs.frameMode = 1 }
                }
                Unit
            }
        },
        SettingRow("Yan kenar kalınlığı", "%${prefs.sideBarSize}") {
            val opts = listOf(0, 2, 4, 6, 8, 10)
            overlay = SetOverlay.Choice("Yan kenar kalınlığı (sağ ve sol)", opts.map { "%$it" }, opts.indexOf(prefs.sideBarSize)) {
                prefs.sideBarSize = opts[it]
            }
        },
        SettingRow("Üst/alt kenar yüksekliği", if (prefs.frameMode == 2) "N96 oranında otomatik" else "%${prefs.blackBarSize}") {
            val opts = listOf(4, 6, 8, 10, 12, 15, 18)
            overlay = SetOverlay.Choice("Üst/alt kenar (Kenarlar modunda)", opts.map { "%$it" }, opts.indexOf(prefs.blackBarSize)) {
                prefs.blackBarSize = opts[it]
                prefs.frameMode = 1
            }
        },
        SettingRow(
            "Bildirim çubuğu",
            if (prefs.showStatusBar) "Açık (Android çubuğu)" else "Kapalı — bilgiler S60 şeridinde ve ana ekranda"
        ) { prefs.showStatusBar = !prefs.showStatusBar },
        SettingRow(
            "Üst durum şeridi (çubuk kapalıyken)",
            if (prefs.showStrip) "Açık — Menü, Multimedya ve Ayarlar'da" else "Kapalı"
        ) { prefs.showStrip = !prefs.showStrip },
        SettingRow(
            "Bildirimleri ana ekranda göster",
            if (NotifStore.hasPermission(ctx)) "İzin verildi" else "İzin gerekli (dokun)"
        ) { NotifStore.openPermissionSettings(ctx) },
        SettingRow("Klasör ve sıra düzenini sıfırla", "${prefs.folderAssignments.size} özel atama") {
            overlay = SetOverlay.Choice("Klasör atamaları ve simge sırası sıfırlansın mı?", listOf("Evet, sıfırla", "Vazgeç"), -1) {
                if (it == 0) { prefs.folderAssignments = emptyMap(); prefs.itemOrder = emptyMap() }
            }
        },
        SettingRow("Kısayolları sıfırla", "Varsayılan kısayollara dön") {
            overlay = SetOverlay.Choice("Kısayollar sıfırlansın mı?", listOf("Evet, sıfırla", "Vazgeç"), -1) {
                if (it == 0) { prefs.shortcutsN95 = null; prefs.shortcutsN96 = null; prefs.leftSoftkey = null; prefs.rightSoftkey = null }
            }
        },
        SettingRow("Varsayılan ana ekran yap", "Android ana ekran ayarlarını aç") { Actions.homeSettings(ctx) },
        SettingRow("Hakkında", "S60 Launcher ${appVersion(ctx)}") { },
    )

    Box(Modifier.fillMaxSize().metalBackground()) {
        Column(Modifier.fillMaxSize()) {
            Column(Modifier.statusBarsPadding().displayCutoutPadding()) { S60Header("Ayarlar", now, is24) }
            val st = androidx.compose.foundation.lazy.rememberLazyListState()
            LazyColumn(state = st, modifier = Modifier.weight(1f).fillMaxWidth().s60Scrollbar(st).padding(start = 8.dp, end = 14.dp, top = 4.dp, bottom = 4.dp)) {
                items(rows.size) { i ->
                    val r = rows[i]
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .s60Highlight(i == selected)
                            .clickable { selected = i; r.onClick() }
                            .padding(horizontal = 12.dp, vertical = 9.dp)
                    ) {
                        S60Text(r.title, size = 16.sp, weight = FontWeight.Medium)
                        Spacer(Modifier.height(2.dp))
                        S60Text(r.value, size = 13.sp, color = if (i == selected) S60.text else S60.textDim)
                    }
                }
            }
            SoftkeyBar(
                left = "",
                center = "Değiştir",
                right = "Geri",
                onLeft = {},
                onCenter = { rows.getOrNull(selected)?.onClick?.invoke() },
                onRight = onExit,
            )
        }
        when (val o = overlay) {
            null -> Unit
            is SetOverlay.Choice -> S60ListPopup(
                title = o.title,
                options = o.options.mapIndexed { i, s -> S60Option((if (i == o.selected) "● " else "○ ") + s) { o.onPick(i) } },
                onDismiss = { if (overlay == o) overlay = null },
                selectedIndex = o.selected
            )
            is SetOverlay.TextInput -> S60TextDialog(o.title, o.initial, o.onOk) { if (overlay == o) overlay = null }
        }
    }
}

// ---------------- Uygulama seçici ----------------

@Composable
private fun AppPicker(repo: AppRepository, picker: Picker, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val now by rememberNow()
    val is24 = android.text.format.DateFormat.is24HourFormat(ctx)
    val chosen = remember { mutableStateListOf<String>().apply { if (picker is Picker.Multi) addAll(picker.initial) } }
    BackHandler { onClose() }

    Box(Modifier.fillMaxSize().metalBackground()) {
        Column(Modifier.fillMaxSize()) {
            Column(Modifier.statusBarsPadding().displayCutoutPadding()) {
                S60Header(
                    when (picker) {
                        is Picker.Multi -> "${picker.title} (${chosen.size}/${picker.max})"
                        is Picker.Single -> picker.title
                    },
                    now, is24
                )
            }
            val st = androidx.compose.foundation.lazy.rememberLazyListState()
            LazyColumn(state = st, modifier = Modifier.weight(1f).fillMaxWidth().s60Scrollbar(st).padding(start = 8.dp, end = 14.dp, top = 4.dp, bottom = 4.dp)) {
                if (picker is Picker.Single) {
                    item {
                        PickerRow(null, "Yok (boş bırak)", false, false) { picker.onPick(""); onClose() }
                    }
                    item {
                        PickerRow(null, "Varsayılan", false, false) { picker.onPick(null); onClose() }
                    }
                    item {
                        PickerRow(null, "Multimedya menüsü", false, false) { picker.onPick(Prefs.KEY_MEDIA); onClose() }
                    }
                }
                items(repo.apps.value, key = { it.key }) { app ->
                    val idx = chosen.indexOf(app.key)
                    PickerRow(app, app.label, picker is Picker.Multi, idx >= 0, if (idx >= 0) idx + 1 else 0) {
                        when (picker) {
                            is Picker.Single -> { picker.onPick(app.key); onClose() }
                            is Picker.Multi -> {
                                if (idx >= 0) chosen.removeAt(idx)
                                else if (chosen.size < picker.max) chosen.add(app.key)
                            }
                        }
                    }
                }
            }
            SoftkeyBar(
                left = if (picker is Picker.Multi) "Tamam" else "",
                center = if (picker is Picker.Multi) "Temizle" else "",
                right = "İptal",
                onLeft = {
                    if (picker is Picker.Multi) { picker.onDone(chosen.toList()); onClose() }
                },
                onCenter = { chosen.clear() },
                onRight = onClose,
            )
        }
    }
}

@Composable
private fun PickerRow(app: AppEntry?, label: String, checkable: Boolean, checked: Boolean, order: Int = 0, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .s60Highlight(checked)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (app != null) AppIcon(app, 32.dp) else Spacer(Modifier.size(32.dp))
        Spacer(Modifier.width(12.dp))
        S60Text(label, size = 16.sp, modifier = Modifier.weight(1f))
        if (checkable) {
            Box(
                Modifier
                    .size(24.dp)
                    .background(if (checked) Color(0xFFE8E8E8) else Color(0x22FFFFFF), RoundedCornerShape(4.dp))
                    .border(1.dp, Color(0xFFAAAAAA), RoundedCornerShape(4.dp)),
                contentAlignment = Alignment.Center
            ) {
                if (checked) S60Text("$order", size = 13.sp, color = Color.Black, weight = FontWeight.Bold)
            }
        }
    }
}

private fun appVersion(ctx: android.content.Context): String =
    try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "" } catch (_: Exception) { "" }

private fun radiusName(r: Int) = when {
    r <= 4 -> "Keskin"
    r <= 12 -> "Hafif yuvarlak"
    r <= 20 -> "Yuvarlak"
    r <= 28 -> "Çok yuvarlak"
    else -> "Hap şeklinde"
}
