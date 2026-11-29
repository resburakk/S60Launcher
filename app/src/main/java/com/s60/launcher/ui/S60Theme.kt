package com.s60.launcher.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.s60.launcher.AppEntry
import com.s60.launcher.IconCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.random.Random

/** Arayüz genelindeki ayarlar (MainActivity ayarlardan eşitler) */
object UiState {
    val s60Font = mutableStateOf(true)
    val textScale = androidx.compose.runtime.mutableFloatStateOf(1f)
    val animateIcons = mutableStateOf(true)
}

/** Nokia Sans havasında, açık lisanslı (OFL) dar yazı tipi */
val S60FontFamily = androidx.compose.ui.text.font.FontFamily(
    androidx.compose.ui.text.font.Font(com.s60.launcher.R.font.s60_light, FontWeight.Light),
    androidx.compose.ui.text.font.Font(com.s60.launcher.R.font.s60_regular, FontWeight.Normal),
    androidx.compose.ui.text.font.Font(com.s60.launcher.R.font.s60_medium, FontWeight.Medium),
    androidx.compose.ui.text.font.Font(com.s60.launcher.R.font.s60_bold, FontWeight.Bold),
)

object S60 {
    val text = Color(0xFFEFEFEF)
    val textDim = Color(0xFFA8A8A8)
    val line = Color(0xFF4A4A4A)
    val panel = Color(0xCC161616)
    val folderLight = Color(0xFFFFE066)
    val folderDark = Color(0xFFE3A214)
}

// ---------------- Fırçalanmış metal arka plan ----------------

/** Ekran arka planı: seçilen duvar kağıdı (ortadan kırpılmış + karartma) ya da fırçalanmış metal */
fun Modifier.metalBackground(): Modifier = drawWithCache {
    val w = max(1, size.width.toInt())
    val h = max(1, size.height.toInt())
    val wall = com.s60.launcher.WallpaperStore.image.value
    val dim = com.s60.launcher.WallpaperStore.dim.floatValue
    if (wall == null) {
        val img = makeMetal(w, h)
        onDrawBehind { drawImage(img) }
    } else {
        val scale = max(w.toFloat() / wall.width, h.toFloat() / wall.height)
        val sw = (w / scale).toInt().coerceIn(1, wall.width)
        val sh = (h / scale).toInt().coerceIn(1, wall.height)
        val sx = (wall.width - sw) / 2
        val sy = (wall.height - sh) / 2
        onDrawBehind {
            drawImage(
                wall,
                srcOffset = androidx.compose.ui.unit.IntOffset(sx, sy),
                srcSize = androidx.compose.ui.unit.IntSize(sw, sh),
                dstSize = androidx.compose.ui.unit.IntSize(w, h),
                filterQuality = androidx.compose.ui.graphics.FilterQuality.High,
            )
            if (dim > 0f) drawRect(Color.Black.copy(alpha = dim))
        }
    }
}

private fun makeMetal(w: Int, h: Int): ImageBitmap {
    val bmp = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(bmp)
    val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    // temel degrade
    p.shader = android.graphics.LinearGradient(
        0f, 0f, 0f, h.toFloat(),
        intArrayOf(0xFF2E2E2E.toInt(), 0xFF242424.toInt(), 0xFF1A1A1A.toInt()),
        floatArrayOf(0f, 0.5f, 1f),
        android.graphics.Shader.TileMode.CLAMP
    )
    c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
    p.shader = null
    // fırça izleri
    val rnd = Random(60)
    p.strokeWidth = 1f
    repeat(h * 2) {
        val y = rnd.nextFloat() * h
        val x = rnd.nextFloat() * w
        val len = w * (0.15f + rnd.nextFloat() * 0.6f)
        val light = rnd.nextBoolean()
        val a = 6 + rnd.nextInt(14)
        p.color = if (light) android.graphics.Color.argb(a, 255, 255, 255) else android.graphics.Color.argb(a + 6, 0, 0, 0)
        c.drawLine(x - len / 2, y, x + len / 2, y, p)
    }
    // ince çizikler
    repeat(w / 6) {
        val x = rnd.nextFloat() * w
        val y = rnd.nextFloat() * h
        val l = 20f + rnd.nextFloat() * 120f
        val ang = (rnd.nextFloat() - 0.5f) * 1.2f
        p.color = android.graphics.Color.argb(10 + rnd.nextInt(10), 255, 255, 255)
        c.drawLine(x, y, x + l * kotlin.math.cos(ang), y + l * kotlin.math.sin(ang), p)
    }
    // kenar karartma
    p.shader = android.graphics.RadialGradient(
        w / 2f, h / 2.4f, max(w, h) * 0.75f,
        intArrayOf(0x00000000, 0x00000000, 0x99000000.toInt()),
        floatArrayOf(0f, 0.55f, 1f),
        android.graphics.Shader.TileMode.CLAMP
    )
    c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
    return bmp.asImageBitmap()
}

// ---------------- Seçim vurgusu (S60 parlak çerçeve) ----------------

private val HighlightShape = RoundedCornerShape(12.dp)

fun Modifier.s60Highlight(selected: Boolean): Modifier =
    if (!selected) this
    else this
        .clip(HighlightShape)
        .background(
            // yarı saydam cam: hem duvar kağıdında hem metalde uyumlu
            Brush.verticalGradient(
                listOf(Color(0x66FFFFFF), Color(0x33FFFFFF), Color(0x22FFFFFF), Color(0x2EFFFFFF))
            ),
            HighlightShape
        )
        .border(
            1.5.dp,
            Brush.verticalGradient(listOf(Color(0xE6FFFFFF), Color(0x66FFFFFF), Color(0x99FFFFFF))),
            HighlightShape
        )

fun Modifier.noRippleClick(onClick: () -> Unit): Modifier = this.clickable(
    interactionSource = MutableInteractionSource(), indication = null, onClick = onClick
)

// ---------------- Yazılar ----------------

@Composable
fun S60Text(
    text: String,
    size: TextUnit = 15.sp,
    color: Color = S60.text,
    weight: FontWeight = FontWeight.Normal,
    modifier: Modifier = Modifier,
    align: TextAlign = TextAlign.Start,
    maxLines: Int = 1,
) {
    Text(
        text = text,
        modifier = modifier,
        style = TextStyle(
            color = color,
            fontSize = size * UiState.textScale.floatValue,
            fontFamily = if (UiState.s60Font.value) S60FontFamily else null,
            fontWeight = weight,
            textAlign = align,
            shadow = androidx.compose.ui.graphics.Shadow(Color(0xAA000000), Offset(0f, 2f), 3f)
        ),
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}

// ---------------- Yazılım tuşu çubuğu ----------------

@Composable
fun SoftkeyBar(
    left: String,
    center: String,
    right: String,
    onLeft: () -> Unit,
    onCenter: () -> Unit,
    onRight: () -> Unit,
    onLeftLong: (() -> Unit)? = null,
    onRightLong: (() -> Unit)? = null,
) {
    // Şeffaf: duvar kağıdı görünür (metal temada eskisi gibi koyu)
    val metal = com.s60.launcher.WallpaperStore.image.value == null
    Column(
        Modifier
            .fillMaxWidth()
            .then(
                if (metal) Modifier.background(
                    Brush.verticalGradient(listOf(Color(0xFF3C3C3C), Color(0xFF1E1E1E), Color(0xFF0E0E0E)))
                ) else Modifier
            )
            .navigationBarsPadding()
    ) {
        if (metal) Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFF6A6A6A)))
        Row(Modifier.fillMaxWidth().height(52.dp), verticalAlignment = Alignment.CenterVertically) {
            SoftkeyCell(left, TextAlign.Start, Modifier.weight(1f), onLeft, onLeftLong)
            SoftkeyCell(center, TextAlign.Center, Modifier.weight(1f), onCenter)
            SoftkeyCell(right, TextAlign.End, Modifier.weight(1f), onRight, onRightLong)
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun SoftkeyCell(label: String, align: TextAlign, modifier: Modifier, onClick: () -> Unit, onLong: (() -> Unit)? = null) {
    Box(
        modifier
            .fillMaxHeight()
            .combinedClickable(enabled = label.isNotEmpty(), onClick = onClick, onLongClick = onLong)
            .padding(horizontal = 14.dp),
        contentAlignment = when (align) {
            TextAlign.Start -> Alignment.CenterStart
            TextAlign.End -> Alignment.CenterEnd
            else -> Alignment.Center
        }
    ) {
        S60Text(label, size = 16.sp, weight = FontWeight.Medium, align = align)
    }
}

// ---------------- Uygulama simgesi ----------------

@Composable
fun AppIcon(app: AppEntry, size: Dp, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val bmp by produceState(IconCache.peek(app.key), app.key) {
        if (value == null) value = withContext(Dispatchers.IO) { IconCache.load(ctx, app) }
    }
    val b = bmp
    if (b != null) Image(bitmap = b, contentDescription = app.label, modifier = modifier.size(size))
    else Spacer(modifier.size(size))
}

/** Symbian tarzı sarı klasör (özgün çizim) */
@Composable
fun FolderIcon(size: Dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val r = CornerRadius(w * 0.06f)
        // arka kapak + sekme
        val back = Path().apply {
            moveTo(w * 0.08f, h * 0.22f)
            lineTo(w * 0.40f, h * 0.22f)
            lineTo(w * 0.48f, h * 0.30f)
            lineTo(w * 0.92f, h * 0.30f)
            lineTo(w * 0.92f, h * 0.84f)
            lineTo(w * 0.08f, h * 0.84f)
            close()
        }
        drawPath(back, Brush.verticalGradient(listOf(Color(0xFFD99A10), Color(0xFFB07808))))
        // ön kapak
        drawRoundRect(
            brush = Brush.verticalGradient(
                listOf(S60.folderLight, Color(0xFFFFCC33), S60.folderDark),
                startY = h * 0.36f, endY = h * 0.86f
            ),
            topLeft = Offset(w * 0.06f, h * 0.36f),
            size = Size(w * 0.88f, h * 0.50f),
            cornerRadius = r
        )
        // parlama çizgisi
        drawLine(
            Color(0xCCFFFFFF), Offset(w * 0.10f, h * 0.395f), Offset(w * 0.90f, h * 0.395f),
            strokeWidth = w * 0.02f, cap = StrokeCap.Round
        )
        // gölge kenarı
        drawRoundRect(
            color = Color(0x55000000),
            topLeft = Offset(w * 0.06f, h * 0.36f),
            size = Size(w * 0.88f, h * 0.50f),
            cornerRadius = r,
            style = Stroke(w * 0.015f)
        )
    }
}

// ---------------- Saat / pil ----------------

@Composable
fun rememberNow(): State<Long> = produceState(System.currentTimeMillis()) {
    while (true) {
        value = System.currentTimeMillis()
        delay(1000 - value % 1000)
    }
}

@Composable
fun AnalogClock(now: Long, size: Dp) {
    val cal = remember { java.util.Calendar.getInstance() }
    cal.timeInMillis = now
    val hour = cal.get(java.util.Calendar.HOUR) + cal.get(java.util.Calendar.MINUTE) / 60f
    val minute = cal.get(java.util.Calendar.MINUTE) + cal.get(java.util.Calendar.SECOND) / 60f
    Canvas(Modifier.size(size)) {
        val r = this.size.minDimension / 2
        drawCircle(Brush.verticalGradient(listOf(Color(0xFFF0F0F0), Color(0xFF8A8A8A), Color(0xFFD8D8D8))), r)
        drawCircle(Brush.verticalGradient(listOf(Color(0xFF3A3A3A), Color(0xFF151515))), r * 0.84f)
        for (i in 0 until 12) {
            rotate(i * 30f) {
                drawLine(
                    Color(0xFFBDBDBD), Offset(center.x, center.y - r * 0.78f), Offset(center.x, center.y - r * 0.66f),
                    strokeWidth = r * 0.06f
                )
            }
        }
        rotate(hour * 30f) {
            drawLine(Color.White, center, Offset(center.x, center.y - r * 0.45f), strokeWidth = r * 0.11f, cap = StrokeCap.Round)
        }
        rotate(minute * 6f) {
            drawLine(Color.White, center, Offset(center.x, center.y - r * 0.68f), strokeWidth = r * 0.07f, cap = StrokeCap.Round)
        }
        drawCircle(Color(0xFFE0E0E0), r * 0.08f)
    }
}

data class BatteryInfo(val level: Int, val charging: Boolean)

@Composable
fun rememberBattery(): State<BatteryInfo> {
    val ctx = LocalContext.current
    val state = remember { mutableStateOf(BatteryInfo(100, false)) }
    DisposableEffect(Unit) {
        fun parse(i: Intent?) {
            if (i == null) return
            val lvl = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
            val status = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            if (lvl >= 0) state.value = BatteryInfo(
                lvl * 100 / max(1, scale),
                status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
            )
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, i: Intent?) = parse(i)
        }
        parse(ctx.registerReceiver(receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED), Context.RECEIVER_NOT_EXPORTED))
        onDispose { ctx.unregisterReceiver(receiver) }
    }
    return state
}

/** S60 tarzı dikey pil çubukları (aşağıdan yukarı genişleyen) */
@Composable
fun BatteryBars(info: BatteryInfo, modifier: Modifier = Modifier) {
    val bars = 7
    val filled = ((info.level + 6) * bars / 100).coerceIn(0, bars)
    Column(modifier.width(22.dp), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        for (i in bars - 1 downTo 0) {
            val on = i < filled
            Box(
                Modifier
                    .height(3.dp)
                    .width((8 + i * 2).dp)
                    .background(
                        if (on) (if (info.charging) Color(0xFF8BE36B) else Color(0xFFEDEDED)) else Color(0xFF4A4A4A),
                        RoundedCornerShape(1.dp)
                    )
            )
        }
        Spacer(Modifier.height(2.dp))
        Box(Modifier.size(10.dp, 6.dp).border(1.dp, Color(0xFFBDBDBD), RoundedCornerShape(1.dp)))
    }
}

// ---------------- Seçenekler menüsü / diyaloglar ----------------

data class S60Option(val label: String, val action: () -> Unit)

/** S60 tarzı açılan liste (Seçenekler menüsü, uzun basma menüsü, seçim listesi) */
@Composable
fun BoxScope.S60ListPopup(
    title: String?,
    options: List<S60Option>,
    onDismiss: () -> Unit,
    selectedIndex: Int = -1,
) {
    // S60'ta seçenekler penceresinde her zaman bir satır vurgulu olur
    var hi by remember { mutableIntStateOf(selectedIndex.coerceAtLeast(0)) }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState(
        initialFirstVisibleItemIndex = (selectedIndex - 2).coerceAtLeast(0)
    )
    Box(
        Modifier
            .matchParentSize()
            .background(Color(0x55000000))
            .noRippleClick(onDismiss)
    )
    Column(Modifier.align(Alignment.BottomStart).fillMaxWidth()) {
        // S60 tarzı küçük pencere: sol alttan, ekranın ~%80'i genişliğinde
        Column(
            Modifier
                .padding(start = 8.dp, end = 8.dp, bottom = 4.dp)
                .fillMaxWidth(if (title == null) 0.78f else 0.9f)
                .s60Window()
                .noRippleClick { }
        ) {
            if (title != null) {
                S60Text(title, size = 16.sp, weight = FontWeight.Bold, modifier = Modifier.padding(14.dp, 10.dp, 14.dp, 6.dp))
                Box(Modifier.fillMaxWidth().padding(horizontal = 10.dp).height(1.dp).background(Color(0x40FFFFFF)))
            }
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .heightIn(max = 380.dp)
                    .s60Scrollbar(listState)
                    .padding(start = 5.dp, end = 12.dp, top = 5.dp, bottom = 5.dp)
            ) {
                itemsIndexed(options) { i, opt ->
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .s60Highlight(i == hi)
                            .clickable {
                                hi = i
                                onDismiss()
                                opt.action()
                            }
                            .padding(horizontal = 11.dp, vertical = 10.dp)
                    ) {
                        S60Text(opt.label, size = 16.sp)
                    }
                }
            }
        }
        SoftkeyBar(
            "Seç", "", "İptal",
            onLeft = { options.getOrNull(hi)?.let { onDismiss(); it.action() } },
            onCenter = {},
            onRight = onDismiss,
        )
    }
}

@Composable
fun BoxScope.S60TextDialog(
    title: String,
    initial: String,
    onOk: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf(initial) }
    val focus = remember { FocusRequester() }
    Box(Modifier.matchParentSize().background(Color(0x66000000)).noRippleClick(onDismiss))
    Column(
        Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .s60Window()
            .noRippleClick { }
    ) {
        S60Text(title, size = 17.sp, weight = FontWeight.Bold, modifier = Modifier.padding(16.dp, 12.dp, 16.dp, 8.dp))
        BasicTextField(
            value = text,
            onValueChange = { text = it },
            singleLine = true,
            textStyle = TextStyle(color = Color.Black, fontSize = 17.sp),
            cursorBrush = SolidColor(Color.Black),
            modifier = Modifier
                .padding(horizontal = 16.dp, vertical = 6.dp)
                .fillMaxWidth()
                .background(Color(0xFFF2F2F2), RoundedCornerShape(4.dp))
                .border(1.dp, Color(0xFF9A9A9A), RoundedCornerShape(4.dp))
                .padding(10.dp)
                .focusRequester(focus)
        )
        Spacer(Modifier.height(8.dp))
        SoftkeyBar("Tamam", "", "İptal", { onDismiss(); onOk(text.trim()) }, {}, onDismiss)
    }
    LaunchedEffect(Unit) {
        delay(100)
        try { focus.requestFocus() } catch (_: Exception) {}
    }
}

/** Ekran başlığı: "Menü" + saat, altında ince çizgi */
@Composable
fun S60Header(title: String, now: Long, is24: Boolean, modifier: Modifier = Modifier, trailing: (@Composable () -> Unit)? = null) {
    val fmt = remember(is24) { java.text.SimpleDateFormat(if (is24) "HH:mm" else "h:mm", java.util.Locale("tr", "TR")) }
    Column(modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            S60Text(title, size = 20.sp, weight = FontWeight.Medium, modifier = Modifier.weight(1f))
            if (trailing != null) trailing()
            S60Text(fmt.format(java.util.Date(now)), size = 14.sp, color = S60.textDim)
        }
        Box(
            Modifier.fillMaxWidth().height(1.dp)
                .background(Brush.horizontalGradient(listOf(Color(0x00FFFFFF), Color(0x66FFFFFF), Color(0x00FFFFFF))))
        )
    }
}

@Composable
fun Panel(
    modifier: Modifier = Modifier,
    visible: Boolean = true,
    radius: Dp = 20.dp,
    content: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(radius)
    Box(
        if (!visible) modifier
        else modifier
            .background(
                Brush.verticalGradient(listOf(Color(0xB0262626), Color(0xC0101010))),
                shape
            )
            .border(
                1.dp,
                Brush.verticalGradient(listOf(Color(0x50FFFFFF), Color(0x14FFFFFF))),
                shape
            )
    ) { content() }
}

/** S60 tarzı sinyal çubukları (sol üst, aşağıdan yukarı genişleyen) */
@Composable
fun SignalBars(level: Int, modifier: Modifier = Modifier) {
    val bars = 7
    val filled = if (level < 0) 0 else ((level + 1) * bars / 5).coerceIn(0, bars)
    Column(modifier.width(22.dp), horizontalAlignment = Alignment.Start, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        for (i in bars - 1 downTo 0) {
            Box(
                Modifier
                    .height(3.dp)
                    .width((8 + i * 2).dp)
                    .background(if (i < filled) Color(0xFFEDEDED) else Color(0xFF4A4A4A), RoundedCornerShape(1.dp))
            )
        }
        Spacer(Modifier.height(2.dp))
        // anten simgesi
        Canvas(Modifier.size(10.dp, 8.dp)) {
            val w = size.width
            val h = size.height
            drawLine(Color(0xFFBDBDBD), Offset(w / 2, 0f), Offset(w / 2, h), strokeWidth = 1.5f)
            drawLine(Color(0xFFBDBDBD), Offset(0f, 0f), Offset(w / 2, h * 0.5f), strokeWidth = 1.5f)
            drawLine(Color(0xFFBDBDBD), Offset(w, 0f), Offset(w / 2, h * 0.5f), strokeWidth = 1.5f)
        }
    }
}

/** Belirli aralıklarla yenilenen değer (sinyal, WLAN gibi) */
@Composable
fun <T> rememberPolled(intervalMs: Long, read: () -> T): State<T> = produceState(read()) {
    while (true) {
        delay(intervalMs)
        value = read()
    }
}

/** Küçük büyüteç simgesi */
@Composable
fun SearchGlyph(size: Dp, color: Color = Color(0xFFDADADA)) {
    Canvas(Modifier.size(size)) {
        val r = this.size.minDimension * 0.32f
        val c = Offset(this.size.width * 0.42f, this.size.height * 0.42f)
        drawCircle(color, r, c, style = Stroke(this.size.minDimension * 0.11f))
        drawLine(
            color, Offset(c.x + r * 0.7f, c.y + r * 0.7f), Offset(this.size.width * 0.92f, this.size.height * 0.92f),
            strokeWidth = this.size.minDimension * 0.13f, cap = StrokeCap.Round
        )
    }
}

/** Küçük WLAN simgesi (yaylar) */
@Composable
fun WlanGlyph(size: Dp, on: Boolean) {
    val color = if (on) Color(0xFF8FD3FF) else Color(0xFF8A8A8A)
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val base = Offset(w / 2, h * 0.85f)
        for (k in 1..3) {
            val r = h * 0.25f * k
            drawArc(
                color, startAngle = 225f, sweepAngle = 90f, useCenter = false,
                topLeft = Offset(base.x - r, base.y - r), size = Size(r * 2, r * 2),
                style = Stroke(h * 0.09f, cap = StrokeCap.Round)
            )
        }
        drawCircle(color, h * 0.08f, base)
    }
}

private val WindowShape = RoundedCornerShape(14.dp)

/** S60 pencere arka planı: duvar kağıdının renklerinden (yoksa koyu metal), yuvarlak köşe, ince ışık kenarı */
@Composable
fun Modifier.s60Window(): Modifier {
    val pal = com.s60.launcher.WallpaperStore.popupColors.value
    val colors = if (pal != null) listOf(pal.first, pal.second) else listOf(Color(0xF2363636), Color(0xF21A1A1A))
    return this
        .clip(WindowShape)
        .background(Brush.verticalGradient(colors), WindowShape)
        .border(1.dp, Brush.verticalGradient(listOf(Color(0x80FFFFFF), Color(0x1AFFFFFF))), WindowShape)
}

/** S60 tarzı ince kaydırma çubuğu (sağ kenar) — liste */
fun Modifier.s60Scrollbar(state: androidx.compose.foundation.lazy.LazyListState): Modifier = drawWithContent {
    drawContent()
    val info = state.layoutInfo
    val total = info.totalItemsCount
    val visible = info.visibleItemsInfo
    if (total == 0 || visible.isEmpty() || visible.size >= total) return@drawWithContent
    val itemH = visible.first().size.coerceAtLeast(1)
    val first = state.firstVisibleItemIndex + state.firstVisibleItemScrollOffset / itemH.toFloat()
    drawScrollbar(first, visible.size, total)
}

/** S60 tarzı ince kaydırma çubuğu — ızgara */
fun Modifier.s60Scrollbar(state: androidx.compose.foundation.lazy.grid.LazyGridState, columns: Int): Modifier = drawWithContent {
    drawContent()
    val info = state.layoutInfo
    val total = info.totalItemsCount
    val visible = info.visibleItemsInfo
    if (total == 0 || visible.isEmpty() || visible.size >= total) return@drawWithContent
    val rows = (total + columns - 1) / columns
    val visRows = (visible.size + columns - 1) / columns
    val itemH = visible.first().size.height.coerceAtLeast(1)
    val firstRow = state.firstVisibleItemIndex / columns + state.firstVisibleItemScrollOffset / itemH.toFloat()
    drawScrollbar(firstRow, visRows, rows)
}

private fun androidx.compose.ui.graphics.drawscope.ContentDrawScope.drawScrollbar(first: Float, visible: Int, total: Int) {
    if (visible >= total) return
    val w = 3.dp.toPx()
    val x = size.width - w - 3.dp.toPx()
    val pad = 6.dp.toPx()
    val trackH = size.height - pad * 2
    val thumbH = (trackH * visible / total).coerceAtLeast(28.dp.toPx())
    val progress = (first / (total - visible).coerceAtLeast(1)).coerceIn(0f, 1f)
    val top = pad + (trackH - thumbH) * progress
    drawRoundRect(Color(0x33FFFFFF), Offset(x, pad), Size(w, trackH), CornerRadius(w))
    drawRoundRect(Color(0xD9FFFFFF), Offset(x, top), Size(w, thumbH), CornerRadius(w))
}
