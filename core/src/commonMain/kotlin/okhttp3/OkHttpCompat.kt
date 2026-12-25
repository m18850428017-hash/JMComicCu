@file:Suppress("unused")

package okhttp3

import com.jmcomiccu.platform.platformCurrentTimeMillis
import com.jmcomiccu.platform.platformNanoTime

import com.jmcomiccu.platform.AtomicBoolean
import com.jmcomiccu.platform.AtomicLong
import com.jmcomiccu.platform.IOException
import com.jmcomiccu.platform.SocketTimeoutException
import com.jmcomiccu.platform.TimeUnit
import com.jmcomiccu.platform.UnknownHostException
import io.kazusa.jmcomic.core.platform.HttpEngineConfig
import io.kazusa.jmcomic.core.platform.createPlatformHttpClient
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readReason
import io.ktor.websocket.readText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext

// ---------------------------------------------------------------------------
// TimeUnit / MediaType / RequestBody
// ---------------------------------------------------------------------------

class MediaType private constructor(val value: String) {
    override fun toString(): String = value
    companion object {
        fun parse(value: String): MediaType? = value.trim().takeIf { it.contains('/') }?.let { MediaType(it) }
        fun String.toMediaType(): MediaType = parse(this) ?: parse("application/octet-stream")!!
    }
}

abstract class RequestBody {
    abstract fun contentType(): MediaType?
    abstract fun bytes(): ByteArray

    companion object {
        fun ByteArray.toRequestBody(contentType: MediaType? = null): RequestBody =
            object : RequestBody() {
                override fun contentType(): MediaType? = contentType
                override fun bytes(): ByteArray = this@toRequestBody
            }

        fun String.toRequestBody(contentType: MediaType? = null): RequestBody =
            encodeToByteArray().toRequestBody(contentType)
    }
}

class FormBody private constructor(private val values: List<Pair<String, String>>) : RequestBody() {
    override fun contentType(): MediaType = MediaType.parse("application/x-www-form-urlencoded")!!
    override fun bytes(): ByteArray =
        values.joinToString("&") { (k, v) -> "${percentEncode(k)}=${percentEncode(v)}" }.encodeToByteArray()

    class Builder {
        private val values = mutableListOf<Pair<String, String>>()
        fun add(name: String, value: String): Builder = apply { values += name to value }
        fun build(): FormBody = FormBody(values)
    }
}

// ---------------------------------------------------------------------------
// HttpUrl
// ---------------------------------------------------------------------------

class HttpUrl internal constructor(
    val scheme: String,
    val host: String,
    val port: Int,
    val encodedPath: String,
    val encodedQuery: String?,
    val fragment: String?,
) {
    val isHttps: Boolean get() = scheme.equals("https", ignoreCase = true)

    val query: String? get() = encodedQuery

    val pathSegments: List<String>
        get() = encodedPath.split('/').drop(1).map { percentDecode(it) }

    override fun toString(): String = buildString {
        append(scheme).append("://").append(host)
        if (!(scheme == "https" && port == 443) && !(scheme == "http" && port == 80)) {
            append(':').append(port)
        }
        append(encodedPath)
        encodedQuery?.let { append('?').append(it) }
        fragment?.let { append('#').append(it) }
    }

    override fun equals(other: Any?): Boolean = other is HttpUrl && other.toString() == toString()
    override fun hashCode(): Int = toString().hashCode()

    fun newBuilder(): Builder = Builder(this)

    class Builder internal constructor(url: HttpUrl) {
        private var scheme: String = url.scheme
        private var host: String = url.host
        private var port: Int = url.port
        private var encodedPath: String = url.encodedPath
        private var encodedQuery: String? = url.encodedQuery
        private var fragment: String? = url.fragment

        fun scheme(scheme: String): Builder = apply { this.scheme = scheme }
        fun host(host: String): Builder = apply { this.host = host }
        fun port(port: Int): Builder = apply { this.port = port }
        fun encodedPath(encodedPath: String): Builder = apply {
            val normalized = if (encodedPath.startsWith("/")) encodedPath else "/$encodedPath"
            this.encodedPath = normalized.ifEmpty { "/" }
        }
        fun query(query: String?): Builder = apply { this.encodedQuery = query }
        fun fragment(fragment: String?): Builder = apply { this.fragment = fragment }

        fun addPathSegment(segment: String): Builder = apply {
            val current = encodedPath.trimEnd('/')
            encodedPath = current + "/" + percentEncode(segment)
        }

        fun setPathSegment(index: Int, segment: String): Builder = apply {
            val segments = encodedPath.split('/').drop(1).toMutableList()
            if (index in segments.indices) {
                segments[index] = percentEncode(segment)
                encodedPath = "/" + segments.joinToString("/")
            }
        }

        fun addQueryParameter(name: String, value: String?): Builder = apply {
            val pair = if (value == null) percentEncode(name) else "${percentEncode(name)}=${percentEncode(value)}"
            encodedQuery = if (encodedQuery.isNullOrEmpty()) pair else "$encodedQuery&$pair"
        }

        fun setQueryParameter(name: String, value: String?): Builder = apply {
            val kept = encodedQuery.orEmpty().split('&').filter { it.isNotEmpty() && percentDecode(it.substringBefore('=')) != name }
            val pair = if (value == null) percentEncode(name) else "${percentEncode(name)}=${percentEncode(value)}"
            encodedQuery = (kept + pair).joinToString("&").ifEmpty { null }
        }

        fun build(): HttpUrl {
            val defaultPort = if (scheme == "https") 443 else 80
            return HttpUrl(scheme, host, if (port <= 0) defaultPort else port, encodedPath.ifEmpty { "/" }, encodedQuery, fragment)
        }
    }

    companion object {
        fun parse(raw: String): HttpUrl? {
            val trimmed = raw.trim()
            val schemeIndex = trimmed.indexOf("://")
            if (schemeIndex <= 0) return null
            val scheme = trimmed.substring(0, schemeIndex).lowercase()
            if (scheme != "http" && scheme != "https") return null
            var rest = trimmed.substring(schemeIndex + 3)
            var fragment: String? = null
            val hash = rest.indexOf('#')
            if (hash >= 0) {
                fragment = rest.substring(hash + 1)
                rest = rest.substring(0, hash)
            }
            var encodedQuery: String? = null
            val question = rest.indexOf('?')
            if (question >= 0) {
                encodedQuery = rest.substring(question + 1)
                rest = rest.substring(0, question)
            }
            val slash = rest.indexOf('/')
            val authority = if (slash >= 0) rest.substring(0, slash) else rest
            var path = if (slash >= 0) rest.substring(slash) else "/"
            if (path.isEmpty()) path = "/"
            if (authority.isEmpty()) return null
            var hostPort = authority.substringAfterLast('@')
            var port = if (scheme == "https") 443 else 80
            var host = hostPort
            if (hostPort.startsWith("[")) {
                val end = hostPort.indexOf(']')
                if (end < 0) return null
                host = hostPort.substring(0, end + 1)
                val after = hostPort.substring(end + 1)
                if (after.startsWith(":") && after.length > 1) port = after.substring(1).toIntOrNull() ?: return null
            } else {
                val colon = hostPort.lastIndexOf(':')
                if (colon > 0) {
                    host = hostPort.substring(0, colon)
                    port = hostPort.substring(colon + 1).toIntOrNull() ?: return null
                }
            }
            if (host.isBlank()) return null
            return HttpUrl(scheme, host, port, path, encodedQuery, fragment)
        }

        fun String.toHttpUrlOrNull(): HttpUrl? = parse(this)
    }
}

private fun percentEncode(value: String): String {
    val bytes = value.encodeToByteArray()
    val out = StringBuilder(bytes.size * 3)
    for (b in bytes) {
        val c = b.toInt() and 0xFF
        if ((c in 'a'.code..'z'.code) || (c in 'A'.code..'Z'.code) || (c in '0'.code..'9'.code) ||
            c == '-'.code || c == '.'.code || c == '_'.code || c == '~'.code
        ) {
            out.append(c.toChar())
        } else {
            out.append('%')
            out.append("0123456789ABCDEF"[c ushr 4])
            out.append("0123456789ABCDEF"[c and 0x0F])
        }
    }
    return out.toString()
}

private fun percentDecode(value: String): String {
    if ('%' !in value && '+' !in value) return value
    val out = StringBuilder(value.length)
    var i = 0
    while (i < value.length) {
        val c = value[i]
        if (c == '%' && i + 2 < value.length) {
            val hex = value.substring(i + 1, i + 3).toIntOrNull(16)
            if (hex != null) {
                out.append(hex.toChar())
                i += 3
                continue
            }
        }
        if (c == '+') out.append(' ') else out.append(c)
        i++
    }
    return out.toString()
}

// ---------------------------------------------------------------------------
// Cookies
// ---------------------------------------------------------------------------

class Cookie private constructor(
    val name: String,
    val value: String,
    val expiresAt: Long,
    val domain: String,
    val path: String,
    val secure: Boolean,
    val httpOnly: Boolean,
    val hostOnly: Boolean,
) {
    fun matches(url: HttpUrl): Boolean {
        if (secure && !url.isHttps) return false
        if (!domainMatches(url.host)) return false
        if (!pathMatches(url.encodedPath)) return false
        return true
    }

    private fun domainMatches(host: String): Boolean {
        val candidate = host.lowercase()
        val d = domain.lowercase().trimStart('.')
        return if (hostOnly) candidate == d else candidate == d || candidate.endsWith(".$d")
    }

    private fun pathMatches(urlPath: String): Boolean {
        if (path.isEmpty() || path == "/") return true
        if (urlPath == path) return true
        if (urlPath.startsWith(path)) {
            return path.endsWith("/") || urlPath.getOrNull(path.length) == '/'
        }
        return false
    }

    class Builder {
        private var name: String = ""
        private var value: String = ""
        private var expiresAt: Long = Long.MAX_VALUE
        private var domain: String = ""
        private var path: String = "/"
        private var secure: Boolean = false
        private var httpOnly: Boolean = false
        private var hostOnly: Boolean = false

        fun name(name: String): Builder = apply { this.name = name }
        fun value(value: String): Builder = apply { this.value = value }
        fun expiresAt(expiresAt: Long): Builder = apply { this.expiresAt = expiresAt }
        fun domain(domain: String): Builder = apply { this.domain = domain; this.hostOnly = false }
        fun hostOnlyDomain(domain: String): Builder = apply { this.domain = domain; this.hostOnly = true }
        fun path(path: String): Builder = apply { this.path = path }
        fun secure(): Builder = apply { this.secure = true }
        fun httpOnly(): Builder = apply { this.httpOnly = true }
        fun build(): Cookie = Cookie(name, value, expiresAt, domain, path, secure, httpOnly, hostOnly)
    }
}

interface CookieJar {
    fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>)
    fun loadForRequest(url: HttpUrl): List<Cookie>

    companion object {
        val NO_COOKIES: CookieJar = object : CookieJar {
            override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) = Unit
            override fun loadForRequest(url: HttpUrl): List<Cookie> = emptyList()
        }
    }
}

// ---------------------------------------------------------------------------
// Request / Response
// ---------------------------------------------------------------------------

class Request private constructor(
    val url: HttpUrl,
    val method: String,
    private val headerList: List<Pair<String, String>>,
    val body: RequestBody?,
) {
    val headers: List<Pair<String, String>> get() = headerList

    fun header(name: String): String? =
        headerList.lastOrNull { it.first.equals(name, ignoreCase = true) }?.second

    fun newBuilder(): Builder = Builder(this)

    class Builder constructor(request: Request? = null) {
        private var url: HttpUrl? = request?.url
        private var method: String = request?.method ?: "GET"
        private val headers = mutableListOf<Pair<String, String>>()
        private var body: RequestBody? = request?.body

        init {
            request?.headers?.let { headers += it }
        }

        fun url(url: HttpUrl): Builder = apply { this.url = url }
        fun url(url: String): Builder = apply {
            this.url = HttpUrl.parse(url) ?: throw IllegalArgumentException("Invalid URL: $url")
        }
        fun header(name: String, value: String?): Builder = apply {
            headers.removeAll { it.first.equals(name, ignoreCase = true) }
            if (value != null) headers += name to value
        }
        fun addHeader(name: String, value: String): Builder = apply { headers += name to value }
        fun get(): Builder = apply { method = "GET"; body = null }
        fun post(body: RequestBody): Builder = apply { method = "POST"; this.body = body }
        fun method(method: String, body: RequestBody?): Builder = apply { this.method = method; this.body = body }
        fun build(): Request = Request(
            url = url ?: throw IllegalStateException("Request URL is missing"),
            method = method,
            headerList = headers.toList(),
            body = body,
        )
    }
}

class ResponseBody internal constructor(
    private val content: ByteArray,
    private val mediaType: MediaType?,
    private val length: Long,
) {
    fun bytes(): ByteArray = content
    fun string(): String = content.decodeToString()
    fun contentType(): MediaType? = mediaType
    fun contentLength(): Long = length
    fun byteStream(): ByteArrayInputStream = ByteArrayInputStream(content)
    fun close() = Unit

    inline fun <R> use(block: (ResponseBody) -> R): R = try { block(this) } finally { close() }
}

class ByteArrayInputStream(private val content: ByteArray) {
    private var index = 0
    fun read(buffer: ByteArray): Int {
        if (index >= content.size) return -1
        val count = minOf(buffer.size, content.size - index)
        content.copyInto(buffer, 0, index, index + count)
        index += count
        return count
    }
    fun close() = Unit
    inline fun <R> use(block: (ByteArrayInputStream) -> R): R = try { block(this) } finally { close() }
}

class Response internal constructor(
    val request: Request,
    val code: Int,
    private val headerList: List<Pair<String, String>>,
    val body: ResponseBody,
    val message: String,
) {
    val isSuccessful: Boolean get() = code in 200..299
    val headers: List<Pair<String, String>> get() = headerList

    fun header(name: String): String? =
        headerList.lastOrNull { it.first.equals(name, ignoreCase = true) }?.second

    fun headers(name: String): List<String> =
        headerList.filter { it.first.equals(name, ignoreCase = true) }.map { it.second }

    fun close() = body.close()

    inline fun <R> use(block: (Response) -> R): R = try { block(this) } finally { close() }
}

// ---------------------------------------------------------------------------
// Interceptors / call
// ---------------------------------------------------------------------------

fun interface Interceptor {
    fun intercept(chain: Chain): Response

    interface Chain {
        fun request(): Request
        fun proceed(request: Request): Response
    }
}

class Dispatcher {
    var maxRequests: Int = 64
    var maxRequestsPerHost: Int = 5
}

interface Call {
    fun execute(): Response
    fun enqueue(responseCallback: Callback)
    fun cancel(): Boolean

    interface Factory {
        fun newCall(request: Request): Call
    }
}

interface Callback {
    fun onFailure(call: Call, e: IOException)
    fun onResponse(call: Call, response: Response)
}

class OkHttpClient private constructor(
    internal val connectTimeoutMillis: Long,
    internal val readTimeoutMillis: Long,
    internal val writeTimeoutMillis: Long,
    internal val callTimeoutMillis: Long,
    internal val followRedirects: Boolean,
    internal val followSslRedirects: Boolean,
    internal val retryOnConnectionFailure: Boolean,
    internal val cookieJar: CookieJar,
    internal val dispatcher: Dispatcher,
    internal val interceptors: List<Interceptor>,
) : Call.Factory {
    internal val ktor: HttpClient by lazy {
        createPlatformHttpClient(
            HttpEngineConfig(
                connectTimeoutMillis = connectTimeoutMillis,
                readTimeoutMillis = readTimeoutMillis,
                writeTimeoutMillis = writeTimeoutMillis,
                callTimeoutMillis = callTimeoutMillis.takeIf { it > 0 },
                followRedirects = followRedirects,
                followSslRedirects = followSslRedirects,
                retryOnConnectionFailure = retryOnConnectionFailure,
            )
        )
    }

    override fun newCall(request: Request): Call = CallImpl(this, request)

    fun newBuilder(): Builder = Builder(this)

    fun newWebSocket(request: Request, listener: WebSocketListener): WebSocket {
        val webSocket = WebSocketImpl(this, request, listener)
        webSocket.connect()
        return webSocket
    }

    class Builder constructor(base: OkHttpClient? = null) {
        private var connectTimeoutMillis = base?.connectTimeoutMillis ?: 10_000L
        private var readTimeoutMillis = base?.readTimeoutMillis ?: 10_000L
        private var writeTimeoutMillis = base?.writeTimeoutMillis ?: 10_000L
        private var callTimeoutMillis = base?.callTimeoutMillis ?: 0L
        private var followRedirects = base?.followRedirects ?: true
        private var followSslRedirects = base?.followSslRedirects ?: true
        private var retryOnConnectionFailure = base?.retryOnConnectionFailure ?: true
        private var cookieJar = base?.cookieJar ?: CookieJar.NO_COOKIES
        private var dispatcher = base?.dispatcher ?: Dispatcher()
        private val interceptors = base?.interceptors?.toMutableList() ?: mutableListOf()

        fun connectTimeout(timeout: Long, unit: TimeUnit): Builder = apply { connectTimeoutMillis = unit.toMillis(timeout) }
        fun readTimeout(timeout: Long, unit: TimeUnit): Builder = apply { readTimeoutMillis = unit.toMillis(timeout) }
        fun writeTimeout(timeout: Long, unit: TimeUnit): Builder = apply { writeTimeoutMillis = unit.toMillis(timeout) }
        fun callTimeout(timeout: Long, unit: TimeUnit): Builder = apply { callTimeoutMillis = unit.toMillis(timeout) }
        fun pingInterval(interval: Long, unit: TimeUnit): Builder = apply { }
        fun cookieJar(cookieJar: CookieJar): Builder = apply { this.cookieJar = cookieJar }
        fun retryOnConnectionFailure(retry: Boolean): Builder = apply { retryOnConnectionFailure = retry }
        fun followRedirects(follow: Boolean): Builder = apply { followRedirects = follow }
        fun followSslRedirects(follow: Boolean): Builder = apply { followSslRedirects = follow }
        fun dispatcher(dispatcher: Dispatcher): Builder = apply { this.dispatcher = dispatcher }
        fun addInterceptor(interceptor: Interceptor): Builder = apply { interceptors += interceptor }

        fun build(): OkHttpClient = OkHttpClient(
            connectTimeoutMillis = connectTimeoutMillis,
            readTimeoutMillis = readTimeoutMillis,
            writeTimeoutMillis = writeTimeoutMillis,
            callTimeoutMillis = callTimeoutMillis,
            followRedirects = followRedirects,
            followSslRedirects = followSslRedirects,
            retryOnConnectionFailure = retryOnConnectionFailure,
            cookieJar = cookieJar,
            dispatcher = dispatcher,
            interceptors = interceptors.toList(),
        )
    }
}

private class CallImpl(
    private val client: OkHttpClient,
    private val originalRequest: Request,
) : Call {
    private val callScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val cancelled = AtomicBoolean(false)
    private var activeJob: Job? = null

    override fun execute(): Response {
        if (cancelled.get()) throw IOException("Canceled")
        return try {
            runInterceptors(originalRequest, 0)
        } catch (cancelledError: CancellationException) {
            throw IOException("Canceled")
        } catch (error: Throwable) {
            throw mapNetworkException(error)
        }
    }

    override fun enqueue(responseCallback: Callback) {
        callScope.launch {
            try {
                val response = execute()
                responseCallback.onResponse(this@CallImpl, response)
            } catch (error: IOException) {
                responseCallback.onFailure(this@CallImpl, error)
            } catch (error: Throwable) {
                responseCallback.onFailure(this@CallImpl, mapNetworkException(error))
            }
        }
    }

    override fun cancel(): Boolean {
        if (cancelled.getAndSet(true)) return false
        activeJob?.cancel()
        callScope.cancel()
        return true
    }

    private fun runInterceptors(request: Request, index: Int): Response {
        if (index >= client.interceptors.size) return performNetworkBlocking(request)
        val chain = object : Interceptor.Chain {
            override fun request(): Request = request
            override fun proceed(request: Request): Response = runInterceptors(request, index + 1)
        }
        return client.interceptors[index].intercept(chain)
    }

    private fun performNetworkBlocking(request: Request): Response {
        if (cancelled.get()) throw IOException("Canceled")
        val job = Job(callScope.coroutineContext[Job])
        activeJob = job
        return try {
            runBlocking {
                withContext(job) {
                    performNetwork(client, request)
                }
            }
        } finally {
            if (activeJob === job) activeJob = null
        }
    }
}

private fun mapNetworkException(error: Throwable): IOException {
    if (error is IOException) return error
    if (error is CancellationException) return IOException("Canceled", error)
    val name = error::class.simpleName.orEmpty()
    val message = error.message ?: name
    val lower = message.lowercase()
    return when {
        name.contains("Timeout", ignoreCase = true) || lower.contains("timeout") || lower.contains("timed out") ->
            SocketTimeoutException(message, error)
        name.contains("UnknownHost", ignoreCase = true) || lower.contains("unknown host") || lower.contains("resolve") ->
            UnknownHostException(message, error)
        else -> IOException(message, error)
    }
}

private suspend fun performNetwork(client: OkHttpClient, request: Request): Response {
    val cookieJar = client.cookieJar
    val cookies = cookieJar.loadForRequest(request.url)
    val httpResponse: HttpResponse = try {
        client.ktor.request(request.url.toString()) {
            method = HttpMethod(request.method)
            request.headers.forEach { (name, value) ->
                if (!name.equals("Cookie", ignoreCase = true)) header(name, value)
            }
            if (cookies.isNotEmpty()) {
                header("Cookie", cookies.joinToString("; ") { "${it.name}=${it.value}" })
            }
            request.body?.let { body ->
                header(HttpHeaders.ContentType, body.contentType()?.toString() ?: "application/octet-stream")
                setBody(body.bytes())
            }
        }
    } catch (error: Throwable) {
        if (error is CancellationException) throw error
        throw mapNetworkException(error)
    }
    val bytes: ByteArray = try {
        httpResponse.body()
    } catch (error: Throwable) {
        if (error is CancellationException) throw error
        throw mapNetworkException(error)
    }
    val headers = mutableListOf<Pair<String, String>>()
    httpResponse.headers.entries().forEach { entry ->
        entry.value.forEach { value -> headers += entry.key to value }
    }
    val status = httpResponse.status.value
    val contentType = headers.lastOrNull { it.first.equals("Content-Type", ignoreCase = true) }?.second
    val length = headers.lastOrNull { it.first.equals("Content-Length", ignoreCase = true) }?.second?.toLongOrNull() ?: bytes.size.toLong()
    val response = Response(
        request = request,
        code = status,
        headerList = headers,
        body = ResponseBody(bytes, contentType?.let { MediaType.parse(it) }, length),
        message = httpResponse.status.description,
    )
    val setCookies = headers.filter { it.first.equals("Set-Cookie", ignoreCase = true) }.mapNotNull {
        parseSetCookie(request.url, it.second)
    }
    if (setCookies.isNotEmpty()) cookieJar.saveFromResponse(request.url, setCookies)
    return response
}

private fun parseSetCookie(url: HttpUrl, header: String): Cookie? {
    val parts = header.split(';').map { it.trim() }.filter { it.isNotEmpty() }
    if (parts.isEmpty()) return null
    val first = parts[0]
    val eq = first.indexOf('=')
    if (eq <= 0) return null
    val name = first.substring(0, eq).trim()
    val value = first.substring(eq + 1).trim()
    var domain: String? = null
    var path: String? = null
    var secure = false
    var httpOnly = false
    var expiresAt = Long.MAX_VALUE
    var hostOnly = true
    for (attr in parts.drop(1)) {
        val key = attr.substringBefore('=').trim().lowercase()
        val v = attr.substringAfter('=', "").trim()
        when (key) {
            "domain" -> if (v.isNotEmpty()) { domain = v.trimStart('.'); hostOnly = false }
            "path" -> if (v.isNotEmpty()) path = v
            "secure" -> secure = true
            "httponly" -> httpOnly = true
            "max-age" -> v.toLongOrNull()?.let { expiresAt = platformCurrentTimeMillis() + it * 1000L }
        }
    }
    val resolvedDomain = domain ?: url.host
    val resolvedPath = path ?: run {
        val idx = url.encodedPath.lastIndexOf('/')
        if (idx <= 0) "/" else url.encodedPath.substring(0, idx)
    }
    return Cookie.Builder()
        .name(name)
        .value(value)
        .domain(resolvedDomain)
        .apply { if (hostOnly) hostOnlyDomain(resolvedDomain) }
        .path(resolvedPath)
        .expiresAt(expiresAt)
        .apply { if (secure) secure() }
        .apply { if (httpOnly) httpOnly() }
        .build()
}

// ---------------------------------------------------------------------------
// WebSocket (for the "watch together" relay)
// ---------------------------------------------------------------------------

interface WebSocket {
    fun send(text: String): Boolean
    fun close(code: Int, reason: String?): Boolean
    fun cancel()
}

open class WebSocketListener {
    open fun onOpen(webSocket: WebSocket, response: Response?) {}
    open fun onMessage(webSocket: WebSocket, text: String) {}
    open fun onClosing(webSocket: WebSocket, code: Int, reason: String) {}
    open fun onClosed(webSocket: WebSocket, code: Int, reason: String) {}
    open fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {}
}

private class WebSocketImpl(
    private val client: OkHttpClient,
    private val request: Request,
    private val listener: WebSocketListener,
) : WebSocket {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val outgoing = Channel<String>(Channel.UNLIMITED)
    private val closed = AtomicBoolean(false)
    private var session: io.ktor.client.plugins.websocket.DefaultClientWebSocketSession? = null

    fun connect() {
        scope.launch {
            try {
                val socketUrl = request.url.toString()
                    .replaceFirst("https://", "wss://")
                    .replaceFirst("http://", "ws://")
                client.ktor.webSocket(
                    urlString = socketUrl,
                    request = {
                        request.headers.forEach { (name, value) -> header(name, value) }
                    },
                ) {
                    session = this
                    listener.onOpen(this@WebSocketImpl, null)
                    val reader = launch {
                        try {
                            for (frame in incoming) {
                                when (frame) {
                                    is Frame.Text -> listener.onMessage(this@WebSocketImpl, frame.readText())
                                    is Frame.Close -> {
                                        val closeReason = frame.readReason()
                                        val code = closeReason?.code?.toInt() ?: 1000
                                        val reason = closeReason?.message ?: ""
                                        listener.onClosing(this@WebSocketImpl, code, reason)
                                        listener.onClosed(this@WebSocketImpl, code, reason)
                                        close(CloseReason(CloseReason.Codes.NORMAL, ""))
                                    }
                                    else -> Unit
                                }
                            }
                        } catch (_: Throwable) {
                        }
                    }
                    val writer = launch {
                        while (true) {
                            val text = this@WebSocketImpl.outgoing.receiveCatching().getOrNull() ?: break
                            send(Frame.Text(text))
                        }
                    }
                    reader.join()
                    writer.cancel()
                }
                if (!closed.get()) listener.onClosed(this@WebSocketImpl, 1000, "")
            } catch (error: Throwable) {
                if (!closed.get()) listener.onFailure(this@WebSocketImpl, error, null)
            }
        }
    }

    override fun send(text: String): Boolean {
        if (closed.get()) return false
        return outgoing.trySend(text).isSuccess
    }

    override fun close(code: Int, reason: String?): Boolean {
        if (closed.getAndSet(true)) return false
        outgoing.close()
        val current = session
        if (current != null) {
            scope.launch {
                runCatching { current.close(CloseReason(code.toShort(), reason.orEmpty())) }
            }
        } else {
            scope.launch { scope.cancel() }
        }
        return true
    }

    override fun cancel() {
        closed.set(true)
        outgoing.close()
        scope.cancel()
    }
}
