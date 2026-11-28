package com.s60.launcher.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.s60.launcher.Actions
import com.s60.launcher.AppEntry
import com.s60.launcher.AppRepository
import com.s60.launcher.MenuItem
import com.s60.launcher.Prefs
import kotlinx.coroutines.delay

fun iconDp(prefs: Prefs) = when (prefs.iconSize) {
    0 -> 44.dp
    2 -> 64.dp
    else -> 54.dp
}

private sealed class Overlay {
    data object Options : Overlay()
    data class AppMenu(val app: AppEntry) : Overlay()
    data class MoveTo(val app: AppEntry) : Overlay()
    data class NewFolder(val app: AppEntry) : Overlay()
    data class AddShortcut(val app: AppEntry) : Overlay()
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MenuScreen(
    repo: AppRepository,
    prefs: Prefs,
    onExit: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val ctx = LocalContext.current
    val now by rememberNow()
    val is24 = android.text.format.DateFormat.is24HourFormat(ctx)

    var folder by remember { mutableStateOf<String?>(null) }
    var searching by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var selectedId by remember { mutableStateOf<String?>(null) }
    var overlay by remember { mutableStateOf<Overlay?>(null) }

    val allApps = repo.apps.value
    val menu = remember(allApps, repo.roles.value, prefs.folderAssignments, prefs.autoFolders) { repo.buildMenu(prefs) }

    val items: List<MenuItem> = when {
        searching -> {
            val q = query.trim().lowercase()
            if (q.isEmpty()) allApps.map { MenuItem.App(it) }
            else allApps.filter { it.label.lowercase().contains(q) }.map { MenuItem.App(it) }
        }
        folder != null -> (menu.firstOrNull { it is MenuItem.Folder && it.name == folder } as? MenuItem.Folder)
            ?.apps?.map { MenuItem.App(it) } ?: emptyList()
        else -> menu
    }

    fun goBack() {
        when {
            overlay != null -> overlay = null
            searching -> { searching = false; query = "" }
            folder != null -> { selectedId = "folder:$folder"; folder = null }
            else -> onExit()
        }
    }
    BackHandler { goBack() }

    fun open(item: MenuItem) {
        when (item) {
            is MenuItem.App -> Actions.launch(ctx, item.app)
            is MenuItem.Folder -> { folder = item.name; selectedId = null }
        }
    }

    fun tap(item: MenuItem) {
        if (prefs.singleTapOpen || selectedId == item.id) {
            selectedId = item.id
            open(item)
        } else selectedId = item.id
    }

    val gridState = rememberLazyGridState()
    LaunchedEffect(folder, searching) { gridState.scrollToItem(0) }

    Box(Modifier.fillMaxSize().metalBackground()) {
        Column(Modifier.fillMaxSize()) {
            Column(Modifier.statusBarsPadding()) {
                if (searching) {
                    SearchField(query) { query = it }
                } else {
                    S60Header(folder ?: "Menü", now, is24)
                }
            }
            val icon = iconDp(prefs)
            LazyVerticalGrid(
                columns = GridCells.Fixed(prefs.menuColumns),
                state = gridState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
            ) {
                itemsIndexed(items, key = { _, m -> m.id }) { _, item ->
                    Column(
                        Modifier
                            .padding(4.dp)
                            .s60Highlight(item.id == selectedId)
                            .combinedClickable(
                                onClick = { tap(item) },
                                onLongClick = {
                                    selectedId = item.id
                                    if (item is MenuItem.App) overlay = Overlay.AppMenu(item.app)
                                }
                            )
                            .padding(vertical = 10.dp, horizontal = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        when (item) {
                            is MenuItem.App -> AppIcon(item.app, icon)
                            is MenuItem.Folder -> FolderIcon(icon)
                        }
                        Spacer(Modifier.height(6.dp))
                        S60Text(item.label, size = 13.sp, align = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                    }
                }
            }
            Box(Modifier.imePadding()) {
                val selectedItem = items.firstOrNull { it.id == selectedId }
                SoftkeyBar(
                    left = "Seçenekler",
                    center = if (selectedItem != null) "Aç" else "",
                    right = if (folder != null || searching) "Geri" else "Çık",
                    onLeft = { overlay = Overlay.Options },
                    onCenter = { selectedItem?.let { open(it) } },
                    onRight = { goBack() },
                )
            }
        }

        when (val o = overlay) {
            null -> Unit
            Overlay.Options -> S60ListPopup(
                title = "Seçenekler",
                options = listOf(
                    S60Option("Ara") { searching = true; query = ""; selectedId = null },
                    S60Option(
                        if (prefs.homeStyle == Prefs.STYLE_N95) "Ana ekran: N96 düzenine geç" else "Ana ekran: N95 düzenine geç"
                    ) {
                        prefs.homeStyle = if (prefs.homeStyle == Prefs.STYLE_N95) Prefs.STYLE_N96 else Prefs.STYLE_N95
                    },
                    S60Option(if (prefs.autoFolders) "Otomatik klasörleri kapat" else "Otomatik klasörleri aç") {
                        prefs.autoFolders = !prefs.autoFolders
                    },
                    S60Option("Ayarlar") { onOpenSettings() },
                ),
                onDismiss = { overlay = null }
            )
            is Overlay.AppMenu -> {
                val app = o.app
                val inFolder = prefs.folderAssignments[app.key]
                S60ListPopup(
                    title = app.label,
                    options = buildList {
                        add(S60Option("Aç") { Actions.launch(ctx, app) })
                        add(S60Option("Kısayollara ekle") { overlay = Overlay.AddShortcut(app) })
                        add(S60Option("Klasöre taşı") { overlay = Overlay.MoveTo(app) })
                        if (inFolder != Prefs.TOP) add(S60Option("Ana menüye taşı") { prefs.assignFolder(app.key, Prefs.TOP) })
                        if (inFolder != null) add(S60Option("Otomatik yerine döndür") { prefs.assignFolder(app.key, null) })
                        add(S60Option("Uygulama bilgisi") { Actions.appInfo(ctx, app.pkg) })
                        add(S60Option("Kaldır") { Actions.uninstall(ctx, app.pkg) })
                    },
                    onDismiss = { if (overlay == o) overlay = null }
                )
            }
            is Overlay.MoveTo -> {
                val app = o.app
                S60ListPopup(
                    title = "Klasöre taşı",
                    options = repo.folderNames(prefs).map { name ->
                        S60Option(name) { prefs.assignFolder(app.key, name) }
                    } + S60Option("Yeni klasör…") { overlay = Overlay.NewFolder(app) },
                    onDismiss = { if (overlay == o) overlay = null }
                )
            }
            is Overlay.NewFolder -> S60TextDialog(
                title = "Klasör adı",
                initial = "",
                onOk = { name -> if (name.isNotEmpty() && name != Prefs.TOP) prefs.assignFolder(o.app.key, name) },
                onDismiss = { if (overlay == o) overlay = null }
            )
            is Overlay.AddShortcut -> {
                val app = o.app
                S60ListPopup(
                    title = "Hangi ana ekrana?",
                    options = listOf(
                        S60Option("N95 kısayol şeridi") {
                            val cur = prefs.shortcutsN95 ?: repo.defaultN95Shortcuts()
                            if (app.key !in cur) prefs.shortcutsN95 = (cur + app.key).takeLast(8)
                        },
                        S60Option("N96 kısayol listesi") {
                            val cur = prefs.shortcutsN96 ?: repo.defaultN96Shortcuts()
                            if (app.key !in cur) prefs.shortcutsN96 = (cur + app.key).takeLast(12)
                        },
                    ),
                    onDismiss = { if (overlay == o) overlay = null }
                )
            }
        }
    }
}

@Composable
private fun SearchField(query: String, onChange: (String) -> Unit) {
    val focus = remember { FocusRequester() }
    BasicTextField(
        value = query,
        onValueChange = onChange,
        singleLine = true,
        textStyle = TextStyle(color = Color.Black, fontSize = 17.sp),
        cursorBrush = SolidColor(Color.Black),
        decorationBox = { inner ->
            Box {
                if (query.isEmpty()) S60Text("Ara…", size = 17.sp, color = Color(0xFF777777))
                inner()
            }
        },
        modifier = Modifier
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .fillMaxWidth()
            .background(Color(0xFFF2F2F2), RoundedCornerShape(4.dp))
            .border(1.dp, Color(0xFF9A9A9A), RoundedCornerShape(4.dp))
            .padding(10.dp)
            .focusRequester(focus)
    )
    LaunchedEffect(Unit) {
        delay(100)
        try { focus.requestFocus() } catch (_: Exception) {}
    }
}
