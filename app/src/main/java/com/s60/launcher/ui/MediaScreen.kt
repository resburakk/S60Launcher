package com.s60.launcher.ui

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.ContactsContract
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.s60.launcher.Actions
import com.s60.launcher.AppEntry
import com.s60.launcher.AppRepository
import com.s60.launcher.Prefs
import com.s60.launcher.Role
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.absoluteValue

/** N95 8GB multimedya menüsünün 7 bölmesi */
enum class MediaPane(val title: String, val top: Color, val bottom: Color) {
    MUSIC("Müzik", Color(0xFFFF7FB0), Color(0xFFB0185A)),
    VIDEOS("Videolar", Color(0xFFFFA65C), Color(0xFFB0500E)),
    GALLERY("Galeri", Color(0xFF8FE07A), Color(0xFF2F8A1E)),
    GAMES("Oyunlar", Color(0xFFFF6B6B), Color(0xFF9E1616)),
    CONTACTS("Rehber", Color(0xFF7FC4FF), Color(0xFF1C5FA8)),
    INTERNET("İnternet", Color(0xFF9DE7FF), Color(0xFF1C7FA8)),
    MAPS("Haritalar", Color(0xFFC9F27A), Color(0xFF5E8A12)),
}

fun mediaOrder(prefs: Prefs): List<MediaPane> {
    val saved = prefs.mediaPanes?.mapNotNull { n -> MediaPane.entries.firstOrNull { it.name == n } } ?: emptyList()
    return (saved + MediaPane.entries).distinct()
}

/** Bir bölmedeki satır */
private class MediaEntry(
    val label: String,
    val sub: String? = null,
    val app: AppEntry? = null,
    val image: ImageBitmap? = null,
    val letter: String? = null,
    val action: () -> Unit,
)

private sealed class MediaOverlay {
    data object Options : MediaOverlay()
    data object PickPane : MediaOverlay()
    data class PickPosition(val pane: MediaPane) : MediaOverlay()
}

@Composable
fun MediaScreen(repo: AppRepository, prefs: Prefs, onExit: () -> Unit) {
    val ctx = LocalContext.current
    val now by rememberNow()
    val is24 = android.text.format.DateFormat.is24HourFormat(ctx)
    val panes = mediaOrder(prefs)
    val pager = rememberPagerState { panes.size }
    val scope = rememberCoroutineScope()
    var overlay by remember { mutableStateOf<MediaOverlay?>(null) }
    var selectedRow by remember { mutableIntStateOf(-1) }

    // izinler
    var permTick by remember { mutableIntStateOf(0) }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { permTick++ }
    fun has(p: String) = ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED

    val photos by produceState<List<Pair<Uri, ImageBitmap>>>(emptyList(), permTick) {
        value = if (has(Manifest.permission.READ_MEDIA_IMAGES)) withContext(Dispatchers.IO) { loadPhotos(ctx) } else emptyList()
    }
    val contacts by produceState<List<ContactItem>>(emptyList(), permTick) {
        value = if (has(Manifest.permission.READ_CONTACTS)) withContext(Dispatchers.IO) { loadStarred(ctx) } else emptyList()
    }

    BackHandler { if (overlay != null) overlay = null else onExit() }

    fun entriesFor(pane: MediaPane): List<MediaEntry> {
        val roles = repo.roles.value
        fun appRow(a: AppEntry, sub: String? = null) = MediaEntry(a.label, sub, app = a) { Actions.launch(ctx, a) }
        fun appsOf(vararg cats: Int, first: AppEntry? = null): List<MediaEntry> {
            val list = (listOfNotNull(first) + repo.appsInCategory(*cats)).distinctBy { it.key }
            return list.map { appRow(it) }
        }
        return when (pane) {
            MediaPane.MUSIC -> appsOf(ApplicationInfo.CATEGORY_AUDIO, first = roles[Role.MUSIC])
                .ifEmpty { listOf(MediaEntry("Müzik uygulaması bulunamadı") {}) }
            MediaPane.VIDEOS -> appsOf(ApplicationInfo.CATEGORY_VIDEO)
                .ifEmpty { listOf(MediaEntry("Video uygulaması bulunamadı") {}) }
            MediaPane.GALLERY -> buildList {
                roles[Role.GALLERY]?.let { add(appRow(it, "Tüm fotoğraf ve videolar")) }
                roles[Role.CAMERA]?.let { add(appRow(it, "Fotoğraf çek")) }
                if (!has(Manifest.permission.READ_MEDIA_IMAGES)) add(
                    MediaEntry("Son fotoğrafları göster", "İzin ver") {
                        permLauncher.launch(Manifest.permission.READ_MEDIA_IMAGES)
                    }
                )
            }
            MediaPane.GAMES -> appsOf(ApplicationInfo.CATEGORY_GAME)
                .ifEmpty { listOf(MediaEntry("Yüklü oyun yok") {}) }
            MediaPane.CONTACTS -> buildList {
                if (!has(Manifest.permission.READ_CONTACTS)) {
                    add(MediaEntry("Favori kişileri göster", "İzin ver") {
                        permLauncher.launch(Manifest.permission.READ_CONTACTS)
                    })
                } else if (contacts.isEmpty()) {
                    add(MediaEntry("Favori kişi yok", "Rehberde bir kişiyi yıldızla") {})
                }
                contacts.forEach { c ->
                    add(MediaEntry(c.name, null, image = c.photo, letter = c.name.take(1).uppercase()) { openUri(ctx, c.uri) })
                }
                roles[Role.CONTACTS]?.let { add(appRow(it, "Rehberi aç")) }
                    ?: roles[Role.DIALER]?.let { add(appRow(it, "Telefonu aç")) }
            }
            MediaPane.INTERNET -> buildList {
                roles[Role.BROWSER]?.let { add(appRow(it, "Tarayıcıyı aç")) }
                listOf(
                    "Google" to "https://www.google.com",
                    "YouTube" to "https://m.youtube.com",
                    "Vikipedi" to "https://tr.m.wikipedia.org",
                    "Hava durumu" to "https://www.google.com/search?q=hava+durumu",
                ).forEach { (n, u) -> add(MediaEntry(n, u.removePrefix("https://"), letter = n.take(1)) { openUri(ctx, Uri.parse(u)) }) }
            }
            MediaPane.MAPS -> buildList {
                addAll(appsOf(ApplicationInfo.CATEGORY_MAPS))
                add(MediaEntry("Konumumu göster", letter = "◎") { openUri(ctx, Uri.parse("geo:0,0?q=")) })
                add(MediaEntry("Yakındaki restoranlar", letter = "R") { openUri(ctx, Uri.parse("geo:0,0?q=restoran")) })
                add(MediaEntry("Yakındaki benzinlikler", letter = "B") { openUri(ctx, Uri.parse("geo:0,0?q=benzin+istasyonu")) })
            }
        }
    }

    val current = panes.getOrNull(pager.currentPage) ?: MediaPane.MUSIC
    val currentEntries = entriesFor(current)

    Box(Modifier.fillMaxSize().metalBackground()) {
        Column(Modifier.fillMaxSize()) {
            Column(Modifier.statusBarsPadding().displayCutoutPadding()) { S60Header("Multimedya", now, is24) }

            // carousel başlığı: önceki • ŞİMDİKİ • sonraki
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val prev = panes.getOrNull(pager.currentPage - 1)
                val next = panes.getOrNull(pager.currentPage + 1)
                S60Text(
                    if (prev != null) "‹ ${prev.title}" else "", size = 13.sp, color = S60.textDim,
                    modifier = Modifier.weight(1f).clickable(enabled = prev != null) {
                        scope.launch { pager.animateScrollToPage(pager.currentPage - 1) }
                    }
                )
                S60Text(current.title, size = 20.sp, weight = FontWeight.Bold, align = TextAlign.Center, modifier = Modifier.weight(1.3f))
                S60Text(
                    if (next != null) "${next.title} ›" else "", size = 13.sp, color = S60.textDim, align = TextAlign.End,
                    modifier = Modifier.weight(1f).clickable(enabled = next != null) {
                        scope.launch { pager.animateScrollToPage(pager.currentPage + 1) }
                    }
                )
            }
            // sayfa noktaları
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                panes.forEachIndexed { i, p ->
                    Box(
                        Modifier
                            .padding(horizontal = 3.dp)
                            .size(if (i == pager.currentPage) 9.dp else 6.dp)
                            .background(if (i == pager.currentPage) p.top else Color(0xFF5A5A5A), CircleShape)
                    )
                }
            }
            Spacer(Modifier.height(8.dp))

            HorizontalPager(
                state = pager,
                contentPadding = PaddingValues(horizontal = 26.dp),
                pageSpacing = 10.dp,
                modifier = Modifier.weight(1f).fillMaxWidth(),
            ) { page ->
                val pane = panes[page]
                val offset = ((pager.currentPage - page) + pager.currentPageOffsetFraction).absoluteValue.coerceIn(0f, 1f)
                Column(
                    Modifier
                        .fillMaxSize()
                        .padding(bottom = 10.dp)
                        .graphicsLayer {
                            val sc = 1f - 0.08f * offset
                            scaleX = sc; scaleY = sc
                            alpha = 1f - 0.45f * offset
                        }
                        .clip(RoundedCornerShape(12.dp))
                        .background(Brush.verticalGradient(listOf(Color(0xE0303030), Color(0xE0141414))))
                        .border(1.dp, Brush.verticalGradient(listOf(Color(0xFF9A9A9A), Color(0xFF3A3A3A))), RoundedCornerShape(12.dp))
                ) {
                    PaneBanner(pane)
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(8.dp)) {
                        if (pane == MediaPane.GALLERY && photos.isNotEmpty()) {
                            PhotoGrid(photos) { openUri(ctx, it) }
                            Spacer(Modifier.height(8.dp))
                        }
                        val entries = if (pane == current) currentEntries else entriesFor(pane)
                        entries.forEachIndexed { i, e ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .s60Highlight(pane == current && i == selectedRow)
                                    .clickable { selectedRow = i; e.action() }
                                    .padding(horizontal = 8.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                EntryIcon(e, pane, 34.dp)
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    S60Text(e.label, size = 16.sp)
                                    if (e.sub != null) S60Text(e.sub, size = 12.sp, color = S60.textDim)
                                }
                            }
                        }
                    }
                }
            }

            SoftkeyBar(
                left = "Seçenekler",
                center = if (selectedRow in currentEntries.indices) "Aç" else "",
                right = "Çık",
                onLeft = { overlay = MediaOverlay.Options },
                onCenter = { currentEntries.getOrNull(selectedRow)?.action?.invoke() },
                onRight = onExit,
            )
        }

        when (val o = overlay) {
            null -> Unit
            MediaOverlay.Options -> S60ListPopup(
                title = "Seçenekler",
                options = listOf(
                    S60Option("Bölmeleri düzenle") { overlay = MediaOverlay.PickPane },
                    S60Option("Varsayılan sıraya dön") { prefs.mediaPanes = null },
                ),
                onDismiss = { if (overlay == o) overlay = null }
            )
            MediaOverlay.PickPane -> S60ListPopup(
                title = "Hangi bölme taşınsın?",
                options = panes.map { p -> S60Option(p.title) { overlay = MediaOverlay.PickPosition(p) } },
                onDismiss = { if (overlay == o) overlay = null }
            )
            is MediaOverlay.PickPosition -> S60ListPopup(
                title = "${o.pane.title}: yeni sırası",
                options = panes.indices.map { i ->
                    S60Option("${i + 1}. sıra" + if (panes[i] == o.pane) " (şu an)" else "") {
                        val list = panes.toMutableList()
                        list.remove(o.pane)
                        list.add(i, o.pane)
                        prefs.mediaPanes = list.map { it.name }
                        scope.launch { pager.scrollToPage(i) }
                    }
                },
                onDismiss = { if (overlay == o) overlay = null }
            )
        }
    }
}

@Composable
private fun PaneBanner(pane: MediaPane) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(pane.top.copy(alpha = 0.55f), Color(0x00000000))))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PaneGlyph(pane, 40.dp)
        Spacer(Modifier.width(12.dp))
        S60Text(pane.title, size = 22.sp, weight = FontWeight.Bold)
    }
}

/** Her bölme için özgün, parlak S60 havasında simge */
@Composable
private fun PaneGlyph(pane: MediaPane, size: Dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        drawRoundRect(
            Brush.verticalGradient(listOf(pane.top, pane.bottom)),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(w * 0.22f)
        )
        drawRoundRect(
            Brush.verticalGradient(listOf(Color(0x88FFFFFF), Color(0x00FFFFFF)), endY = h * 0.5f),
            size = Size(w, h * 0.5f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(w * 0.22f)
        )
        val white = Color.White
        val sw = w * 0.07f
        when (pane) {
            MediaPane.MUSIC -> {
                drawCircle(white, w * 0.12f, Offset(w * 0.36f, h * 0.70f))
                drawLine(white, Offset(w * 0.47f, h * 0.70f), Offset(w * 0.47f, h * 0.25f), sw)
                drawLine(white, Offset(w * 0.47f, h * 0.25f), Offset(w * 0.70f, h * 0.33f), sw, StrokeCap.Round)
            }
            MediaPane.VIDEOS -> {
                drawRoundRect(white, Offset(w * 0.2f, h * 0.3f), Size(w * 0.42f, h * 0.4f), androidx.compose.ui.geometry.CornerRadius(w * 0.05f))
                val p = Path().apply { moveTo(w * 0.62f, h * 0.5f); lineTo(w * 0.82f, h * 0.32f); lineTo(w * 0.82f, h * 0.68f); close() }
                drawPath(p, white)
            }
            MediaPane.GALLERY -> {
                drawRoundRect(white, Offset(w * 0.2f, h * 0.25f), Size(w * 0.6f, h * 0.5f), style = Stroke(sw))
                val p = Path().apply { moveTo(w * 0.25f, h * 0.7f); lineTo(w * 0.45f, h * 0.45f); lineTo(w * 0.58f, h * 0.6f); lineTo(w * 0.66f, h * 0.5f); lineTo(w * 0.76f, h * 0.7f); close() }
                drawPath(p, white)
                drawCircle(white, w * 0.05f, Offset(w * 0.66f, h * 0.36f))
            }
            MediaPane.GAMES -> {
                drawRoundRect(white, Offset(w * 0.16f, h * 0.36f), Size(w * 0.68f, h * 0.32f), androidx.compose.ui.geometry.CornerRadius(h * 0.16f))
                drawLine(pane.bottom, Offset(w * 0.27f, h * 0.52f), Offset(w * 0.41f, h * 0.52f), sw)
                drawLine(pane.bottom, Offset(w * 0.34f, h * 0.45f), Offset(w * 0.34f, h * 0.59f), sw)
                drawCircle(pane.bottom, w * 0.04f, Offset(w * 0.62f, h * 0.48f))
                drawCircle(pane.bottom, w * 0.04f, Offset(w * 0.71f, h * 0.56f))
            }
            MediaPane.CONTACTS -> {
                drawCircle(white, w * 0.13f, Offset(w * 0.5f, h * 0.36f))
                drawArc(white, 180f, 180f, true, Offset(w * 0.25f, h * 0.52f), Size(w * 0.5f, h * 0.44f))
            }
            MediaPane.INTERNET -> {
                drawCircle(white, w * 0.28f, Offset(w * 0.5f, h * 0.5f), style = Stroke(sw))
                drawLine(white, Offset(w * 0.22f, h * 0.5f), Offset(w * 0.78f, h * 0.5f), sw * 0.7f)
                drawOval(white, Offset(w * 0.38f, h * 0.22f), Size(w * 0.24f, h * 0.56f), style = Stroke(sw * 0.7f))
            }
            MediaPane.MAPS -> {
                val p = Path().apply {
                    moveTo(w * 0.5f, h * 0.84f)
                    cubicTo(w * 0.2f, h * 0.5f, w * 0.28f, h * 0.16f, w * 0.5f, h * 0.16f)
                    cubicTo(w * 0.72f, h * 0.16f, w * 0.8f, h * 0.5f, w * 0.5f, h * 0.84f)
                    close()
                }
                drawPath(p, white)
                drawCircle(pane.bottom, w * 0.09f, Offset(w * 0.5f, h * 0.4f))
            }
        }
    }
}

@Composable
private fun EntryIcon(e: MediaEntry, pane: MediaPane, size: Dp) {
    when {
        e.app != null -> AppIcon(e.app, size)
        e.image != null -> Image(
            e.image, null, contentScale = ContentScale.Crop,
            modifier = Modifier.size(size).clip(CircleShape)
        )
        else -> Box(
            Modifier
                .size(size)
                .background(Brush.verticalGradient(listOf(pane.top, pane.bottom)), CircleShape)
                .border(1.dp, Color(0x88FFFFFF), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            S60Text(e.letter ?: "•", size = 15.sp, weight = FontWeight.Bold)
        }
    }
}

@Composable
private fun PhotoGrid(photos: List<Pair<Uri, ImageBitmap>>, onClick: (Uri) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        photos.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                row.forEach { (uri, bmp) ->
                    Image(
                        bmp, null, contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .weight(1f)
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(4.dp))
                            .border(1.dp, Color(0x55FFFFFF), RoundedCornerShape(4.dp))
                            .clickable { onClick(uri) }
                    )
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

// ---------------- veri ----------------

private class ContactItem(val name: String, val uri: Uri, val photo: ImageBitmap?)

private fun loadPhotos(ctx: Context): List<Pair<Uri, ImageBitmap>> {
    val result = mutableListOf<Pair<Uri, ImageBitmap>>()
    val args = Bundle().apply {
        putStringArray(android.content.ContentResolver.QUERY_ARG_SORT_COLUMNS, arrayOf(MediaStore.Images.Media.DATE_ADDED))
        putInt(android.content.ContentResolver.QUERY_ARG_SORT_DIRECTION, android.content.ContentResolver.QUERY_SORT_DIRECTION_DESCENDING)
        putInt(android.content.ContentResolver.QUERY_ARG_LIMIT, 9)
    }
    try {
        ctx.contentResolver.query(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI, arrayOf(MediaStore.Images.Media._ID), args, null
        )?.use { c ->
            val idCol = c.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
            while (c.moveToNext()) {
                val uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, c.getLong(idCol))
                try {
                    val bmp = ctx.contentResolver.loadThumbnail(uri, android.util.Size(256, 256), null)
                    result += uri to bmp.asImageBitmap()
                } catch (_: Exception) {}
            }
        }
    } catch (_: Exception) {}
    return result
}

private fun loadStarred(ctx: Context): List<ContactItem> {
    val result = mutableListOf<ContactItem>()
    try {
        ctx.contentResolver.query(
            ContactsContract.Contacts.CONTENT_URI,
            arrayOf(
                ContactsContract.Contacts._ID,
                ContactsContract.Contacts.LOOKUP_KEY,
                ContactsContract.Contacts.DISPLAY_NAME_PRIMARY,
                ContactsContract.Contacts.PHOTO_THUMBNAIL_URI,
            ),
            "${ContactsContract.Contacts.STARRED} = 1", null,
            "${ContactsContract.Contacts.DISPLAY_NAME_PRIMARY} ASC"
        )?.use { c ->
            while (c.moveToNext() && result.size < 12) {
                val id = c.getLong(0)
                val lookup = c.getString(1)
                val name = c.getString(2) ?: continue
                val photoUri = c.getString(3)
                val photo = photoUri?.let { pu ->
                    try {
                        ctx.contentResolver.openInputStream(Uri.parse(pu))?.use {
                            android.graphics.BitmapFactory.decodeStream(it)?.asImageBitmap()
                        }
                    } catch (_: Exception) { null }
                }
                result += ContactItem(name, ContactsContract.Contacts.getLookupUri(id, lookup), photo)
            }
        }
    } catch (_: Exception) {}
    return result
}

private fun openUri(ctx: Context, uri: Uri) {
    try {
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW, uri)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        )
    } catch (_: Exception) {
        Toast.makeText(ctx, "Açılamadı", Toast.LENGTH_SHORT).show()
    }
}
