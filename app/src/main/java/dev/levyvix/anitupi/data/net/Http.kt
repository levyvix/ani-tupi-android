package dev.levyvix.anitupi.data.net

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

class CloudflareChallengeException(
    url: String,
) : IOException("Cloudflare blockou a requisição ($url)")

class HttpStatusException(
    url: String,
    val statusCode: Int,
) : IOException("HTTP $statusCode em $url") {
    /** Transient failures (429/408) are worth retrying; other 4xx responses are permanent. */
    val isRetryable: Boolean
        get() = statusCode !in 400..499 || statusCode == 408 || statusCode == 429
}

object Http {
    const val USER_AGENT =
        "Mozilla/5.0 (X11; Linux x86_64; rv:126.0) Gecko/20100101 Firefox/126.0"

    val defaultHeaders: Map<String, String> =
        mapOf(
            "User-Agent" to USER_AGENT,
            "Accept-Language" to "pt-BR,pt;q=0.9",
        )

    val json =
        Json {
            ignoreUnknownKeys = true
            isLenient = true
            explicitNulls = false
            coerceInputValues = true
        }

    val client: OkHttpClient =
        OkHttpClient
            .Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .build()

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()
    private val noRedirectClient: OkHttpClient by lazy {
        client
            .newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }

    /** Raw request with retries. Returns response body as text. */
    fun request(
        url: String,
        method: String = "GET",
        headers: Map<String, String> = emptyMap(),
        body: String? = null,
        contentType: String? = null,
        retries: Int = 2,
        followRedirects: Boolean = true,
    ): String {
        var lastError: Exception? = null
        val attempts = retries.coerceAtLeast(0) + 1
        for (attempt in 0 until attempts) {
            try {
                val builder = Request.Builder().url(url)
                val merged = defaultHeaders + headers
                merged.forEach { (k, v) -> builder.header(k, v) }
                if (body != null) {
                    val type =
                        (contentType ?: "application/x-www-form-urlencoded; charset=UTF-8")
                            .toMediaType()
                    builder.method(method, body.toRequestBody(type))
                } else if (method != "GET") {
                    builder.method(method, "".toRequestBody(jsonMedia))
                }
                val request = builder.build()
                val clientToUse = if (followRedirects) client else noRedirectClient
                clientToUse.newCall(request).execute().use { response ->
                    if (response.code == 403 &&
                        response.header("cf-mitigated")?.lowercase() == "challenge"
                    ) {
                        throw CloudflareChallengeException(url)
                    }
                    if (!response.isSuccessful) throw HttpStatusException(url, response.code)
                    return response.body?.string().orEmpty()
                }
            } catch (e: CloudflareChallengeException) {
                throw e
            } catch (e: HttpStatusException) {
                if (!e.isRetryable) throw e
                lastError = e
                if (attempt < attempts - 1) {
                    try {
                        Thread.sleep(350L * (attempt + 1))
                    } catch (_: InterruptedException) {
                        Thread.currentThread().interrupt()
                        break
                    }
                }
            } catch (e: IllegalArgumentException) {
                // Malformed URLs cannot succeed on retry.
                throw e
            } catch (e: Exception) {
                lastError = e
                if (attempt < attempts - 1) {
                    try {
                        Thread.sleep(350L * (attempt + 1))
                    } catch (_: InterruptedException) {
                        Thread.currentThread().interrupt()
                        break
                    }
                }
            }
        }
        throw IOException(lastError?.message ?: "Falha ao acessar $url", lastError)
    }

    fun getText(
        url: String,
        headers: Map<String, String> = emptyMap(),
        retries: Int = 2,
    ): String = request(url, headers = headers, retries = retries)

    fun getJson(
        url: String,
        headers: Map<String, String> = emptyMap(),
    ): JsonElement = json.parseToJsonElement(getText(url, headers))

    /**
     * Peeks the response Content-Type without downloading the body. Some CDNs
     * serve HLS playlists behind .jpg URLs, so the player needs this hint.
     */
    fun detectMimeType(
        url: String,
        headers: Map<String, String> = emptyMap(),
    ): String? {
        return try {
            val request =
                Request
                    .Builder()
                    .url(url)
                    .header("Range", "bytes=0-0")
                    .apply { (defaultHeaders + headers).forEach { (k, v) -> header(k, v) } }
                    .get()
                    .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful && response.code != 416) return null
                response
                    .header("Content-Type")
                    ?.substringBefore(';')
                    ?.trim()
                    ?.lowercase()
            }
        } catch (_: Exception) {
            null
        }
    }

    fun isHlsMime(mime: String?): Boolean {
        if (mime == null) return false
        return "mpegurl" in mime || "m3u8" in mime
    }

    fun postJson(
        url: String,
        payload: String,
        headers: Map<String, String> = emptyMap(),
    ): String =
        request(
            url = url,
            method = "POST",
            headers = headers,
            body = payload,
            contentType = "application/json",
            retries = 1,
        )

    fun postForm(
        url: String,
        form: Map<String, String>,
        headers: Map<String, String> = emptyMap(),
    ): String {
        val body = FormBody.Builder().apply { form.forEach { (k, v) -> add(k, v) } }.build()
        val request =
            Request
                .Builder()
                .url(url)
                .apply { (defaultHeaders + headers).forEach { (k, v) -> header(k, v) } }
                .post(body)
                .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code} em $url")
            return response.body?.string().orEmpty()
        }
    }
}
