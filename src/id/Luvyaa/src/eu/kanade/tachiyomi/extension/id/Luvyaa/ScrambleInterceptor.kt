@file:Suppress("ktlint:standard:package-name")

package eu.kanade.tachiyomi.extension.id.Luvyaa

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Rect
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Response
import okhttp3.ResponseBody.Companion.asResponseBody
import okio.Buffer

/**
 * Puts back the tiles of a page the reader shuffled. `sc=v2_<seed in hex>_<cols>x<rows>` on the image URL is the
 * same `scramble` the reader API returns; this is the reader's own canvas routine.
 */
class ScrambleInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val match = request.url.queryParameter("sc")?.let(SCRAMBLE_REGEX::matchEntire)
            ?: return chain.proceed(request)
        val (seed, cols, rows) = match.destructured

        val response = chain.proceed(request)
        if (!response.isSuccessful) return response

        val source = response.use { BitmapFactory.decodeStream(it.body.byteStream()) }
        val grid = Grid(source.width, source.height, cols.toInt(), rows.toInt())
        val output = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        canvas.drawBitmap(source, 0f, 0f, null)
        if (grid.count >= 2) {
            val order = shuffle(seed.toLong(16).toInt(), grid.count)
            for (tile in 0 until grid.count) {
                canvas.drawBitmap(source, grid.rect(tile), grid.rect(order[tile]), null)
            }
        }
        source.recycle()

        val buffer = Buffer()
        output.compress(Bitmap.CompressFormat.JPEG, 90, buffer.outputStream())
        output.recycle()
        return response.newBuilder()
            .body(buffer.asResponseBody(JPEG_MEDIA_TYPE, buffer.size))
            .build()
    }

    private class Grid(width: Int, height: Int, cols: Int, rows: Int) {
        val tileWidth: Int
        val tileHeight: Int
        val cols: Int
        val count: Int

        init {
            val wantedCols = cols.coerceIn(2, 10)
            val wantedRows = rows.coerceIn(2, 10)
            val w = width / wantedCols / 8 * 8
            val h = height / wantedRows / 8 * 8
            if (width < 8 || height < 8 || w < 8 || h < 8) {
                tileWidth = 0
                tileHeight = 0
                this.cols = 0
                count = 0
            } else {
                tileWidth = w
                tileHeight = h
                this.cols = minOf(wantedCols, width / w)
                count = this.cols * minOf(wantedRows, height / h)
            }
        }

        fun rect(tile: Int): Rect {
            val left = tile % cols * tileWidth
            val top = tile / cols * tileHeight
            return Rect(left, top, left + tileWidth, top + tileHeight)
        }
    }

    // Fisher-Yates driven by mulberry32, as the reader does it; an identity result is never used
    private fun shuffle(seed: Int, size: Int): IntArray {
        val order = IntArray(size) { it }
        var state = seed
        for (i in size - 1 downTo 1) {
            state += 0x6D2B79F5
            var t = (state xor (state ushr 15)) * (1 or state)
            t = (t + (t xor (t ushr 7)) * (61 or t)) xor t
            val random = (t xor (t ushr 14)).toUInt().toDouble() / 4294967296.0
            val j = (random * (i + 1)).toInt()
            order[i] = order[j].also { order[j] = order[i] }
        }
        if (order.withIndex().all { (i, v) -> i == v }) order[0] = order[1].also { order[1] = order[0] }
        return order
    }

    companion object {
        private val SCRAMBLE_REGEX = Regex("""v2_([0-9a-f]{1,8})_(\d+)x(\d+)""")
        private val JPEG_MEDIA_TYPE = "image/jpeg".toMediaType()
    }
}
