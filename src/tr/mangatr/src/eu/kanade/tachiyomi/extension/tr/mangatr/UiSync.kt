package eu.kanade.tachiyomi.extension.tr.mangatr

import app.cash.quickjs.QuickJs
import eu.kanade.tachiyomi.network.HttpException
import keiyoushi.network.Fetch
import keiyoushi.network.post
import keiyoushi.utils.aesDecrypt
import keiyoushi.utils.aesGcm
import keiyoushi.utils.hmacSha256
import keiyoushi.utils.parseAs
import keiyoushi.utils.sha256
import keiyoushi.utils.toJsonRequestBody
import keiyoushi.utils.xor
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.FormBody
import okhttp3.Headers
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import java.util.Base64
import kotlin.time.Clock

// The site's layout-engine.js: a session key from a JS challenge and a proof of work,
// then HMAC-signed requests whose replies are AES-GCM encrypted with that key
class UiSync(private val client: OkHttpClient, private val baseUrl: String, private val headers: Headers) {

    private val lock = Mutex()
    private var key: ByteArray? = null
    private var clockSkew = 0L

    suspend fun fetch(mode: String, ref: String, offset: Int, from: HttpUrl, retry: Boolean = true): String {
        val key = lock.withLock { key ?: handshake(from).also { key = it } }
        val ts = Clock.System.now().epochSeconds + clockSkew
        val signed = headers.newBuilder()
            .set("X-Ui-Ts", ts.toString())
            .set("X-Ui-Sig", "$mode:$ref:$offset:1:$ts".hmacSha256(key).toHexString())
            .build()
        client.post("$baseUrl/app/manga/api/ui-sync.php?m=$mode", signed, Fetch.XHR.from(from), UiSyncRequestDto(ref, offset, 1).toJsonRequestBody(), ensureSuccess = false).use { response ->
            if (response.code == 401 && retry) {
                // The session key expired server-side
                lock.withLock { if (this.key === key) this.key = null }
                return fetch(mode, ref, offset, from, retry = false)
            }
            if (!response.isSuccessful) throw HttpException(response.code)
            val blob = response.body.bytes()
            return blob.copyOfRange(12, blob.size).aesDecrypt(aesGcm(key, blob.copyOfRange(0, 12))).decodeToString()
        }
    }

    private suspend fun handshake(from: HttpUrl): ByteArray {
        val body = FormBody.Builder().add("has_key", "0").build()
        val init = client.post("$baseUrl/app/manga/api/ui-sync.php?m=init", headers, Fetch.XHR.from(from), body).parseAs<UiSyncInitDto>()
        val answer = QuickJs.create().use { it.evaluate("(function(){${init.c}})()") }.toString()

        var nonce = 0
        var proof: ByteArray
        while (true) {
            proof = "${init.s}:$answer:$nonce".sha256()
            if (proof.leadingZeroBits() >= init.b) break
            nonce++
        }

        val verify = client.post(
            "$baseUrl/app/manga/api/ui-sync.php?m=verify",
            headers,
            Fetch.XHR.from(from),
            UiSyncVerifyRequestDto(answer, nonce.toString(), PROBE).toJsonRequestBody(),
        ).parseAs<UiSyncVerifyDto>()
        clockSkew = verify.st - Clock.System.now().epochSeconds
        return Base64.getDecoder().decode(verify.k).xor(proof)
    }

    private fun ByteArray.leadingZeroBits(): Int {
        var bits = 0
        for (byte in this) {
            val value = byte.toInt() and 0xFF
            if (value != 0) return bits + Integer.numberOfLeadingZeros(value) - 24
            bits += 8
        }
        return bits
    }

    companion object {
        // Screen, CPU count and WebGL support, as the page reports them
        private const val PROBE = "1080x2400:8:1"
    }
}
