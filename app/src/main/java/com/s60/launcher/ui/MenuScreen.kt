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
import androidx.compose.foundation.layout.displayCutoutPadding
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
import com.s60.launcher.RunningApps
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed as listItemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.text.font.FontWeight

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
    data class FolderMenu(val folder: MenuItem.Folder) : Overlay()
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MenuScreen(
    repo: AppRepository,
    prefs: Prefs,
    onExit: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenMedia: () -> Unit,
    startSearch: Boolean = false,
) {
    val ctx = LocalContext.current
    val now by rememberNow()
    val is24 = android.text.format.DateFormat.is24HourFormat(ctx)

    var folder by remember { mutableStateOf<String?>(null) }
    var searching by remember { mutableStateOf(startSearch) }
    /** S60 "Taşı": taşınan öğe seçilir, sonra hedef konuma dokunulur */
    var moving by remember { mutableStateOf<MenuItem?>(null) }
    val running by rememberPolled(10_000) {
        if (prefs.showRunningDots) RunningApps.recentPackages(ctx) else emptySet()
    }
    var query by remember { mutableStateOf("") }
    var selectedId by remember { mutableStateOf<String?>(null) }
    var overlay by remember { mutableStateOf<Overlay?>(null) }

    val allApps = repo.apps.value
    val menu = remember(allApps, repo.roles.value, prefs.folderAssignments, prefs.autoFolders, prefs.itemOrder) {
        repo.buildMenu(prefs)
    }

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
            moving != null -> moving = null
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

    fun dropAt(target: MenuItem) {
        val m = moving ?: return
        moving = null
        if (m.id == target.id) return
        val ids = items.map { it.id }.toMutableList()
        val from = ids.indexOf(m.id)
        val to = ids.indexOf(target.id)
        if (from < 0 || to < 0) return
        ids.removeAt(from)
        ids.add(to, m.id)
        prefs.setOrder(folder ?: Prefs.TOP, ids)
        selectedId = m.id
    }

    fun tap(item: MenuItem) {
        if (moving != null) { dropAt(item); return }
        if (prefs.singleTapOpen || selectedId == item.id) {
            selectedId = item.id
            open(item)
        } else selectedId = item.id
    }

    val gridState = rememberLazyGridState()
    LaunchedEffect(folder, searching) { gridState.scrollToItem(0) }

    Box(Modifier.fillMaxSize().metalBackground()) {
        Column(Modifier.fillMaxSize()) {
            Column(Modifier.statusBarsPadding().displayCutoutPadding()) {
                if (searching) {
                    SearchField(query) { query = it }
                } else {
                    S60Header(folder ?: "Menü", now, is24)
                }
            }
            val icon = iconDp(prefs)
            val m = moving
            if (m != null) {
                S60Text(
                    "Taşı: ${m.label} — yeni yerine dokun",
                    size = 14.sp, color = Color(0xFF9AD0FF),
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                )
            }
            val onLong: (MenuItem) -> Unit = { item ->
                selectedId = item.id
                when (item) {
                    is MenuItem.App -> overlay = Overlay.AppMenu(item.app)
                    is MenuItem.Folder -> overlay = Overlay.FolderMenu(item)
                }
                Unit
            }
            if (prefs.menuView == Prefs.VIEW_LIST && !searching) {
                val listState = rememberLazyListState()
                LaunchedEffect(folder) { listState.scrollToItem(0) }
                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                ) {
                    listItemsIndexed(items, key = { _, it2 -> it2.id }) { _, item ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .s60Highlight(item.id == selectedId || item.id == m?.id)
                                .combinedClickable(onClick = { tap(item) }, onLongClick = { onLong(item) })
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            MenuItemIcon(item, 36.dp, running)
                            Spacer(Modifier.width(14.dp))
                            S60Text(item.label, size = 17.sp, modifier = Modifier.weight(1f))
                        }
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(prefs.menuColumns),
                    state = gridState,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                ) {
                    itemsIndexed(items, key = { _, it2 -> it2.id }) { _, item ->
                        Column(
                            Modifier
                                .padding(4.dp)
                                .s60Highlight(item.id == selectedId || item.id == m?.id)
                                .combinedClickable(onClick = { tap(item) }, onLongClick = { onLong(item) })
                                .padding(vertical = 10.dp, horizontal = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            MenuItemIcon(item, icon, running)
                            Spacer(Modifier.height(6.dp))
                            S60Text(item.label, size = 13.sp, align = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
            }
            Box(Modifier.imePadding()) {
                val selectedItem = items.firstOrNull { it.id == selectedId }
                if (moving != null) {
                    SoftkeyBar(
                        left = "", center = "", right = "İptal",
                        onLeft = {}, onCenter = {}, onRight = { moving = null },
                    )
                } else {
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
        }

        when (val o = overlay) {
            null -> Unit
            Overlay.Options -> S60ListPopup(
                title = "Seçenekler",
                options = listOfNotNull(
                    S60Option("Ara") { searching = true; query = ""; selectedId = null },
                    S60Option("Multimedya menüsü") { onOpenMedia() },
                    S60Option(if (prefs.showStatusBar) "Bildirim çubuğunu kapat" else "Bildirim çubuğunu aç") {
                        prefs.showStatusBar = !prefs.showStatusBar
                    },
                    items.firstOrNull { it.id == selectedId }?.takeIf { !searching }?.let { sel ->
                        S60Option("Taşı: ${sel.label}") { moving = sel }
                    },
                    S60Option(if (prefs.menuView == Prefs.VIEW_LIST) "Izgara görünümü" else "Liste görünümü") {
                        prefs.menuView = if (prefs.menuView == Prefs.VIEW_LIST) Prefs.VIEW_GRID else Prefs.VIEW_LIST
                    },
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
                        if (!searching) add(S60Option("Taşı") {
                            moving = items.firstOrNull { it.id == app.key }
                        })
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
            is Overlay.FolderMenu -> S60ListPopup(
                title = o.folder.name,
                options = listOf(
                    S60Option("Aç") { folder = o.folder.name; selectedId = null },
                    S60Option("Taşı") { moving = o.folder },
                ),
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

/** Menü simgesi: uygulama ya da klasör; son kullanılan uygulamalarda mavi nokta (S60'daki gibi) */
@Composable
private fun MenuItemIcon(item: MenuItem, size: androidx.compose.ui.unit.Dp, running: Set<String>) {
    Box {
        when (item) {
            is MenuItem.App -> AppIcon(item.app, size)
            is MenuItem.Folder -> FolderIcon(size)
        }
        val isRunning = when (item) {
            is MenuItem.App -> item.app.pkg in running
            is MenuItem.Folder -> false
        }
        if (isRunning) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .size(11.dp)
                    .background(Color(0xFF2E86FF), CircleShape)
                    .border(1.5.dp, Color.White, CircleShape)
            )
        }
    }
}
