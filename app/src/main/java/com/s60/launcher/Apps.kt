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

object Folders {
    const val TOOLS = "Araçlar"
    const val MEDIA = "Multimedya"
    const val APPS = "Uygulamalar"
    const val NAVI = "Navigasyon"
    const val GAMES = "Oyunlar"
    const val SOCIAL = "İletişim"
    const val OFFICE = "Ofis"
    const val NEWS = "Haberler"

    val ORDER = listOf(TOOLS, MEDIA, APPS, NAVI, GAMES, SOCIAL, OFFICE, NEWS)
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
            byPkg[p]?.firstOrNull()?.let { result[role] = it }
        }
        // Kişiler bazen telefon uygulamasının içindedir: telefonla aynıysa rehberi ayrıca gösterme
        if (result[Role.CONTACTS]?.key == result[Role.DIALER]?.key) result.remove(Role.CONTACTS)
        return result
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
                prefs.autoFolders -> folders.getOrPut(autoFolderFor(app)) { mutableListOf() } += app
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
            if (list.isNotEmpty()) result += MenuItem.Folder(name, list)
        }
        topApps.sortedWith { a, b -> collator.compare(a.label, b.label) }.forEach { result += MenuItem.App(it) }
        return result
    }

    fun folderNames(prefs: Prefs): List<String> {
        val custom = prefs.folderAssignments.values.filter { it != Prefs.TOP }
        return (Folders.ORDER + custom).distinct()
    }

    private fun autoFolderFor(app: AppEntry): String = when (app.category) {
        ApplicationInfo.CATEGORY_GAME -> Folders.GAMES
        ApplicationInfo.CATEGORY_AUDIO, ApplicationInfo.CATEGORY_VIDEO, ApplicationInfo.CATEGORY_IMAGE -> Folders.MEDIA
        ApplicationInfo.CATEGORY_SOCIAL -> Folders.SOCIAL
        ApplicationInfo.CATEGORY_NEWS -> Folders.NEWS
        ApplicationInfo.CATEGORY_MAPS -> Folders.NAVI
        ApplicationInfo.CATEGORY_PRODUCTIVITY -> Folders.OFFICE
        ApplicationInfo.CATEGORY_ACCESSIBILITY -> Folders.TOOLS
        else -> if (app.isSystem) Folders.TOOLS else Folders.APPS
    }

    // ---------------- Varsayılan kısayollar ----------------

    fun defaultN95Shortcuts(): List<String> =
        listOf(Role.SETTINGS, Role.MUSIC, Role.GALLERY, Role.SMS, Role.CLOCK, Role.BROWSER)
            .mapNotNull { roles.value[it]?.key }.distinct()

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
