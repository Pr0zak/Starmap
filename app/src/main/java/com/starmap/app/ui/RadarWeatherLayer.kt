package com.starmap.app.ui

import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.sin

/** Where the shared frame bitmap sits relative to the scope, plus the draw transform. */
private data class WeatherGrid(
    val grid: WeatherTiles.Grid,
    val cx: Float, val cy: Float,
    val observerX: Float, val observerY: Float, // observer's pixel inside the bitmap
    val scaleFactor: Float,
)

/**
 * Animated weather layer. Every frame is pre-rendered to a bitmap up front (keyed by
 * frame path) so playback is smooth and tear-free, then the current frame is drawn on a
 * Canvas — scaled/rotated/positioned to fill the screen aligned with the range rings.
 * [mode] is 1 = rain, 2 = clouds. [onBuffered] reports prefetch progress (loaded, total).
 */
@Composable
internal fun RadarWeatherLayer(
    latitude: Double,
    longitude: Double,
    maxRangeKm: Float,
    headingUp: Boolean,
    bearing: () -> Float,
    mode: Int,
    opacity: Float,
    host: String?,
    frames: List<WeatherTiles.Frame>,
    frameIndex: Int,
    onBuffered: (loaded: Int, total: Int) -> Unit,
    insets: RadarInsets,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current.density
    var sizePx by remember { mutableStateOf(IntSize.Zero) }
    var wg by remember { mutableStateOf<WeatherGrid?>(null) }
    val bitmaps = remember { mutableStateMapOf<String, Bitmap>() }

    val w = sizePx.width.toFloat()
    val h = sizePx.height.toFloat()
    val framesKey = frames.lastOrNull()?.path ?: ""

    // Free the previous generation's bitmaps when the layer leaves composition.
    DisposableEffect(Unit) {
        onDispose {
            bitmaps.values.forEach { if (!it.isRecycled) it.recycle() }
            bitmaps.clear()
        }
    }

    // Round the centre to ~1 km so GPS jitter doesn't keep restarting the prefetch.
    LaunchedEffect(sizePx, insets, keyRound(latitude), keyRound(longitude), maxRangeKm, mode, host, framesKey) {
        bitmaps.values.forEach { if (!it.isRecycled) it.recycle() }
        bitmaps.clear()
        wg = null
        onBuffered(0, frames.size)
        if (w <= 0f || h <= 0f || host == null || frames.isEmpty()) return@LaunchedEffect

        // Wait for a pinch to settle, so it doesn't start a download at every step.
        delay(400)

        val g = radarGeometry(w, h, insets)
        val metersPerPixel = maxRangeKm * 1000.0 / g.r
        val desiredZoom = (ln(156543.03392 * cos(Math.toRadians(latitude)) / metersPerPixel) / ln(2.0))
            .coerceIn(2.0, 12.0)
        // Pick a tile zoom that keeps the grid small and within the data's range, then
        // scale to the exact scope zoom. Rain tiles are double size, so they can come from
        // one zoom further out.
        val tileZoom = if (mode == 2) {
            floor(desiredZoom).toInt().coerceIn(2, CloudTiles.MAX_ZOOM)
        } else {
            (floor(desiredZoom).toInt() - 1).coerceIn(1, WeatherTiles.MAX_ZOOM)
        }
        val nativeScale = Math.pow(2.0, desiredZoom - tileZoom).toFloat()

        val n = 1 shl tileZoom
        val ogx = (longitude + 180.0) / 360.0 * n * 256.0
        val s = sin(Math.toRadians(latitude))
        val ogy = (0.5 - ln((1 + s) / (1 - s)) / (4 * PI)) * n * 256.0
        val halfX = w / 2.0 * 1.15 / nativeScale
        val halfY = h / 2.0 * 1.15 / nativeScale
        val txMin = floor((ogx - halfX) / 256.0).toInt()
        val txMax = floor((ogx + halfX) / 256.0).toInt()
        val tyMin = floor((ogy - halfY) / 256.0).toInt()
        val tyMax = floor((ogy + halfY) / 256.0).toInt()
        // Composite at full tile size for the common (small-grid) case so it's sharp; only
        // halve it when the grid is large, to bound memory across 13 frames.
        val tileCount = (txMax - txMin + 1) * (tyMax - tyMin + 1)
        val outPx = if (mode == 2) {
            if (tileCount <= 24) 256 else 128
        } else {
            if (tileCount <= 6) WeatherTiles.TILE_PX else WeatherTiles.TILE_PX / 2
        }
        val ratio = outPx / 256.0
        val grid = WeatherTiles.Grid(tileZoom, txMin, txMax, tyMin, tyMax)
        wg = WeatherGrid(
            grid = grid, cx = g.cx, cy = g.cy,
            observerX = ((ogx - txMin * 256) * ratio).toFloat(),
            observerY = ((ogy - tyMin * 256) * ratio).toFloat(),
            scaleFactor = (nativeScale / ratio).toFloat(),
        )

        var done = 0
        // Newest first: that's the frame on screen while the rest load.
        for (f in frames.asReversed()) {
            val bmp = if (mode == 2) {
                CloudTiles.loadBitmap(grid, outPx, longitude)
            } else {
                WeatherTiles.loadFrameBitmap(host, f.path, rain = mode == 1, grid = grid, outPx = outPx)
            }
            if (bmp != null) bitmaps[f.path] = bmp
            done++
            onBuffered(done, frames.size) // count attempts so a failed tile can't stall buffering
        }
    }

    // Reused across frames instead of allocating a Matrix/Paint every draw.
    val drawMatrix = remember { Matrix() }
    val drawPaint = remember { Paint().apply { isFilterBitmap = true } }

    Box(modifier.fillMaxSize().onSizeChanged { sizePx = it }) {
        val grid = wg ?: return@Box
        Canvas(Modifier.fillMaxSize()) {
            val f = frames.getOrNull(frameIndex) ?: return@Canvas
            val bmp = bitmaps[f.path] ?: return@Canvas
            if (bmp.isRecycled) return@Canvas
            drawMatrix.reset()
            drawMatrix.postTranslate(-grid.observerX, -grid.observerY)
            drawMatrix.postScale(grid.scaleFactor, grid.scaleFactor)
            if (headingUp) drawMatrix.postRotate(-bearing())
            drawMatrix.postTranslate(grid.cx, grid.cy)
            drawPaint.alpha = (opacity * 255).toInt().coerceIn(0, 255)
            drawContext.canvas.nativeCanvas.drawBitmap(bmp, drawMatrix, drawPaint)
        }
    }
}

private fun keyRound(v: Double): Double = Math.round(v * 100.0) / 100.0
