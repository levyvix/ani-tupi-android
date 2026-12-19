package dev.levyvix.anitupi.data.plugins

import dev.levyvix.anitupi.data.model.PlayerSource
import dev.levyvix.anitupi.data.net.Http
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.URLDecoder
import java.net.URLEncoder

object PluginKit {
    val defaultHeaders: Map<String, String> = Http.defaultHeaders

    fun storePlayerSource(
        container: MutableList<PlayerSource>,
        url: String,
        headers: Map<String, String> = emptyMap(),
    ): Boolean {
        val clean = url.trim().replace("\\/", "/")
        if (clean.isBlank()) return false
        if (container.any { it.url == clean }) return false
        container.add(PlayerSource(clean, headers))
        return true
    }

    /** Direct HLS URL embedded in anivideo's videohls.php `d=` parameter. */
    fun extractAnivideoHls(html: String): String? {
        val match = Regex("""https://api\.anivideo\.net/videohls\.php\?d=([^"'<>&\s]+)""")
            .find(html) ?: return null
        val base = URLDecoder.decode(match.groupValues[1].substringBefore("&"), "UTF-8")
        return when {
            base.endsWith(".m3u8") -> base
            base.endsWith(".mp4") -> "$base/index.m3u8"
            else -> base
        }
    }

    fun urlEncode(value: String): String = URLEncoder.encode(value, "UTF-8")
    fun urlDecode(value: String): String = URLDecoder.decode(value, "UTF-8")

    fun absolutize(base: String, href: String): String =
        try {
            java.net.URI(base).resolve(href).toString()
        } catch (_: Exception) {
            href
        }

    fun firstJsonObject(text: String): JsonElement = Json.parseToJsonElement(text)

    fun JsonElement.str(key: String): String? =
        (this as? kotlinx.serialization.json.JsonObject)?.get(key)
            ?.let { (it as? JsonPrimitive)?.contentOrNullSafe() }

    fun JsonElement.int(key: String): Int? = str(key)?.toIntOrNull()

    fun JsonElement.obj(key: String): JsonElement? =
        (this as? kotlinx.serialization.json.JsonObject)?.get(key)

    fun JsonElement.arr(key: String): JsonArray? = obj(key) as? JsonArray

    private fun JsonPrimitive.contentOrNullSafe(): String? =
        if (this is kotlinx.serialization.json.JsonNull) null else content

    fun JsonElement.arrOrEmpty(): JsonArray = this as? JsonArray ?: JsonArray(emptyList())

    fun JsonArray.objects(): List<JsonElement> =
        filterIsInstance<kotlinx.serialization.json.JsonObject>()
}
