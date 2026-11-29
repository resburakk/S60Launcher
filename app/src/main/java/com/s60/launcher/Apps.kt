package com.s60.launcher

import android.app.AlarmManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import android.telephony.TelephonyManager
import android.widget.Toast
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.Collator
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

data class AppEntry(
    val key: String,
    val label: String,
    val pkg: String,
    val cls: String,
    val category: Int,
    val isSystem: Boolean,
)

sealed class MenuItem {
    abstract val id: String
    abstract val label: String

    data class App(val app: AppEntry) : MenuItem() {
        override val id get() = app.key
        override val label get() = app.label
    }

    data class Folder(val name: String, val apps: List<AppEntry>) : MenuItem() {
        override val id get() = "folder:$name"
        override val label get() = name
    }
}

/** Rol: telefonun varsayılan uygulamaları (rehber, mesaj, kamera...) */
enum class Role { CONTACTS, SMS, DIALER, CAMERA, GALLERY, BROWSER, SETTINGS, CALENDAR, MUSIC, CLOCK }

/** N95 8GB kılavuzundaki klasörler: Müzik, Medya, Uygulamalar, Araçlar (+ N-Gage yerine Oyunlar) */
object Folders {
    const val MUSIC = "Müzik"
    const val MEDIA = "Medya"
    const val APPS = "Uygulamalar"
    const val TOOLS = "Araçlar"
    const val GAMES = "Oyunlar"

    val ORDER = listOf(MUSIC, MEDIA, APPS, TOOLS, GAMES)
}

/** Kayıtlı sıraya göre diz: kayıtlı olanlar önce (kayıt sırasıyla), yeniler sonda (varsayılan sırayla) */
fun <T> applyOrder(items: List<T>, order: List<String>, idOf: (T) -> String): List<T> {
    if (order.isEmpty()) return items
    val pos = order.withIndex().associate { it.value to it.index }
    val known = items.filter { idOf(it) in pos }.sortedBy { pos[idOf(it)] }
    val rest = items.filter { idOf(it) !in pos }
    return known + rest
}

class AppRepository(private val context: Context) {

    val apps = mutableStateOf<List<AppEntry>>(emptyList())
    val roles = mutableStateOf<Map<Role, AppEntry>>(emptyMap())

    private val collator = Collator.getInstance(Locale("tr", "TR"))

    suspend fun reload() {
        val (list, roleMap) = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val list = pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
                .filter { it.activityInfo.packageName != context.packageName }
                .map { ri ->
                    val ai = ri.activityInfo
                    AppEntry(
                        key = "${ai.packageName}/${ai.name}",
                        label = ri.loadLabel(pm).toString().trim(),
                        pkg = ai.packageName,
                        cls = ai.name,
                        category = ai.applicationInfo.category,
                        isSystem = (ai.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0,
                    )
                }
                .distinctBy { it.key }
                .sortedWith { a, b -> collator.compare(a.label, b.label) }
            list to resolveRoles(list)
        }
        apps.value = list
        roles.value = roleMap
        // simgeleri arka planda önceden yükle (kaydırma akıcı olsun)
        withContext(Dispatchers.IO) { list.forEach { IconCache.load(context, it) } }
    }

    private fun resolveRoles(list: List<AppEntry>): Map<Role, AppEntry> {
        val pm = context.packageManager
        val byPkg = list.groupBy { it.pkg }
        fun pkgFor(intent: Intent): String? {
            val def = pm.resolveActivity(intent, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()))
            val p = def?.activityInfo?.packageName
            if (p != null && p != "android" && byPkg.containsKey(p)) return p
            return pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
                .map { it.activityInfo.packageName }
                .firstOrNull { byPkg.containsKey(it) }
        }
        val intents = mapOf(
            Role.CONTACTS to Intent(Intent.ACTION_VIEW, ContactsContract.Contacts.CONTENT_URI),
            Role.SMS to Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")),
            Role.DIALER to Intent(Intent.ACTION_DIAL),
            Role.CAMERA to Intent(MediaStore.ACTION_IMAGE_CAPTURE),
            Role.GALLERY to Intent(Intent.ACTION_VIEW).setType("image/*"),
            Role.BROWSER to Intent(Intent.ACTION_VIEW, Uri.parse("https://www.example.com")),
            Role.SETTINGS to Intent(Settings.ACTION_SETTINGS),
            Role.CALENDAR to Intent(Intent.ACTION_VIEW, Uri.parse("content://com.android.calendar/time")),
            Role.MUSIC to Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse("file:///x.mp3"), "audio/*"),
            Role.CLOCK to Intent(AlarmClock.ACTION_SHOW_ALARMS),
        )
        val result = mutableMapOf<Role, AppEntry>()
        for ((role, intent) in intents) {
            val p = try { pkgFor(intent) } catch (_: Exception) { null } ?: continue
            val candidates = byPkg[p].orEmpty()
            pickEntry(role, candidates)?.let { result[role] = it }
        }
        // Kişiler bazen telefon uygulamasının içindedir: telefonla aynıysa rehberi ayrıca gösterme
        if (result[Role.CONTACTS]?.key == result[Role.DIALER]?.key) result.remove(Role.CONTACTS)
        return result
    }

    /**
     * Aynı pakette birden fazla simge olabilir (örn. Honor'da Telefon ve Kişiler tek pakette).
     * Rol için doğru simgeyi adına bakarak seç.
     */
    private fun pickEntry(role: Role, candidates: List<AppEntry>): AppEntry? {
        if (candidates.size <= 1) return candidates.firstOrNull()
        val words = when (role) {
            Role.DIALER -> listOf("telefon", "phone", "arama", "dialer", "çağrı")
            Role.CONTACTS -> listOf("kişi", "rehber", "contact")
            Role.SMS -> listOf("mesaj", "message", "sms")
            Role.CAMERA -> listOf("kamera", "camera")
            Role.GALLERY -> listOf("galeri", "gallery", "fotoğraf", "photo")
            Role.CALENDAR -> listOf("takvim", "calendar")
            Role.CLOCK -> listOf("saat", "clock", "alarm")
            Role.MUSIC -> listOf("müzik", "music")
            Role.SETTINGS -> listOf("ayar", "setting")
            Role.BROWSER -> listOf("tarayıcı", "browser", "chrome", "internet")
        }
        return candidates.firstOrNull { e -> words.any { e.label.lowercase().contains(it) } } ?: candidates.first()
    }

    fun find(key: String?): AppEntry? = if (key.isNullOrEmpty()) null else apps.value.firstOrNull { it.key == key }

    // ---------------- Menü yapısı ----------------

    fun buildMenu(prefs: Prefs): List<MenuItem> {
        val all = apps.value
        val assign = prefs.folderAssignments
        val roleOrder = listOf(Role.CONTACTS, Role.SMS, Role.DIALER, Role.CAMERA, Role.GALLERY, Role.BROWSER)
        val pinnedTop = roleOrder.mapNotNull { roles.value[it] }.distinctBy { it.key }
        val pinnedKeys = pinnedTop.map { it.key }.toSet()

        val folders = LinkedHashMap<String, MutableList<AppEntry>>()
        val topApps = mutableListOf<AppEntry>()

        for (app in all) {
            val custom = assign[app.key]
            when {
                custom == Prefs.TOP -> topApps += app
                custom != null -> folders.getOrPut(custom) { mutableListOf() } += app
                app.key in pinnedKeys -> Unit // aşağıda en başa eklenecek
                prefs.autoFolders -> {
                    val f = autoFolderFor(app)
                    if (f == null) topApps += app else folders.getOrPut(f) { mutableListOf() } += app
                }
                else -> topApps += app
            }
        }

        val result = mutableListOf<MenuItem>()
        pinnedTop.filter { assign[it.key] == null }.forEach { result += MenuItem.App(it) }

        val folderNames = folders.keys.sortedWith { a, b ->
            val ia = Folders.ORDER.indexOf(a).let { if (it < 0) 100 else it }
            val ib = Folders.ORDER.indexOf(b).let { if (it < 0) 100 else it }
            if (ia != ib) ia - ib else collator.compare(a, b)
        }
        folderNames.forEach { name ->
            val list = folders[name].orEmpty()
            if (list.isNotEmpty()) result += MenuItem.Folder(name, applyOrder(list, prefs.orderFor(name)) { it.key })
        }
        topApps.sortedWith { a, b -> collator.compare(a.label, b.label) }.forEach { result += MenuItem.App(it) }
        return applyOrder(result, prefs.orderFor(Prefs.TOP)) { it.id }
    }

    fun folderNames(prefs: Prefs): List<String> {
        val custom = prefs.folderAssignments.values.filter { it != Prefs.TOP }
        return (Folders.ORDER + custom).distinct()
    }

    /** null = ana menüde kalsın (N95'te Haritalar ana menüdeydi) */
    private fun autoFolderFor(app: AppEntry): String? = when (app.category) {
        ApplicationInfo.CATEGORY_AUDIO -> Folders.MUSIC
        ApplicationInfo.CATEGORY_VIDEO, ApplicationInfo.CATEGORY_IMAGE -> Folders.MEDIA
        ApplicationInfo.CATEGORY_GAME -> Folders.GAMES
        ApplicationInfo.CATEGORY_MAPS -> null
        ApplicationInfo.CATEGORY_ACCESSIBILITY -> Folders.TOOLS
        else -> if (app.isSystem) Folders.TOOLS else Folders.APPS
    }

    /** Multimedya bölmeleri için kategoriye göre uygulamalar */
    fun appsInCategory(vararg cats: Int): List<AppEntry> = apps.value.filter { it.category in cats }

    // ---------------- Varsayılan kısayollar ----------------

    fun defaultN95Shortcuts(): List<String> =
        listOf(Role.SETTINGS, Role.MUSIC, Role.GALLERY, Role.SMS, Role.CLOCK, Role.BROWSER, Role.CALENDAR, Role.CAMERA)
            .mapNotNull { roles.value[it]?.key }.distinct().take(7)

    fun defaultN96Shortcuts(): List<String> =
        listOf(Role.CONTACTS, Role.SMS, Role.CALENDAR, Role.BROWSER, Role.SETTINGS, Role.MUSIC, Role.GALLERY, Role.CAMERA)
            .mapNotNull { roles.value[it]?.key }.distinct()

    fun shortcuts(prefs: Prefs): List<AppEntry> {
        val keys = if (prefs.homeStyle == Prefs.STYLE_N96)
            prefs.shortcutsN96 ?: defaultN96Shortcuts()
        else prefs.shortcutsN95 ?: defaultN95Shortcuts()
        return keys.mapNotNull { find(it) }
    }

    fun defaultLeft(): AppEntry? = roles.value[Role.CAMERA]
    fun defaultRight(): AppEntry? = roles.value[Role.SMS]

    fun leftSoftkey(prefs: Prefs): AppEntry? =
        prefs.leftSoftkey.let { if (it == null) defaultLeft() else find(it) }

    fun rightSoftkey(prefs: Prefs): AppEntry? =
        prefs.rightSoftkey.let { if (it == null) defaultRight() else find(it) }
}

// ---------------- Simgeler ----------------

object IconCache {
    private const val SIZE = 192
    private val cache = ConcurrentHashMap<String, ImageBitmap>()

    fun peek(key: String): ImageBitmap? = cache[key]

    fun load(context: Context, app: AppEntry): ImageBitmap? {
        cache[app.key]?.let { return it }
        return try {
            val d = context.packageManager.getActivityIcon(ComponentName(app.pkg, app.cls))
            val bmp = d.toBitmap(SIZE, SIZE).asImageBitmap()
            bmp.prepareToDraw()
            cache[app.key] = bmp
            bmp
        } catch (_: Exception) {
            null
        }
    }

    fun clear() = cache.clear()
}

// ---------------- Eylemler ----------------

object Actions {
    fun launch(context: Context, app: AppEntry) {
        val intent = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setComponent(ComponentName(app.pkg, app.cls))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        try {
            context.startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(context, "Uygulama açılamadı", Toast.LENGTH_SHORT).show()
        }
    }

    fun appInfo(context: Context, pkg: String) = start(
        context,
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", pkg, null))
    )

    fun uninstall(context: Context, pkg: String) = start(
        context,
        Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg"))
    )

    /** Sağ yazılım tuşuna basılı tutunca: sesli asistan (S60'taki sesli arama gibi) */
    fun voiceAssistant(context: Context) {
        for (action in listOf(Intent.ACTION_VOICE_COMMAND, "android.intent.action.ASSIST")) {
            try {
                context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            } catch (_: Exception) {}
        }
        Toast.makeText(context, "Sesli asistan bulunamadı", Toast.LENGTH_SHORT).show()
    }

    fun homeSettings(context: Context) = start(context, Intent(Settings.ACTION_HOME_SETTINGS))

    private fun start(context: Context, intent: Intent) {
        try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, "Açılamadı", Toast.LENGTH_SHORT).show()
        }
    }

    fun operatorName(context: Context, prefs: Prefs): String =
        prefs.operatorName.ifBlank { systemOperator(context) }

    fun systemOperator(context: Context): String {
        val tm = context.getSystemService(TelephonyManager::class.java)
        val n = tm?.networkOperatorName?.takeIf { it.isNotBlank() }
            ?: tm?.simOperatorName?.takeIf { it.isNotBlank() }
        return n ?: "Android"
    }

    fun nextAlarm(context: Context): Long? =
        context.getSystemService(AlarmManager::class.java)?.nextAlarmClock?.triggerTime
}

// ---------------- Arka planda açık uygulamalar (mavi nokta) ----------------

object RunningApps {
    private const val WINDOW = 2 * 60 * 60 * 1000L // son 2 saat

    fun hasPermission(context: Context): Boolean {
        val ops = context.getSystemService(android.app.AppOpsManager::class.java) ?: return false
        val mode = ops.unsafeCheckOpNoThrow(
            android.app.AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(), context.packageName
        )
        return mode == android.app.AppOpsManager.MODE_ALLOWED
    }

    /** Son 2 saatte ön plana gelmiş paketler */
    fun recentPackages(context: Context): Set<String> {
        if (!hasPermission(context)) return emptySet()
        val usm = context.getSystemService(android.app.usage.UsageStatsManager::class.java) ?: return emptySet()
        val end = System.currentTimeMillis()
        val events = usm.queryEvents(end - WINDOW, end)
        val result = HashSet<String>()
        val e = android.app.usage.UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            if (e.eventType == android.app.usage.UsageEvents.Event.ACTIVITY_RESUMED) result += e.packageName
        }
        result.remove(context.packageName)
        return result
    }

    fun openPermissionSettings(context: Context) {
        try {
            context.startActivity(
                Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (_: Exception) {
            Toast.makeText(context, "Ayar açılamadı", Toast.LENGTH_SHORT).show()
        }
    }
}

// ---------------- Ağ durumu (sinyal, WLAN) ----------------

object NetState {
    /** 0..4 arası sinyal seviyesi, okunamazsa -1 */
    fun signalLevel(context: Context): Int = try {
        context.getSystemService(TelephonyManager::class.java)?.signalStrength?.level ?: -1
    } catch (_: Exception) { -1 }

    /** "Bağlı", "Açık" ya da "Kapalı" */
    fun wlanStatus(context: Context): String {
        return try {
            val cm = context.getSystemService(android.net.ConnectivityManager::class.java)
            val caps = cm?.getNetworkCapabilities(cm.activeNetwork)
            if (caps?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) == true) return "Bağlı"
            val wm = context.applicationContext.getSystemService(android.net.wifi.WifiManager::class.java)
            if (wm?.isWifiEnabled == true) "Açık, bağlı değil" else "Kapalı"
        } catch (_: Exception) { "Bilinmiyor" }
    }

    fun openWifiPanel(context: Context) {
        try {
            context.startActivity(Intent(Settings.Panel.ACTION_WIFI).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
            try {
                context.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: Exception) {}
        }
    }
}
