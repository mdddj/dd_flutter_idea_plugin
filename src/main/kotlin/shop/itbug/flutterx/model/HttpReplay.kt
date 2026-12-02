package shop.itbug.flutterx.model

import com.intellij.util.io.HttpRequests
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.security.MessageDigest

/**
 * 重新发起一个已捕获请求得到的结果。
 */
data class HttpReplayResult(
    val url: String,
    val method: String,
    val statusCode: Int,
    val responseHeaders: Map<String, String>,
    val body: String,
    val durationMs: Long,
    val error: String? = null,
) {
    /** 响应体字符数,dev/prod 对比时可以先比这个。 */
    val bodyLength: Int get() = body.length

    /** 响应体的 SHA-256(hex),用于快速判断两次回放是否一致。 */
    val bodySha256: String get() = sha256Hex(body)

    /** 展示到编辑器里的可读文本。 */
    fun toDisplayText(): String = buildString {
        appendLine("$method $url")
        if (error != null) {
            appendLine("error: $error")
        } else {
            appendLine("status: $statusCode")
        }
        appendLine("elapsed: ${durationMs}ms")
        appendLine("bodyLength: $bodyLength")
        appendLine("bodySha256: $bodySha256")
        appendLine()
        appendLine("--- response headers ---")
        if (responseHeaders.isEmpty()) {
            appendLine("(none)")
        } else {
            responseHeaders.forEach { (key, value) -> appendLine("$key: $value") }
        }
        appendLine()
        appendLine("--- response body ---")
        append(body)
    }
}

private fun sha256Hex(text: String): String {
    val digest = MessageDigest.getInstance("SHA-256")
    return digest.digest(text.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
}

/**
 * 用 IDE 自带的 [HttpRequests] 重新发起一个捕获到的请求,
 * method、请求头和请求体默认沿用原请求,也可以按参数覆盖。
 *
 * 覆盖 url / host 是为了让同一个请求打到 dev、prod 等不同环境做对比。
 */
object HttpRequestReplay {

    /**
     * 这些头交给底层连接重新计算,避免 body 长度/编码错乱或重复压缩。
     */
    private val skippedHeaders = setOf(
        "host",
        "content-length",
        "transfer-encoding",
        "connection",
        "accept-encoding",
        "expect",
        "proxy-connection",
    )

    suspend fun replay(
        request: IRequest,
        url: String? = null,
        host: String? = null,
        method: String? = null,
        body: String? = null,
        extraHeaders: Map<String, String> = emptyMap(),
    ): HttpReplayResult = withContext(Dispatchers.IO) {
        val targetUrl = when {
            !url.isNullOrBlank() -> url.trim()
            !host.isNullOrBlank() -> replaceHost(request.requestUrl, host.trim())
            else -> request.requestUrl
        }
        val targetMethod = (method?.takeIf { it.isNotBlank() } ?: request.httpMethod ?: "GET").uppercase()
        val requestBody = body ?: request.httpRequestBody?.let { if (it is String) it else it.toString() }
        val bodyBytes = bodyToBytes(requestBody, targetMethod)
        val headers = (request.httpRequestHeaders + extraHeaders)
            .filterKeys { it.lowercase() !in skippedHeaders }
        val startedAt = System.currentTimeMillis()
        try {
            HttpRequests.request(targetUrl)
                .throwStatusCodeException(false)
                .isReadResponseOnError(true)
                .followRedirects(true)
                .connectTimeout(15_000)
                .readTimeout(30_000)
                .tuner { connection ->
                    if (connection is HttpURLConnection) {
                        connection.requestMethod = targetMethod
                        headers.forEach { (key, value) ->
                            connection.setRequestProperty(key, value.toString())
                        }
                        if (bodyBytes != null) {
                            connection.doOutput = true
                            connection.outputStream.use { it.write(bodyBytes) }
                        }
                    }
                }
                .connect { httpRequest ->
                    val connection = httpRequest.getConnection() as? HttpURLConnection
                    val statusCode = connection?.responseCode ?: -1
                    val responseHeaders = connection?.headerFields
                        ?.mapNotNull { (key, values) -> key?.let { it to values.joinToString(",") } }
                        ?.toMap()
                        .orEmpty()
                    val responseBody = runCatching { httpRequest.readString() }.getOrNull().orEmpty()
                    HttpReplayResult(
                        url = targetUrl,
                        method = targetMethod,
                        statusCode = statusCode,
                        responseHeaders = responseHeaders,
                        body = responseBody,
                        durationMs = System.currentTimeMillis() - startedAt,
                    )
                }
        } catch (e: Exception) {
            HttpReplayResult(
                url = targetUrl,
                method = targetMethod,
                statusCode = -1,
                responseHeaders = emptyMap(),
                body = "",
                durationMs = System.currentTimeMillis() - startedAt,
                error = e.message ?: e.javaClass.simpleName,
            )
        }
    }

    /**
     * 把原始 URL 的 host 换成指定的 host(可以带端口),路径和查询参数保持不变。
     */
    private fun replaceHost(originalUrl: String, host: String): String {
        return try {
            val uri = java.net.URI(originalUrl)
            val hostName = host.substringBefore(':')
            val port = host.substringAfter(':', "").toIntOrNull()
                ?: uri.port
            java.net.URI(
                uri.scheme,
                uri.userInfo,
                hostName,
                port,
                uri.path,
                uri.query,
                uri.fragment,
            ).toString()
        } catch (_: Exception) {
            originalUrl
        }
    }

    private fun bodyToBytes(body: String?, method: String): ByteArray? {
        if (body.isNullOrBlank()) return null
        if (method in setOf("GET", "HEAD", "OPTIONS")) return null
        return body.toByteArray(Charsets.UTF_8)
    }

}
