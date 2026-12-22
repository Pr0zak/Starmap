package com.starmap.app.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.util.LruCache
import com.starmap.app.net.Http
import com.starmap.app.net.RateLimiter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray

/**
 * Weather radar/cloud tiles from RainViewer (free, no API key). Provides a timeline
 * of past frames so the radar can animate precipitation / clouds over the last ~2h.
 * Frames are pre-rendered to bitmaps so playback is smooth (osmdroid's tile cache is
 * keyed by coordinate, not frame, so swapping sources live would thrash and tear).
 * See https://www.rainviewer.com/api.html
 */
object WeatherTiles {

    data class Frame(val timeSec: Long, val path: String)

    data class Maps(val host: String, val rain: List<Frame>) {
        fun frames(mode: Int): List<Frame> = if (mode == 1) rain else emptyList()
    }

    /** Tile grid (Web-Mercator zoom [z]) covering the scope, shared by every frame. */
    data class Grid(val z: Int, val txMin: Int, val txMax: Int, val tyMin: Int, val tyMax: Int)

    /**
     * Deepest zoom to request. RainViewer's data stops at zoom 7 in 256 px tiles; a 512 px
     * tile one zoom out has the same detail and needs a quarter of the requests.
     */
    const val MAX_ZOOM = 6
    const val TILE_PX = 512

    /** RainViewer allows 100 requests a minute per address; the margin is for the frame list. */
    private val limiter = RateLimiter(max = 90, windowMillis = 60_000L)

    /** Tile images by URL. A frame's tiles never change, so zooming or panning back is free. */
    private val tileCache = object : LruCache<String, ByteArray>(16 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ByteArray): Int = value.size
    }

    /** One tile's bytes, retried a couple of times; null only if it keeps failing. */
    private suspend fun tileBytes(url: String): ByteArray? {
        tileCache.get(url)?.let { return it }
        repeat(3) { attempt ->
            if (attempt > 0) delay(2_000L * attempt)
            limiter.acquire()
            Http.getBytes(url)?.let {
                tileCache.put(url, it)
                return it
            }
        }
        return null
    }

    suspend fun fetch(): Maps? {
        val root = Http.getJson("https://api.rainviewer.com/public/weather-maps.json") ?: return null
        return try {
            val host = root.getString("host")
            val radar = root.optJSONObject("radar")
            val rain = parse(radar?.optJSONArray("past")) + parse(radar?.optJSONArray("nowcast"))
            Maps(host, rain)
        } catch (e: Exception) {
            null
        }
    }

    private fun parse(arr: JSONArray?): List<Frame> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).map { i ->
            val f = arr.getJSONObject(i)
            Frame(f.getLong("time"), f.getString("path"))
        }
    }

    /**
     * Download every tile of one frame over [grid] and composite them into a single
     * bitmap (transparent where there's no precipitation). [rain] picks a precipitation
     * colour scheme; otherwise an infrared-cloud scheme.
     */
    suspend fun loadFrameBitmap(host: String, path: String, rain: Boolean, grid: Grid, outPx: Int): Bitmap? {
        val wTiles = grid.txMax - grid.txMin + 1
        val hTiles = grid.tyMax - grid.tyMin + 1
        if (wTiles <= 0 || hTiles <= 0 || wTiles * hTiles > 120) return null
        val suffix = if (rain) "/2/1_1.png" else "/0/0_0.png"
        val n = 1 shl grid.z
        val out = outPx
        return withContext(Dispatchers.IO) {
            val bmp = Bitmap.createBitmap(wTiles * out, hTiles * out, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            val paint = android.graphics.Paint().apply { isFilterBitmap = true }
            coroutineScope {
                val jobs = ArrayList<kotlinx.coroutines.Deferred<Unit>>()
                for (tx in grid.txMin..grid.txMax) {
                    for (ty in grid.tyMin..grid.tyMax) {
                        if (ty < 0 || ty >= n) continue
                        val wx = ((tx % n) + n) % n
                        val dstX = (tx - grid.txMin) * out
                        val dstY = (ty - grid.tyMin) * out
                        jobs += async {
                            val url = "$host$path/$TILE_PX/${grid.z}/$wx/$ty$suffix"
                            // A tile that can't be fetched or read is left transparent.
                            val tile = tileBytes(url)?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
                            if (tile != null) {
                                val dst = android.graphics.Rect(dstX, dstY, dstX + out, dstY + out)
                                synchronized(canvas) { canvas.drawBitmap(tile, null, dst, paint) }
                                tile.recycle()
                            }
                        }
                    }
                }
                jobs.awaitAll()
            }
            bmp
        }
    }
}
