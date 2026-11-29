package com.s60.launcher

import android.content.Context
import androidx.compose.runtime.mutableStateOf
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

/** Tüm ayarlar. Her değer Compose durumu olarak tutulur, değişince arayüz kendiliğinden yenilenir. */
class Prefs(context: Context) {

    private val sp = context.getSharedPreferences("s60_ayarlar", Context.MODE_PRIVATE)

    /** "n95" = büyük saat + yatay kısayol şeridi, "n96" = dikey kısayol listesi */
    var homeStyle by stringPref("home_style", STYLE_N95)

    /** Boş = sistemden otomatik al */
    var operatorName by stringPref("operator_name", "")

    /** Kısayol listeleri (uygulama anahtarları). null = henüz düzenlenmedi, varsayılanlar kullanılır */
    var shortcutsN95 by listPref("shortcuts_n95")
    var shortcutsN96 by listPref("shortcuts_n96")

    /** Yazılım tuşları. null = varsayılan (sol: Kamera, sağ: Mesajlar), "" = boş */
    var leftSoftkey by nullableStringPref("left_softkey")
    var rightSoftkey by nullableStringPref("right_softkey")

    var menuColumns by intPref("menu_columns", 3)
    /** 0 = küçük, 1 = orta, 2 = büyük */
    var iconSize by intPref("icon_size", 1)
    var singleTapOpen by boolPref("single_tap_open", true)
    var autoFolders by boolPref("auto_folders", true)
    var showStatusBar by boolPref("show_status_bar", true)
    /** OLED siyah kenarlar (üst ve alt, simetrik) */
    var blackBars by boolPref("black_bars", true)
    /** Kenar yüksekliği, ekran yüksekliğinin yüzdesi */
    var blackBarSize by intPref("black_bar_size", 10)
    /** Sağ/sol kenar kalınlığı, ekran genişliğinin yüzdesi */
    var sideBarSize by intPref("side_bar_size", 6)
    /** Çerçeve modu: 1 = kenarlar (yüzde), 2 = N96 oranı 3:4 */
    var frameMode by intPref("frame_mode", 2)

    /** Ana ekrandaki kısayol simgelerinin arkasındaki bar */
    var shortcutBarVisible by boolPref("shortcut_bar_visible", true)
    /** Barın köşe yuvarlaklığı (dp) */
    var shortcutBarRadius by intPref("shortcut_bar_radius", 20)

    /** Duvar kağıdı: 1 = varsayılan resim, 2 = fırçalanmış metal, 3 = galeriden seçilen */
    var wallpaper by intPref("wallpaper", 1)
    /** Duvar kağıdı karartma yüzdesi (yazılar okunaklı kalsın) */
    var wallpaperDim by intPref("wallpaper_dim", 25)
    /** Bildirim çubuğu kapalıyken Menü/Multimedya/Ayarlar üstünde S60 durum şeridi */
    var showStrip by boolPref("show_strip", false)
    var swipeUpForMenu by boolPref("swipe_up_menu", true)

    /** uygulama anahtarı -> klasör adı ("@top" = ana menü) */
    var folderAssignments by mapPref("folder_assign")

    /** "grid" ızgara, "list" liste, "horseshoe" at nalı, "vshape" V şekli */
    var menuView by stringPref("menu_view", VIEW_GRID)
    /** Izgarada ekrana tam 4 satır (3 sütunda 12 simge) sığdır */
    var fitTwelve by boolPref("fit_twelve", true)
    /** Dar S60 tarzı yazı tipi (Fira Sans Condensed) */
    var s60Font by boolPref("s60_font", true)
    /** Yazı boyutu: 0 küçük, 1 normal, 2 büyük */
    var textSize by intPref("text_size", 1)
    /** Seçili simge hafifçe "nefes alır" */
    var iconAnimation by boolPref("icon_animation", true)
    /** Ekran döndürme: false = sadece dikey, true = otomatik */
    var autoRotate by boolPref("auto_rotate", false)

    /** Arka planda çalışan uygulamaların yanında mavi nokta (Kullanım erişimi izni gerekir) */
    var showRunningDots by boolPref("running_dots", true)

    /** Ana ekranda Arama ve WLAN satırları */
    var showSearchRow by boolPref("search_row", true)
    var showWlanRow by boolPref("wlan_row", true)

    /** Multimedya menüsü bölme sırası */
    var mediaPanes by listPref("media_panes")

    /** Menü öğe sırası: kapsayıcı ("@top" ya da klasör adı) -> öğe kimlikleri */
    var itemOrder by mapPref("item_order")

    fun orderFor(container: String): List<String> =
        itemOrder[container]?.split('|')?.filter { it.isNotEmpty() } ?: emptyList()

    fun setOrder(container: String, ids: List<String>) {
        itemOrder = itemOrder.toMutableMap().apply { put(container, ids.joinToString("|")) }
    }

    fun assignFolder(appKey: String, folder: String?) {
        val m = folderAssignments.toMutableMap()
        if (folder == null) m.remove(appKey) else m[appKey] = folder
        folderAssignments = m
    }

    // ---------------- yardımcılar ----------------

    private fun stringPref(key: String, def: String) = object : ReadWriteProperty<Any?, String> {
        val state = mutableStateOf(sp.getString(key, def) ?: def)
        override fun getValue(thisRef: Any?, property: KProperty<*>) = state.value
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: String) {
            state.value = value
            sp.edit().putString(key, value).apply()
        }
    }

    private fun nullableStringPref(key: String) = object : ReadWriteProperty<Any?, String?> {
        val state = mutableStateOf(if (sp.contains(key)) sp.getString(key, "") else null)
        override fun getValue(thisRef: Any?, property: KProperty<*>) = state.value
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: String?) {
            state.value = value
            if (value == null) sp.edit().remove(key).apply() else sp.edit().putString(key, value).apply()
        }
    }

    private fun intPref(key: String, def: Int) = object : ReadWriteProperty<Any?, Int> {
        val state = mutableStateOf(sp.getInt(key, def))
        override fun getValue(thisRef: Any?, property: KProperty<*>) = state.value
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: Int) {
            state.value = value
            sp.edit().putInt(key, value).apply()
        }
    }

    private fun boolPref(key: String, def: Boolean) = object : ReadWriteProperty<Any?, Boolean> {
        val state = mutableStateOf(sp.getBoolean(key, def))
        override fun getValue(thisRef: Any?, property: KProperty<*>) = state.value
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: Boolean) {
            state.value = value
            sp.edit().putBoolean(key, value).apply()
        }
    }

    private fun listPref(key: String) = object : ReadWriteProperty<Any?, List<String>?> {
        val state = mutableStateOf(
            if (sp.contains(key)) (sp.getString(key, "") ?: "").split('\n').filter { it.isNotBlank() } else null
        )
        override fun getValue(thisRef: Any?, property: KProperty<*>) = state.value
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: List<String>?) {
            state.value = value
            if (value == null) sp.edit().remove(key).apply()
            else sp.edit().putString(key, value.joinToString("\n")).apply()
        }
    }

    private fun mapPref(key: String) = object : ReadWriteProperty<Any?, Map<String, String>> {
        val state = mutableStateOf(
            (sp.getString(key, "") ?: "").split('\n').mapNotNull {
                val i = it.indexOf('\t')
                if (i > 0) it.substring(0, i) to it.substring(i + 1) else null
            }.toMap()
        )
        override fun getValue(thisRef: Any?, property: KProperty<*>) = state.value
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: Map<String, String>) {
            state.value = value
            sp.edit().putString(key, value.entries.joinToString("\n") { "${it.key}\t${it.value}" }).apply()
        }
    }

    companion object {
        const val STYLE_N95 = "n95"
        const val STYLE_N96 = "n96"
        const val TOP = "@top"
        const val VIEW_GRID = "grid"
        const val VIEW_LIST = "list"
        const val VIEW_HORSESHOE = "horseshoe"
        const val VIEW_VSHAPE = "vshape"
        /** Yazılım tuşuna atanabilen özel eylem: Multimedya menüsü */
        const val KEY_MEDIA = "@media"
    }
}
