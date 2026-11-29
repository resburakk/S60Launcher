package com.s60.launcher

import android.content.Intent
import android.content.pm.LauncherApps
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.s60.launcher.ui.HomeScreen
import com.s60.launcher.ui.MediaScreen
import com.s60.launcher.ui.StatusStrip
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Modifier
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.unit.dp
import com.s60.launcher.ui.MenuScreen
import com.s60.launcher.ui.SettingsScreen
import kotlinx.coroutines.launch

enum class Screen { HOME, MENU, SETTINGS, MEDIA }

class MainActivity : ComponentActivity() {

    private lateinit var prefs: Prefs
    private lateinit var repo: AppRepository
    private val screen = mutableStateOf(Screen.HOME)
    private val operator = mutableStateOf("")
    private var settingsFrom = Screen.HOME
    private var mediaFrom = Screen.HOME
    private var menuSearch = false

    private val callback = object : LauncherApps.Callback() {
        override fun onPackageRemoved(packageName: String?, user: UserHandle?) = reload()
        override fun onPackageAdded(packageName: String?, user: UserHandle?) = reload()
        override fun onPackageChanged(packageName: String?, user: UserHandle?) = reload()
        override fun onPackagesAvailable(packageNames: Array<out String>?, user: UserHandle?, replacing: Boolean) = reload()
        override fun onPackagesUnavailable(packageNames: Array<out String>?, user: UserHandle?, replacing: Boolean) = reload()
    }

    private fun reload() {
        IconCache.clear()
        lifecycleScope.launch { repo.reload() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        repo = AppRepository(this)
        lifecycleScope.launch { repo.reload() }
        getSystemService(LauncherApps::class.java)?.registerCallback(callback, Handler(Looper.getMainLooper()))

        setContent {
            val showBar = prefs.showStatusBar
            LaunchedEffect(prefs.wallpaper, prefs.wallpaperDim) { WallpaperStore.load(this@MainActivity, prefs) }
            // arayüz ayarlarını tüm ekranlara yay
            androidx.compose.runtime.SideEffect {
                com.s60.launcher.ui.UiState.s60Font.value = prefs.s60Font
                com.s60.launcher.ui.UiState.textScale.floatValue = listOf(0.9f, 1f, 1.12f)[prefs.textSize.coerceIn(0, 2)]
                com.s60.launcher.ui.UiState.animateIcons.value = prefs.iconAnimation
            }
            LaunchedEffect(prefs.autoRotate) {
                requestedOrientation = if (prefs.autoRotate) android.content.pm.ActivityInfo.SCREEN_ORIENTATION_FULL_USER
                else android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            }
            LaunchedEffect(showBar) {
                val c = WindowCompat.getInsetsController(window, window.decorView)
                c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                if (showBar) c.show(WindowInsetsCompat.Type.statusBars()) else c.hide(WindowInsetsCompat.Type.statusBars())
            }

            // OLED ekran çerçevesi: dört kenar keskin siyah — ekran o kısımlarda yokmuş gibi
            androidx.compose.foundation.layout.BoxWithConstraints(
                Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black)
            ) {
            val frame = screenFrame(maxWidth, maxHeight, prefs)
            Column(
                Modifier
                    .align(androidx.compose.ui.Alignment.Center)
                    .size(frame.width, frame.height)
                    .clipToBounds()
                    // çerçeve sistem çubuklarının yerini kapladığı için içerik ayrıca boşluk bırakmasın
                    .consumeWindowInsets(
                        PaddingValues(top = frame.top, bottom = frame.top, start = frame.side, end = frame.side)
                    )
            ) {
            // Bildirim çubuğu gizliyse, bilgileri S60 tarzı kendi şeridimizde göster
            // Ana ekranda büyük N95/N96 başlığı zaten saat, sinyal ve pili gösteriyor: şerit sadece diğer ekranlarda
            if (!showBar && prefs.showStrip && screen.value != Screen.HOME) StatusStrip(repo)
            Box(Modifier.weight(1f).fillMaxWidth()) {
            AnimatedContent(
                targetState = screen.value,
                transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(120)) },
                label = "ekran"
            ) { s ->
                when (s) {
                    Screen.HOME -> {
                        BackHandler { /* ana ekranda geri tuşu bir şey yapmaz */ }
                        HomeScreen(
                            repo = repo,
                            prefs = prefs,
                            operator = operator.value,
                            onOpenMenu = { menuSearch = false; screen.value = Screen.MENU },
                            onOpenSettings = { settingsFrom = Screen.HOME; screen.value = Screen.SETTINGS },
                            onOpenSearch = { menuSearch = true; screen.value = Screen.MENU },
                            onOpenMedia = { mediaFrom = Screen.HOME; screen.value = Screen.MEDIA },
                        )
                    }
                    Screen.MENU -> MenuScreen(
                        repo = repo,
                        prefs = prefs,
                        onExit = { screen.value = Screen.HOME },
                        onOpenSettings = { settingsFrom = Screen.MENU; screen.value = Screen.SETTINGS },
                        onOpenMedia = { mediaFrom = Screen.MENU; menuSearch = false; screen.value = Screen.MEDIA },
                        startSearch = menuSearch,
                    )
                    Screen.MEDIA -> MediaScreen(
                        repo = repo,
                        prefs = prefs,
                        onExit = { screen.value = mediaFrom },
                    )
                    Screen.SETTINGS -> SettingsScreen(
                        repo = repo,
                        prefs = prefs,
                        onExit = {
                            operator.value = Actions.operatorName(this@MainActivity, prefs)
                            screen.value = settingsFrom
                        },
                    )
                }
            }
            }
            }
            }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        operator.value = Actions.operatorName(this, prefs)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // Başka uygulamadan dönünce bildirim çubuğu tekrar görünmesin
        if (hasFocus && !prefs.showStatusBar) {
            WindowCompat.getInsetsController(window, window.decorView).hide(WindowInsetsCompat.Type.statusBars())
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Ana ekran tuşuna basılınca her zaman ana ekrana dön
        if (intent.action == Intent.ACTION_MAIN) screen.value = Screen.HOME
    }

    override fun onDestroy() {
        getSystemService(LauncherApps::class.java)?.unregisterCallback(callback)
        super.onDestroy()
    }
}

/** Çerçeve içindeki görünür ekran: genişlik, yükseklik ve kenar kalınlıkları */
data class ScreenFrame(
    val width: androidx.compose.ui.unit.Dp,
    val height: androidx.compose.ui.unit.Dp,
    val top: androidx.compose.ui.unit.Dp,
    val side: androidx.compose.ui.unit.Dp,
)

/**
 * 0: çerçeve yok (tam ekran)
 * 1: kenarlar — üst/alt ve sağ/sol ayrı ayrı yüzde olarak, her iki tarafta eşit
 * 2: N96 oranı — 240 x 320 (3:4) ekran, yanlarda eşit kenar, üst/alt eşit
 */
fun screenFrame(w: androidx.compose.ui.unit.Dp, h: androidx.compose.ui.unit.Dp, prefs: Prefs): ScreenFrame {
    if (!prefs.blackBars) return ScreenFrame(w, h, 0.dp, 0.dp)
    val side = w * (prefs.sideBarSize / 100f)
    val cw = w - side * 2
    return if (prefs.frameMode == 2) {
        val ch = minOf(cw * (4f / 3f), h)
        ScreenFrame(cw, ch, (h - ch) / 2, side)
    } else {
        val top = h * (prefs.blackBarSize / 100f)
        ScreenFrame(cw, h - top * 2, top, side)
    }
}
