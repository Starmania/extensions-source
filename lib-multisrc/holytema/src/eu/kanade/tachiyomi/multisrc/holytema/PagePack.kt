package eu.kanade.tachiyomi.multisrc.holytema

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import keiyoushi.utils.aesCtr
import keiyoushi.utils.hmacSha256
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Response
import okhttp3.ResponseBody.Companion.asResponseBody
import okio.Buffer
import okio.BufferedSource
import java.io.IOException
import javax.crypto.Cipher
import kotlin.io.encoding.Base64

/** The cipher of [name], which is the `p` of a page link, or "sira" for the page order. */
internal fun readerCipher(name: String, chapterKey: String): Cipher = aesCtr(name.hmacSha256(Base64.decode(chapterKey)), ByteArray(16))

private class Strip(val top: Int, val size: Long, val type: Int, val isFake: Boolean)

/** Rebuilds a page the site sends as strips in random order, with fake ones among them. */
internal fun Response.unpackPage(): Response {
    val image = Buffer()
    val mediaType = body.source().use { it.unpackPage(image) }
    return newBuilder().body(image.asResponseBody(mediaType, image.size)).build()
}

private fun BufferedSource.unpackPage(output: Buffer): MediaType {
    if (readInt() != PACK_MAGIC) throw IOException("Sayfa çözülemedi")
    val count = readShort().toInt()
    val width = readInt()
    val height = readInt()
    val strips = List(count) { Strip(readInt(), readInt().toLong(), readByte().toInt(), readByte().toInt() == 1) }

    // A page left whole is passed on as it is
    if (strips.count { !it.isFake } == 1) {
        val whole = strips.first { !it.isFake }
        strips.takeWhile { it !== whole }.forEach { skip(it.size) }
        readStrip(whole, output)
        return STRIP_TYPES[whole.type]
    }

    val page = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(page)
    for (strip in strips) {
        if (strip.isFake) {
            skip(strip.size)
            continue
        }
        val data = Buffer().also { readStrip(strip, it) }
        val bitmap = BitmapFactory.decodeStream(data.inputStream()) ?: throw IOException("Sayfa çözülemedi")
        canvas.drawBitmap(bitmap, 0f, strip.top.toFloat(), null)
        bitmap.recycle()
    }
    page.compress(Bitmap.CompressFormat.JPEG, 90, output.outputStream())
    page.recycle()
    return JPEG
}

// WebP strips come without their RIFF header
private fun BufferedSource.readStrip(strip: Strip, output: Buffer) {
    if (STRIP_TYPES[strip.type] == WEBP) output.writeUtf8("RIFF").writeIntLe(strip.size.toInt() + 4).writeUtf8("WEBP")
    readFully(output, strip.size)
}

private const val PACK_MAGIC = 0x415A5031
private val WEBP = "image/webp".toMediaType()
private val JPEG = "image/jpeg".toMediaType()
private val STRIP_TYPES = listOf(WEBP, JPEG, "image/png".toMediaType(), "image/gif".toMediaType())
