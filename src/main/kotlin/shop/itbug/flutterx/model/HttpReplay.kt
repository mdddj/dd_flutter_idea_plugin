package shop.itbug.flutterx.model

import com.intellij.util.io.HttpRequests
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection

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
    /** 展示到编辑器里的可读文本。 */
    fun toDisplayText(): String = buildString {
        appendLine("$method $url")
        if (error != null) {
            appendLine("error: $error")
        } else {
            appendLine("status: $statusCode")
        }
        appendLine("elapsed: ${durationMs}ms")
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

/**
 * 用 IDE 自带的 [HttpRequests] 重新发起一个捕获到的请求,
 * method、请求头和请求体都沿用原请求。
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

    suspend fun replay(request: IRequest): HttpReplayResult = withContext(Dispatchers.IO) {
        val url = request.requestUrl
        val method = (request.httpMethod ?: "GET").uppercase()
        val bodyBytes = bodyToBytes(request, method)
        val headers = request.httpRequestHeaders
            .filterKeys { it.lowercase() !in skippedHeaders }
        val startedAt = System.currentTimeMillis()
        try {
            HttpRequests.request(url)
                .throwStatusCodeException(false)
                .isReadResponseOnError(true)
                .followRedirects(true)
                .connectTimeout(15_000)
                .readTimeout(30_000)
                .tuner { connection ->
                    if (connection is HttpURLConnection) {
                        connection.requestMethod = method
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
                        url = url,
                        method = method,
                        statusCode = statusCode,
                        responseHeaders = responseHeaders,
                        body = responseBody,
                        durationMs = System.currentTimeMillis() - startedAt,
                    )
                }
        } catch (e: Exception) {
            HttpReplayResult(
                url = url,
                method = method,
                statusCode = -1,
                responseHeaders = emptyMap(),
                body = "",
                durationMs = System.currentTimeMillis() - startedAt,
                error = e.message ?: e.javaClass.simpleName,
            )
        }
    }

    private fun bodyToBytes(request: IRequest, method: String): ByteArray? {
        val body = request.httpRequestBody ?: return null
        val text = if (body is String) body else body.toString()
        if (text.isBlank()) return null
        if (method in setOf("GET", "HEAD", "OPTIONS")) return null
        return text.toByteArray(Charsets.UTF_8)
    }
}
