package com.s60.launcher.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.s60.launcher.MenuItem
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * N96'daki (S60 3rd FP2) "at nalı" ve "V şekli" menü düzenleri.
 * Seçili simge en altta büyük durur; parmakla sağa-sola kaydırınca simgeler yol boyunca kayar.
 * Seçili simgeye dokununca açılır, diğerine dokununca o seçilir.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ArcMenu(
    items: List<MenuItem>,
    vShape: Boolean,
    selectedId: String?,
    running: Set<String>,
    iconSize: Dp,
    onSelect: (MenuItem) -> Unit,
    onOpen: (MenuItem) -> Unit,
    onLong: (MenuItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (items.isEmpty()) {
        Box(modifier)
        return
    }
    val selIndex = items.indexOfFirst { it.id == selectedId }.let { if (it < 0) 0 else it }
    LaunchedEffect(items, selectedId) {
        if (items.none { it.id == selectedId }) onSelect(items[0])
    }
    val pos = remember { Animatable(selIndex.toFloat()) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(selIndex) {
        if (pos.value.roundToInt() != selIndex || pos.value != selIndex.toFloat()) {
            pos.animateTo(selIndex.toFloat(), spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow))
        }
    }
    val density = LocalDensity.current
    val stepPx = with(density) { 64.dp.toPx() }

    BoxWithConstraints(
        modifier.pointerInput(items) {
            detectDragGestures(
                onDragEnd = {
                    val target = pos.value.roundToInt().coerceIn(0, items.lastIndex)
                    onSelect(items[target])
                    scope.launch { pos.animateTo(target.toFloat(), spring(dampingRatio = 0.85f)) }
                },
                onDrag = { change, drag ->
                    change.consume()
                    // sağa ya da aşağı sürükleyince simgeler yol boyunca ilerler
                    val d = if (vShape) drag.x else drag.x - drag.y * 0.6f
                    scope.launch {
                        pos.snapTo((pos.value - d / stepPx).coerceIn(-0.4f, items.lastIndex + 0.4f))
                    }
                }
            )
        }
    ) {
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        val iconPx = with(density) { iconSize.toPx() }
        val k = 5f
        val p = pos.value

        items.forEachIndexed { i, item ->
            val rel = i - p
            if (abs(rel) > k + 0.6f) return@forEachIndexed
            val s = rel / k
            val x: Float
            val y: Float
            if (vShape) {
                x = w / 2 + s * w * 0.40f
                y = h * 0.80f - abs(s) * h * 0.60f
            } else {
                val theta = s * 2.62f // ±150°
                x = w / 2 + sin(theta) * w * 0.38f
                y = h * 0.45f + cos(theta) * h * 0.36f
            }
            val a = abs(s).coerceAtMost(1f)
            val scale = 1.6f - 0.75f * a
            val alpha = (1f - 0.6f * a).coerceIn(0.25f, 1f)
            Box(
                Modifier
                    .offset { IntOffset((x - iconPx / 2).roundToInt(), (y - iconPx / 2).roundToInt()) }
                    .zIndex(10f - abs(rel))
                    .size(iconSize)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        this.alpha = alpha
                    }
                    .combinedClickable(
                        onClick = { if (i == selIndex) onOpen(item) else onSelect(item) },
                        onLongClick = { onLong(item) }
                    ),
                contentAlignment = Alignment.Center
            ) {
                MenuItemIcon(item, iconSize, running, animate = i == selIndex)
            }
        }

        // seçili öğenin adı: at nalının ortasında, V'nin üstünde
        val sel = items[selIndex]
        Column(
            Modifier
                .align(if (vShape) Alignment.TopCenter else Alignment.Center)
                .offset(y = if (vShape) 24.dp else (-10).dp)
                .width(220.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            S60Text(sel.label, size = 22.sp, weight = FontWeight.Medium, align = TextAlign.Center, modifier = Modifier.width(220.dp))
            S60Text("${selIndex + 1} / ${items.size}", size = 13.sp, color = S60.textDim, align = TextAlign.Center, modifier = Modifier.width(220.dp))
        }
    }
}
