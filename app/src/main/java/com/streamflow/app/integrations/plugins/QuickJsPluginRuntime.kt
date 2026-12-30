package com.streamflow.app.integrations.plugins

import android.util.Log
import com.dokar.quickjs.binding.define
import com.dokar.quickjs.binding.function
import com.dokar.quickjs.quickJs
import com.streamflow.app.integrations.scrapers.ScrapeRequest
import com.streamflow.app.integrations.scrapers.ScraperHttp
import com.streamflow.app.integrations.scrapers.ScraperResult
import java.io.File
import java.io.InputStream
import java.net.URI
import java.net.URL
import java.security.MessageDigest
import java.util.Base64
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream
import java.util.zip.InflaterInputStream
import kotlinx.coroutines.CancellationException
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.select.Elements

/**
 * QuickJS plugin runtime compatible with JavaScript scrapers (`getStreams`). See THIRD_PARTY_NOTICES.md.
 * Exposes a bounded `fetch` bridge, URL/TextEncoder/Base64 polyfills, a Jsoup-backed
 * `cheerio` subset, and console logging. Each plugin runs in its own QuickJS context with a
 * memory cap so 2 GB RAM TVs stay responsive.
 */
class QuickJsPluginRuntime(
    private val http: ScraperHttp = ScraperHttp.shared,
) : PluginRuntime {

    override val kind: PluginKind = PluginKind.QUICKJS

    private val syncClient: OkHttpClient = ScraperHttp.defaultClient()
        .newBuilder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .callTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val redirectlessClient: OkHttpClient by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        syncClient.newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }

    private val polyfillSource: String by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        loadPolyfill()
    }

    private val executionGate = PluginExecutionGate()

    override suspend fun execute(
        descriptor: PluginDescriptor,
        file: File,
        request: ScrapeRequest,
    ): List<ScraperResult> {
        if (!file.exists()) return emptyList()
        val code = runCatching { file.readText() }.getOrNull()?.takeIf { it.isNotBlank() } ?: return emptyList()
        val resultJson = executionGate.run(descriptor.id, PLUGIN_TIMEOUT_MS) {
            kotlinx.coroutines.runBlocking { runRusty(descriptor, code, request) }
        }
        return PluginResultParser.parse(resultJson, descriptor.name)
    }

    private suspend fun runRusty(descriptor: PluginDescriptor, code: String, request: ScrapeRequest): String {
        var resultJson = "[]"
        val documentCache = ConcurrentHashMap<String, org.jsoup.nodes.Document>()
        val elementCache = ConcurrentHashMap<String, Element>()
        val loadedDocIds = java.util.Collections.synchronizedList(mutableListOf<String>())
        val containsRegex = Regex(""":contains\(\s*["']([^"']+)["']\s*\)""")
        try {
            quickJs {
                memoryLimit = MEMORY_LIMIT_BYTES
                maxStackSize = MAX_STACK_BYTES

                define("console") {
                    fun log(level: String, args: Array<Any?>) {
                        val message = args.joinToString(" ") { it?.toString() ?: "null" }
                        runCatching {
                            when (level) {
                                "error" -> Log.e(TAG, "[${descriptor.name}] $message")
                                "warn" -> Log.w(TAG, "[${descriptor.name}] $message")
                                "debug" -> Log.d(TAG, "[${descriptor.name}] $message")
                                else -> Log.i(TAG, "[${descriptor.name}] $message")
                            }
                        }.onFailure {
                            println("[$level][${descriptor.name}] $message")
                        }
                    }
                    function("log") { args -> log("info", args); null }
                    function("info") { args -> log("info", args); null }
                    function("warn") { args -> log("warn", args); null }
                    function("error") { args -> log("error", args); null }
                    function("debug") { args -> log("debug", args); null }
                }

                function("__native_fetch") { args ->
                    val url = args.getOrNull(0)?.toString().orEmpty()
                    val method = args.getOrNull(1)?.toString() ?: "GET"
                    val headersJson = args.getOrNull(2)?.toString() ?: "{}"
                    val bodyKind = args.getOrNull(3)?.toString() ?: "none"
                    val body = args.getOrNull(4)?.toString().orEmpty()
                    val followRedirects = args.getOrNull(5)?.toString()?.let {
                        !it.equals("false", ignoreCase = true)
                    } ?: true
                    try {
                        nativeFetch(url, method, headersJson, bodyKind, body, followRedirects)
                    } catch (t: Throwable) {
                        // Let a timed-out worker unwind instead of swallowing the interrupt.
                        if (Thread.currentThread().isInterrupted) throw t
                        Log.w(TAG, "Fetch bridge error for $method $url: ${t.message}")
                        errorJson(url, t.message ?: "Fetch failed")
                    }
                }

                function("__parse_url") { args -> parseUrl(args.getOrNull(0)?.toString().orEmpty()) }

                function("__cheerio_load") { args ->
                    val html = args.getOrNull(0)?.toString().orEmpty()
                    val doc = Jsoup.parse(html)
                    val docId = UUID.randomUUID().toString()
                    documentCache[docId] = doc
                    loadedDocIds.add(docId)
                    while (loadedDocIds.size > MAX_CACHED_DOCUMENTS) {
                        val evicted = runCatching { loadedDocIds.removeAt(0) }.getOrNull() ?: break
                        documentCache.remove(evicted)
                        elementCache.keys.removeAll { it.startsWith("$evicted:") }
                    }
                    docId
                }

                function("__cheerio_select") { args ->
                    val docId = args.getOrNull(0)?.toString().orEmpty()
                    var selector = args.getOrNull(1)?.toString().orEmpty()
                    val doc = documentCache[docId] ?: return@function "[]"
                    try {
                        selector = selector.replace(containsRegex, ":contains($1)")
                        val elements = if (selector.isBlank()) Elements() else doc.select(selector)
                        elementIds(elements, "$docId:sel", elementCache)
                    } catch (_: Exception) {
                        "[]"
                    }
                }

                function("__cheerio_find") { args ->
                    val docId = args.getOrNull(0)?.toString().orEmpty()
                    val elementId = args.getOrNull(1)?.toString().orEmpty()
                    var selector = args.getOrNull(2)?.toString().orEmpty()
                    val element = elementCache[elementId] ?: return@function "[]"
                    try {
                        selector = selector.replace(containsRegex, ":contains($1)")
                        val elements = if (selector.isBlank()) Elements() else element.select(selector)
                        elementIds(elements, "$docId:find", elementCache)
                    } catch (_: Exception) {
                        "[]"
                    }
                }

                function("__cheerio_text") { args ->
                    val idsCsv = args.getOrNull(1)?.toString().orEmpty()
                    idsCsv.split(',').mapNotNull { elementCache[it]?.text() }.joinToString(" ")
                }

                function("__cheerio_html") { args ->
                    val docId = args.getOrNull(0)?.toString().orEmpty()
                    val elementId = args.getOrNull(1)?.toString().orEmpty()
                    if (elementId.isEmpty()) documentCache[docId]?.html().orEmpty()
                    else elementCache[elementId]?.outerHtml().orEmpty()
                }

                function("__cheerio_inner_html") { args ->
                    val elementId = args.getOrNull(1)?.toString().orEmpty()
                    elementCache[elementId]?.html().orEmpty()
                }

                function("__cheerio_attr") { args ->
                    val elementId = args.getOrNull(1)?.toString().orEmpty()
                    val attrName = args.getOrNull(2)?.toString().orEmpty()
                    val value = elementCache[elementId]?.attr(attrName)
                    if (value.isNullOrEmpty()) "__UNDEFINED__" else value
                }

                function("__cheerio_next") { args ->
                    val docId = args.getOrNull(0)?.toString().orEmpty()
                    val elementId = args.getOrNull(1)?.toString().orEmpty()
                    val el = elementCache[elementId] ?: return@function "__NONE__"
                    val next = el.nextElementSibling() ?: return@function "__NONE__"
                    val nextId = "$docId:next:${next.hashCode()}"
                    elementCache[nextId] = next
                    nextId
                }

                function("__cheerio_prev") { args ->
                    val docId = args.getOrNull(0)?.toString().orEmpty()
                    val elementId = args.getOrNull(1)?.toString().orEmpty()
                    val el = elementCache[elementId] ?: return@function "__NONE__"
                    val prev = el.previousElementSibling() ?: return@function "__NONE__"
                    val prevId = "$docId:prev:${prev.hashCode()}"
                    elementCache[prevId] = prev
                    prevId
                }

                function("__native_hash") { args ->
                    val alg = args.getOrNull(0)?.toString()?.lowercase() ?: "none"
                    val value = args.getOrNull(1)?.toString().orEmpty()
                    val format = args.getOrNull(2)?.toString()?.lowercase() ?: "hex"
                    nativeHash(alg, value, format)
                }

                function("__capture_result") { args ->
                    resultJson = args.getOrNull(0)?.toString() ?: "[]"
                    null
                }

                function("__get_scraper_id") { descriptor.id }
                function("__get_scraper_settings") { "{}" }
                function("__get_tmdb_api_key") { "" }
                function("__get_call_args") {
                    JSONObject()
                        .put("tmdbId", request.tmdbId)
                        .put("mediaType", request.mediaType)
                        .put("season", if (request.isMovie) JSONObject.NULL else request.season)
                        .put("episode", if (request.isMovie) JSONObject.NULL else request.episode)
                        .toString()
                }

                evaluate<Any?>(polyfillSource)

                val wrapped = buildString {
                    append("var module = { exports: {} };\nvar exports = module.exports;\n")
                    append("(function() {\n")
                    append(code)
                    append("\nif (typeof getStreams === 'function' && module.exports && !module.exports.getStreams) { module.exports.getStreams = getStreams; }\n")
                    append("})();\n")
                }
                evaluate<Any?>(wrapped)
                evaluate<Any?>(CALL_SCRIPT)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.w(TAG, "QuickJS execution failed for ${descriptor.name}: ${t.message}")
            throw IllegalStateException("QuickJS error: ${t.message ?: t.javaClass.simpleName}", t)
        }
        return resultJson
    }

    private fun elementIds(elements: Elements, prefix: String, cache: ConcurrentHashMap<String, Element>): String {
        val ids = ArrayList<String>(elements.size)
        for ((index, el) in elements.withIndex()) {
            val id = "$prefix:$index:${el.hashCode()}"
            cache[id] = el
            ids += id
        }
        return JSONArray(ids).toString()
    }

    private fun nativeFetch(
        url: String,
        method: String,
        headersJson: String,
        bodyKind: String,
        body: String,
        followRedirects: Boolean,
    ): String {
        val requestBytes = when (bodyKind) {
            "base64" -> runCatching { Base64.getDecoder().decode(normalizeBase64(body)) }.getOrDefault(ByteArray(0))
            "text" -> body.toByteArray(Charsets.UTF_8)
            else -> ByteArray(0)
        }
        val headers = LinkedHashMap<String, String>()
        runCatching {
            val obj = JSONObject(headersJson)
            val keys = obj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val value = obj.optString(key)
                if (key.isNotBlank() && !key.equals("Accept-Encoding", ignoreCase = true)) {
                    headers[key] = value
                    if (key.equals("Content-Type", ignoreCase = true)) headers["Content-Type"] = value
                }
            }
        }
        if (headers.keys.none { it.equals("User-Agent", ignoreCase = true) }) {
            headers["User-Agent"] = DEFAULT_UA
        }
        val contentType = headers.entries.firstOrNull { it.key.equals("Content-Type", ignoreCase = true) }?.value
        val builder = Request.Builder().url(url)
        headers.forEach { (key, value) -> builder.header(key, value) }
        when (method.uppercase()) {
            "POST" -> builder.post(requestBytes.toRequestBody((contentType ?: "application/x-www-form-urlencoded").toMediaTypeOrNull()))
            "PUT" -> builder.put(requestBytes.toRequestBody((contentType ?: "application/json").toMediaTypeOrNull()))
            "PATCH" -> builder.patch(requestBytes.toRequestBody((contentType ?: "application/json").toMediaTypeOrNull()))
            "DELETE" -> if (bodyKind == "none") builder.delete()
            else builder.delete(requestBytes.toRequestBody((contentType ?: "application/json").toMediaTypeOrNull()))
            else -> builder.get()
        }
        val client: OkHttpClient = if (followRedirects) syncClient else redirectlessClient
        val call: Call = client.newCall(builder.build())
        try {
            call.execute().use { response ->
                val encoding = response.header("Content-Encoding")?.lowercase()?.trim()
                val rawStream: InputStream = response.body.byteStream()
                val bytes = try {
                    val stream: InputStream = when (encoding) {
                        "gzip" -> GZIPInputStream(rawStream)
                        "deflate" -> InflaterInputStream(rawStream)
                        else -> rawStream
                    }
                    stream.use { readAtMost(it, MAX_FETCH_BYTES) }
                } catch (e: Exception) {
                    if (Thread.currentThread().isInterrupted) throw InterruptedException("Plugin worker interrupted")
                    ByteArray(0)
                }
                val charset = runCatching { response.body.contentType()?.charset(Charsets.UTF_8) }.getOrNull() ?: Charsets.UTF_8
                val text = runCatching { String(bytes, charset) }.getOrElse { String(bytes, Charsets.UTF_8) }
                val responseHeaders = JSONObject()
                response.headers.forEach { (name, value) ->
                    val key = name.lowercase()
                    if (!responseHeaders.has(key)) responseHeaders.put(key, value)
                }
                return JSONObject()
                    .put("ok", response.isSuccessful)
                    .put("status", response.code)
                    .put("statusText", response.message)
                    .put("url", response.request.url.toString())
                    .put("body", text)
                    .put("bodyBase64", Base64.getEncoder().encodeToString(bytes))
                    .put("headers", responseHeaders)
                    .put("truncated", bytes.size >= MAX_FETCH_BYTES)
                    .toString()
            }
        } finally {
            runCatching { call.cancel() }
        }
    }

    private fun errorJson(url: String, message: String): String =
        JSONObject()
            .put("ok", false)
            .put("status", 0)
            .put("statusText", message)
            .put("url", url)
            .put("body", "")
            .put("bodyBase64", "")
            .put("headers", JSONObject())
            .toString()

    private fun readAtMost(stream: InputStream, maxBytes: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0
        while (total < maxBytes) {
            val read = stream.read(buffer, 0, minOf(buffer.size, maxBytes - total))
            if (read < 0) break
            out.write(buffer, 0, read)
            total += read
        }
        return out.toByteArray()
    }

    private fun parseUrl(urlString: String): String {
        val fallback = JSONObject()
            .put("protocol", "")
            .put("host", "")
            .put("hostname", "")
            .put("port", "")
            .put("pathname", "/")
            .put("search", "")
            .put("hash", "")
        return try {
            val url = URL(urlString)
            JSONObject()
                .put("protocol", "${url.protocol}:")
                .put("host", if (url.port > 0) "${url.host}:${url.port}" else url.host)
                .put("hostname", url.host)
                .put("port", if (url.port > 0) url.port.toString() else "")
                .put("pathname", url.path?.ifEmpty { "/" } ?: "/")
                .put("search", if (url.query != null) "?${url.query}" else "")
                .put("hash", if (url.ref != null) "#${url.ref}" else "")
                .toString()
        } catch (_: Exception) {
            runCatching { URI(urlString) }.getOrNull()?.let { uri ->
                JSONObject()
                    .put("protocol", uri.scheme?.let { "$it:" } ?: "")
                    .put("host", uri.authority ?: "")
                    .put("hostname", uri.host ?: "")
                    .put("port", if (uri.port > 0) uri.port.toString() else "")
                    .put("pathname", uri.path?.ifEmpty { "/" } ?: "/")
                    .put("search", uri.query?.let { "?$it" } ?: "")
                    .put("hash", uri.fragment?.let { "#$it" } ?: "")
                    .toString()
            } ?: fallback.toString()
        }
    }

    private fun nativeHash(alg: String, value: String, format: String): String {
        if (alg == "none") {
            if (format == "base64") return Base64.getEncoder().encodeToString(value.toByteArray(Charsets.UTF_8))
            return value
        }
        val digestName = when (alg) {
            "md5" -> "MD5"
            "sha1" -> "SHA-1"
            "sha256" -> "SHA-256"
            "sha512" -> "SHA-512"
            else -> return ""
        }
        val bytes = MessageDigest.getInstance(digestName).digest(value.toByteArray(Charsets.UTF_8))
        return if (format == "base64") {
            Base64.getEncoder().encodeToString(bytes)
        } else {
            bytes.joinToString("") { "%02x".format(it) }
        }
    }

    private fun normalizeBase64(input: String): String {
        var s = input.trim().replace("\n", "").replace("\r", "").replace(" ", "")
        s = s.replace('-', '+').replace('_', '/')
        val mod = s.length % 4
        if (mod != 0) s += "=".repeat(4 - mod)
        return s
    }

    private fun loadPolyfill(): String {
        val stream = javaClass.classLoader?.getResourceAsStream("plugins/polyfill.js")
        if (stream != null) return stream.use { it.readBytes().toString(Charsets.UTF_8) }
        // Fallback keeps the runtime functional if resources are stripped by an aggressive shrinker.
        return "if (typeof globalThis.atob === 'undefined') { globalThis.atob = function (s) { return ''; }; }"
    }

    private companion object {
        const val TAG = "QuickJsPlugin"
        // Stay below PluginManager's 35s provider budget and surface a typed timeout to the resolver.
        const val PLUGIN_TIMEOUT_MS = 30_000L
        const val MAX_FETCH_BYTES = 1_000_000
        const val MAX_CACHED_DOCUMENTS = 8
        const val MEMORY_LIMIT_BYTES = 64L * 1024L * 1024L
        const val MAX_STACK_BYTES = 1024L * 1024L
        const val DEFAULT_UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36"

        val CALL_SCRIPT = """
            (async function () {
                try {
                    var getStreamsFn = (module.exports && module.exports.getStreams) || globalThis.getStreams;
                    if (!getStreamsFn) {
                        console.error('getStreams function not found on module.exports or globalThis');
                        __capture_result(JSON.stringify([]));
                        return;
                    }
                    var args = JSON.parse(__get_call_args());
                    var result = await getStreamsFn(args.tmdbId, args.mediaType, args.season, args.episode);
                    __capture_result(JSON.stringify(result || []));
                } catch (e) {
                    console.error('getStreams error: ' + (e && e.message ? e.message : e));
                    __capture_result(JSON.stringify([]));
                }
            })();
        """.trimIndent()
    }
}
