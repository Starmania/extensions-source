package eu.kanade.tachiyomi.extension.ja.pixivcomic

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Rect
import keiyoushi.utils.sha256
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Response
import okhttp3.ResponseBody.Companion.asResponseBody
import okio.Buffer
import java.nio.ByteBuffer
import java.nio.ByteOrder

// Port of the web viewer's unscrambler: within each row of blocks, the block columns are shuffled
// by a xoshiro128** stream seeded from the page key. The partial strip on the right is left in place.
class GridShuffleInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val (gridSize, key) = request.url.fragment?.split(':', limit = 2)
            ?.takeIf { it.size == 2 }
            ?: return chain.proceed(request)

        val response = chain.proceed(
            request.newBuilder().header("X-Cobalt-Thumber-Parameter-GridShuffle-Key", key).build(),
        )
        if (!response.isSuccessful) return response

        val image = response.use { BitmapFactory.decodeStream(it.body.byteStream()) }
        val result = unshuffle(image, gridSize.toInt(), key)
        image.recycle()

        val buffer = Buffer()
        result.compress(Bitmap.CompressFormat.JPEG, 90, buffer.outputStream())
        result.recycle()

        return response.newBuilder()
            .body(buffer.asResponseBody(MEDIA_TYPE, buffer.size))
            .build()
    }

    private fun unshuffle(image: Bitmap, gridSize: Int, key: String): Bitmap {
        val width = image.width
        val height = image.height
        val columns = width / gridSize
        val rows = (height + gridSize - 1) / gridSize

        val random = Xoshiro128StarStar((SALT + key).sha256())
        repeat(100) { random.next() }
        val tables = Array(rows) {
            IntArray(columns) { it }.apply {
                for (i in columns - 1 downTo 1) {
                    val j = (random.next().toUInt() % (i + 1).toUInt()).toInt()
                    val tmp = this[i]
                    this[i] = this[j]
                    this[j] = tmp
                }
            }
        }

        val result = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)
        val src = Rect()
        val dst = Rect()
        for (row in 0 until rows) {
            val top = row * gridSize
            val bottom = minOf(top + gridSize, height)
            tables[row].forEachIndexed { from, to ->
                src.set(from * gridSize, top, (from + 1) * gridSize, bottom)
                dst.set(to * gridSize, top, (to + 1) * gridSize, bottom)
                canvas.drawBitmap(image, src, dst, null)
            }
        }
        if (columns * gridSize < width) {
            src.set(columns * gridSize, 0, width, height)
            canvas.drawBitmap(image, src, src, null)
        }
        return result
    }

    private class Xoshiro128StarStar(seed: ByteArray) {
        private val s = IntArray(4).also { ByteBuffer.wrap(seed).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer().get(it) }

        fun next(): Int {
            val result = (s[1] * 5).rotateLeft(7) * 9
            val t = s[1] shl 9
            s[2] = s[2] xor s[0]
            s[3] = s[3] xor s[1]
            s[1] = s[1] xor s[2]
            s[0] = s[0] xor s[3]
            s[2] = s[2] xor t
            s[3] = s[3].rotateLeft(11)
            return result
        }
    }

    companion object {
        private const val SALT = "4wXCKprMMoxnyJ3PocJFs4CYbfnbazNe"
        private val MEDIA_TYPE = "image/jpeg".toMediaType()
    }
}
