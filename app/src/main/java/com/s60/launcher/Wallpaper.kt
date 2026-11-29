package com.s60.launcher

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Geçerli duvar kağıdı. image == null ise fırçalanmış metal çizilir. */
object WallpaperStore {
    val image = mutableStateOf<ImageBitmap?>(null)
    val dim = mutableFloatStateOf(0.25f)

    /** Açılır menüler için duvar kağıdından alınan renkler (üst, alt). null = metal (koyu gri) */
    val popupColors = mutableStateOf<Pair<Color, Color>?>(null)

    private fun customFile(ctx: Context) = File(ctx.filesDir, "duvar_kagidi.jpg")

    /** Uygulamaya gömülü varsayılan duvar kağıdı var mı? */
    @SuppressLint("DiscouragedApi")
    fun defaultResId(ctx: Context): Int =
        ctx.resources.getIdentifier("wallpaper_default", "drawable", ctx.packageName)

    fun hasCustom(ctx: Context) = customFile(ctx).exists()

    suspend fun load(ctx: Context, prefs: Prefs) {
        val choice = prefs.wallpaper
        val bmp = withContext(Dispatchers.IO) {
            try {
                when (choice) {
                    1 -> defaultResId(ctx).takeIf { it != 0 }?.let { decodeRes(ctx, it) }
                    3 -> customFile(ctx).takeIf { it.exists() }?.let { decodeFile(ctx, it) }
                    else -> null
                }
            } catch (_: Throwable) { null }
        }
        popupColors.value = bmp?.let { withContext(Dispatchers.Default) { paletteOf(it) } }
        image.value = bmp?.asImageBitmap()?.also { it.prepareToDraw() }
        dim.floatValue = prefs.wallpaperDim / 100f
    }

    /** Galeriden seçilen resmi uygulamanın içine kopyala */
    suspend fun importFrom(ctx: Context, uri: Uri): Boolean = withContext(Dispatchers.IO) {
        try {
            ctx.contentResolver.openInputStream(uri)?.use { input ->
                customFile(ctx).outputStream().use { input.copyTo(it) }
            }
            true
        } catch (_: Exception) { false }
    }

    private fun targetHeight(ctx: Context) = ctx.resources.displayMetrics.heightPixels.coerceAtLeast(1600)

    private fun decodeRes(ctx: Context, id: Int): Bitmap? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeResource(ctx.resources, id, o)
        o.inSampleSize = sample(o.outHeight, targetHeight(ctx))
        o.inJustDecodeBounds = false
        return BitmapFactory.decodeResource(ctx.resources, id, o)
    }

    private fun decodeFile(ctx: Context, f: File): Bitmap? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, o)
        o.inSampleSize = sample(o.outHeight, targetHeight(ctx))
        o.inJustDecodeBounds = false
        return BitmapFactory.decodeFile(f.path, o)
    }

    /**
     * Resmin orta ve alt kısmının ortalama renklerini al, yazılar okunaklı kalsın diye koyulaştır.
     * Menü ekranın alt yarısında açıldığı için oradaki renklere uyar.
     */
    private fun paletteOf(bmp: Bitmap): Pair<Color, Color> {
        val strip = Bitmap.createScaledBitmap(bmp, 1, 20, true)
        fun at(fraction: Float): Color {
            val c = strip.getPixel(0, (fraction * 19).toInt().coerceIn(0, 19))
            return Color(c)
        }
        fun deepen(c: Color, k: Float): Color {
            // koyulaştır ama doygunluğu koru
            return Color(c.red * k, c.green * k, c.blue * k, 0.96f)
        }
        val top = deepen(at(0.45f), 0.62f)
        val bottom = deepen(at(0.85f), 0.42f)
        return top to bottom
    }

    private fun sample(h: Int, target: Int): Int {
        var s = 1
        while (h / (s * 2) >= target) s *= 2
        return s
    }
}
