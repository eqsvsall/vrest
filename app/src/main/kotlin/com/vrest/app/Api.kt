package com.vrest.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

// Endpoint Pinterest, diport dari pin.js (scraper oleh Rin imup).
private const val BASE = "https://www.pinterest.com"
const val UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36"

data class Pin(val id: String, val title: String, val image: String, val ratio: Float, val video: String, val by: String) {
    fun json() = JSONObject().put("id", id).put("title", title).put("image", image).put("ratio", ratio.toDouble()).put("video", video).put("by", by)
    companion object {
        fun of(o: JSONObject) = Pin(o.getString("id"), o.optString("title"), o.getString("image"), o.optDouble("ratio", 0.75).toFloat(), o.optString("video"), o.optString("by"))
    }
}

data class Page(val pins: List<Pin>, val next: String)

object Api {
    private val jar = object : CookieJar {
        val store = mutableMapOf<String, Cookie>()
        @Synchronized override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) { cookies.forEach { store[it.name] = it } }
        @Synchronized override fun loadForRequest(url: HttpUrl) = store.values.filter { it.matches(url) }
        @Synchronized fun csrf() = store["csrftoken"]?.value
    }
    val http = OkHttpClient.Builder().cookieJar(jar).build()

    private fun get(url: String, extra: Map<String, String> = emptyMap()): okhttp3.Response {
        val b = Request.Builder().url(url).header("User-Agent", UA).header("Accept-Language", "id-ID,id;q=0.9,en;q=0.8").header("Referer", BASE)
        extra.forEach { (k, v) -> b.header(k, v) }
        return http.newCall(b.build()).execute()
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

    private fun resource(name: String, source: String, options: JSONObject, handler: String): JSONObject {
        if (jar.csrf() == null) get("$BASE/", mapOf("Accept" to "text/html")).close()
        val token = jar.csrf() ?: error("Pinterest memblokir sesi, coba ganti jaringan")
        val data = enc(JSONObject().put("options", options).put("context", JSONObject()).toString())
        return get(
            "$BASE/resource/$name/get/?source_url=${enc(source)}&data=$data",
            mapOf("Accept" to "application/json", "X-CSRFToken" to token, "X-Requested-With" to "XMLHttpRequest",
                "X-Pinterest-PWS-Handler" to handler, "Referer" to BASE + source),
        ).use { res ->
            if (!res.isSuccessful) error("Pinterest: HTTP ${res.code}")
            val rr = JSONObject(res.body!!.string()).getJSONObject("resource_response")
            if (rr.optString("status") != "success") error(rr.optString("message", "Permintaan gagal"))
            rr
        }
    }

    /** MP4 terbaik di mana pun letaknya (videos atau story_pin_data); HLS sebagai cadangan. */
    private fun findVideo(node: Any?, out: MutableList<Pair<String, Int>>) {
        when (node) {
            is JSONObject -> {
                val u = node.optString("url")
                if (u.contains(".mp4") || u.contains(".m3u8")) out += u to (node.optInt("width") + if (u.contains(".mp4")) 100000 else 0)
                node.keys().forEach { findVideo(node.opt(it), out) }
            }
            is JSONArray -> for (i in 0 until node.length()) findVideo(node.opt(i), out)
        }
    }

    private fun text(o: JSONObject, key: String) = if (o.isNull(key)) "" else o.optString(key).trim()

    private fun pin(o: JSONObject): Pin? {
        val images = o.optJSONObject("images") ?: return null
        val img = images.optJSONObject("orig") ?: images.optJSONObject("736x") ?: images.optJSONObject("474x") ?: return null
        val found = mutableListOf<Pair<String, Int>>()
        findVideo(o.opt("videos"), found)
        findVideo(o.opt("story_pin_data"), found)
        val w = img.optInt("width", 3)
        val h = img.optInt("height", 4).coerceAtLeast(1)
        return Pin(o.getString("id"), text(o, "title").ifEmpty { text(o, "grid_title") }, img.getString("url"),
            (w.toFloat() / h).coerceIn(0.5f, 1.8f), found.maxByOrNull { it.second }?.first ?: "",
            o.optJSONObject("pinner")?.optString("username") ?: "")
    }

    suspend fun search(query: String, videos: Boolean, bookmark: String): Page = withContext(Dispatchers.IO) {
        val scope = if (videos) "videos" else "pins"
        val options = JSONObject().put("query", query).put("scope", scope).put("page_size", 25).put("redux_normalize_feed", true)
            .put("bookmarks", JSONArray().apply { if (bookmark.isNotEmpty()) put(bookmark) })
        val rr = resource("BaseSearchResource", "/search/$scope/?q=${enc(query)}", options, "www/search/[scope].js")
        val list = rr.getJSONObject("data").optJSONArray("results") ?: JSONArray()
        val pins = (0 until list.length()).mapNotNull { list.optJSONObject(it) }.filter { it.optString("type") == "pin" }.mapNotNull { pin(it) }
        val next = rr.optString("bookmark")
        Page(pins, if (next.startsWith("-end-")) "" else next)
    }

    /** Rekomendasi saat mengetik: dari Pinterest, cadangan dari Google. */
    suspend fun suggest(term: String): List<String> = withContext(Dispatchers.IO) {
        val pinterest = runCatching {
            val options = JSONObject().put("term", term).put("pin_scope", "pins")
            val items = resource("AdvancedTypeaheadResource", "/", options, "www/index.js").getJSONObject("data").getJSONArray("items")
            (0 until items.length()).map { items.getJSONObject(it).let { o -> o.optString("query").ifEmpty { o.optString("label") } } }.filter { it.isNotEmpty() }
        }.getOrDefault(emptyList())
        pinterest.ifEmpty {
            runCatching {
                get("https://suggestqueries.google.com/complete/search?client=firefox&hl=id&q=${enc(term)}").use {
                    val list = JSONArray(it.body!!.string()).getJSONArray(1)
                    List(list.length()) { i -> list.getString(i) }
                }
            }.getOrDefault(emptyList())
        }.take(8)
    }

    suspend fun detail(input: String): Pin = withContext(Dispatchers.IO) {
        var s = input.trim()
        Regex("https?://pin\\.it/\\S+").find(s)?.let { m -> get(m.value).use { s = it.request.url.toString() } }
        val id = Regex("(?:pin/(?:[^/?#]*--)?|^)(\\d{10,})").find(s)?.groupValues?.get(1) ?: error("Link pin tidak dikenali")
        val rr = resource("PinResource", "/pin/$id/", JSONObject().put("id", id).put("field_set_key", "detailed"), "www/pin/[id].js")
        pin(rr.getJSONObject("data")) ?: error("Pin tidak ditemukan")
    }
}
