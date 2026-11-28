package com.s60.launcher

import android.annotation.SuppressLint
import android.app.ActivityOptions
import android.app.NotificationManager
import android.app.PendingIntent
import android.bluetooth.BluetoothManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.widget.Toast
import androidx.compose.runtime.mutableStateOf
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat

/** Ana ekranda gösterilecek bildirim bilgisi */
data class NotifInfo(
    val key: String,
    val pkg: String,
    val appLabel: String,
    val title: String,
    val text: String,
    val time: Long,
    val ongoing: Boolean,
    val intent: PendingIntent?,
)

/** Bildirimlerin canlı listesi (en yeni başta) */
object NotifStore {
    val items = mutableStateOf<List<NotifInfo>>(emptyList())
    val connected = mutableStateOf(false)

    fun hasPermission(context: Context): Boolean =
        NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

    fun openPermissionSettings(context: Context) {
        try {
            context.startActivity(
                Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (_: Exception) {
            Toast.makeText(context, "Ayar açılamadı", Toast.LENGTH_SHORT).show()
        }
    }

    /** Bildirimin kendi eylemini aç (örn. mesaja git) */
    fun open(context: Context, n: NotifInfo) {
        val pi = n.intent
        if (pi != null) {
            try {
                val opts = ActivityOptions.makeBasic()
                    .setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
                pi.send(context, 0, null, null, null, null, opts.toBundle())
                return
            } catch (_: Exception) {
            }
        }
        context.packageManager.getLaunchIntentForPackage(n.pkg)?.let {
            try { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {}
        }
    }

    /** Sistem bildirim panelini aşağı indir */
    @SuppressLint("WrongConstant", "PrivateApi")
    fun expandPanel(context: Context) {
        try {
            val sb = context.getSystemService("statusbar")
            val cls = Class.forName("android.app.StatusBarManager")
            cls.getMethod("expandNotificationsPanel").invoke(sb)
        } catch (_: Exception) {
            Toast.makeText(context, "Panel açılamadı, ekranın üstünden aşağı kaydır", Toast.LENGTH_SHORT).show()
        }
    }
}

class NotifListener : NotificationListenerService() {

    private val main = Handler(Looper.getMainLooper())

    override fun onListenerConnected() {
        NotifStore.connected.value = true
        refresh()
    }

    override fun onListenerDisconnected() {
        main.post { NotifStore.connected.value = false }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) = refresh()
    override fun onNotificationRemoved(sbn: StatusBarNotification?) = refresh()

    private fun refresh() {
        val list = try {
            activeNotifications.orEmpty()
                .filter { sbn ->
                    val n = sbn.notification
                    sbn.packageName != packageName &&
                        (n.flags and android.app.Notification.FLAG_GROUP_SUMMARY) == 0 &&
                        n.extras != null
                }
                .map { sbn ->
                    val n = sbn.notification
                    val ex = n.extras
                    NotifInfo(
                        key = sbn.key,
                        pkg = sbn.packageName,
                        appLabel = appLabel(sbn.packageName),
                        title = ex.getCharSequence(NotificationCompat.EXTRA_TITLE)?.toString().orEmpty(),
                        text = (ex.getCharSequence(NotificationCompat.EXTRA_BIG_TEXT)
                            ?: ex.getCharSequence(NotificationCompat.EXTRA_TEXT))?.toString().orEmpty(),
                        time = sbn.postTime,
                        ongoing = sbn.isOngoing,
                        intent = n.contentIntent,
                    )
                }
                .filter { it.title.isNotBlank() || it.text.isNotBlank() }
                .sortedByDescending { it.time }
        } catch (_: Exception) {
            emptyList()
        }
        main.post { NotifStore.items.value = list }
    }

    private val labelCache = HashMap<String, String>()
    private fun appLabel(pkg: String): String = labelCache.getOrPut(pkg) {
        try {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
        } catch (_: Exception) { pkg }
    }

    companion object {
        fun component(context: Context) = ComponentName(context, NotifListener::class.java)
    }
}

/** Durum çubuğundaki diğer bilgiler */
object DeviceState {
    /** "Sessiz", "Titreşim" ya da null (normal) */
    fun ringer(context: Context): String? = try {
        val nm = context.getSystemService(NotificationManager::class.java)
        if (nm != null && nm.currentInterruptionFilter > NotificationManager.INTERRUPTION_FILTER_ALL) "Rahatsız etme"
        else when (context.getSystemService(AudioManager::class.java)?.ringerMode) {
            AudioManager.RINGER_MODE_SILENT -> "Sessiz"
            AudioManager.RINGER_MODE_VIBRATE -> "Titreşim"
            else -> null
        }
    } catch (_: Exception) { null }

    @SuppressLint("MissingPermission")
    fun bluetoothOn(context: Context): Boolean = try {
        context.getSystemService(BluetoothManager::class.java)?.adapter?.isEnabled == true
    } catch (_: Exception) { false }

    fun mobileData(context: Context): Boolean = try {
        val cm = context.getSystemService(android.net.ConnectivityManager::class.java)
        cm?.getNetworkCapabilities(cm.activeNetwork)
            ?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR) == true
    } catch (_: Exception) { false }

    fun airplane(context: Context): Boolean =
        Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) == 1
}
