package dev.levyvix.anitupi.data.plugins

import dev.levyvix.anitupi.data.net.Http
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive

/**
 * Resolve blogger.com video tokens to direct googlevideo.com MP4 URLs.
 * Port of scrapers/core/blogger_resolver.py.
 */
object BloggerResolver {
    private val headers =
        mapOf(
            "User-Agent" to "Mozilla/5.0 (X11; Linux x86_64; rv:126.0) Gecko/20100101 Firefox/126.0",
            "Accept-Language" to "pt-BR,pt;q=0.9",
        )
    private val itagPriority = mapOf(22 to 720, 18 to 360)

    fun resolveBloggerToken(token: String): String? = resolveBloggerStreams(token).firstOrNull()

    fun resolveBloggerStreams(token: String): List<String> {
        val inner = fetchBatchexecuteInner(token)
        val array =
            inner as? JsonArray
                ?: throw PluginException("Resposta inesperada do Blogger")
        if (array.size < 3) throw PluginException("Resposta inesperada do Blogger")
        val streams =
            array[2] as? JsonArray
                ?: throw PluginException("Sem streams no Blogger")
        if (streams.isEmpty()) throw PluginException("Sem streams no Blogger")

        val ranked = mutableListOf<Pair<Int, String>>()
        for (stream in streams) {
            val entry = stream as? JsonArray ?: continue
            if (entry.isEmpty()) continue
            val url = (entry[0] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: continue
            if (!url.contains("googlevideo.com")) continue
            val itag = itagFromStream(entry)
            ranked.add((itagPriority[itag] ?: itag) to url)
        }
        if (ranked.isEmpty()) throw PluginException("Sem URLs googlevideo no Blogger")
        return ranked.sortedByDescending { it.first }.map { it.second }.distinct()
    }

    private fun itagFromStream(entry: JsonArray): Int {
        val itags = entry.getOrNull(1) as? JsonArray
        val fromList = (itags?.firstOrNull() as? JsonPrimitive)?.content?.toIntOrNull()
        if (fromList != null) return fromList
        val url = (entry[0] as? JsonPrimitive)?.content.orEmpty()
        return Regex("[?&]itag=(\\d+)")
            .find(url)
            ?.groupValues
            ?.get(1)
            ?.toIntOrNull() ?: 0
    }

    private fun fetchBatchexecuteInner(token: String): JsonElement {
        val page = Http.getText("https://www.blogger.com/video.g?token=$token", headers = headers)
        val fsid =
            Regex("\"FdrFJe\"\\s*:\\s*\"(-?\\d+)\"").find(page)?.groupValues?.get(1)
                ?: throw PluginException("Sessão do Blogger não encontrada")
        val bl =
            Regex("\"cfb2h\"\\s*:\\s*\"([^\"]+)\"").find(page)?.groupValues?.get(1)
                ?: throw PluginException("Sessão do Blogger não encontrada")

        val wcwn =
            buildJsonArray {
                add(JsonPrimitive(token))
                add(kotlinx.serialization.json.JsonNull)
                add(JsonPrimitive(0))
            }
        val outerReq =
            buildJsonArray {
                add(
                    buildJsonArray {
                        add(JsonPrimitive("WcwnYd"))
                        add(JsonPrimitive(wcwn.toString()))
                        add(kotlinx.serialization.json.JsonNull)
                        add(JsonPrimitive("generic"))
                    },
                )
            }
        val fReq = buildJsonArray { add(outerReq) }.toString()
        val params =
            listOf(
                "rpcids" to "WcwnYd",
                "source-path" to "/video.g",
                "f.sid" to fsid,
                "bl" to bl,
                "hl" to "pt-BR",
                "_reqid" to "1",
                "rt" to "c",
            ).joinToString("&") { (k, v) -> "$k=${PluginKit.urlEncode(v)}" }

        val body = "f.req=${PluginKit.urlEncode(fReq)}"
        val text =
            Http.request(
                url = "https://www.blogger.com/_/BloggerVideoPlayerUi/data/batchexecute?$params",
                method = "POST",
                headers =
                    headers +
                        mapOf(
                            "Content-Type" to "application/x-www-form-urlencoded;charset=UTF-8",
                            "X-Same-Domain" to "1",
                            "Referer" to "https://www.blogger.com/video.g?token=$token",
                        ),
                body = body,
                contentType = "application/x-www-form-urlencoded; charset=UTF-8",
            )
        val jsonLine =
            text.lines().map { it.trim() }.firstOrNull { it.startsWith("[[") }
                ?: throw PluginException("Sem JSON na resposta do Blogger")
        val outer = Json.parseToJsonElement(jsonLine).jsonArray
        val first = outer.firstOrNull()?.jsonArray
        val payload = first?.getOrNull(2)?.jsonPrimitive?.content
        if (payload.isNullOrBlank()) throw PluginException("Resposta vazia do Blogger")
        return Json.parseToJsonElement(payload)
    }
}
