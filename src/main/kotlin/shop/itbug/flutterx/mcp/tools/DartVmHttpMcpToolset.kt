package shop.itbug.flutterx.mcp.tools

import com.intellij.mcpserver.annotations.McpDescription
import com.intellij.mcpserver.annotations.McpTool
import com.intellij.mcpserver.annotations.McpToolHintValue
import com.intellij.mcpserver.annotations.McpToolHints
import com.intellij.mcpserver.mcpFail
import shop.itbug.flutterx.mcp.DartVmMcpToolset
import shop.itbug.flutterx.mcp.toMcpJson
import shop.itbug.flutterx.mcp.toMcpSummary
import shop.itbug.flutterx.mcp.truncateForMcp
import shop.itbug.flutterx.model.HttpRequestReplay
import shop.itbug.flutterx.services.DartHttpUiStateService
import vm.network.DartNetworkMonitor
import vm.network.HostSummary
import vm.network.NetworkRequest

/**
 * Http Monitor 面板：读取 Dart HTTP timeline 里已经抓到的请求，按 host 分组查看，
 * 还能读到用户在面板里当前选中的 host 和请求。
 */
class DartVmHttpMcpToolset : DartVmMcpToolset() {

    @McpTool
    @McpToolHints(readOnlyHint = McpToolHintValue.TRUE, openWorldHint = McpToolHintValue.FALSE)
    @McpDescription(
        "Read HTTP requests captured by the Http Monitor tab. The first call starts Dart HTTP timeline logging, the same way opening the tab does, and only requests after that are visible. Omit requestId for a list without bodies or headers. Pass requestId to include requestHeaders, responseHeaders, and truncated request and response bodies; image bodies are omitted. query matches method or URI; url matches the URI only (use it to search for a request URL); host limits the result to one host from flutterx_http_hosts. limit defaults to 30 and is capped at 100."
    )
    suspend fun flutterx_http(
        @McpDescription("Flutter appId from flutterx_list_apps. Omit it to use the first running app.") appId: String? = null,
        @McpDescription("HTTP request id from a previous flutterx_http list. Omit it to list requests without bodies.") requestId: String? = null,
        @McpDescription("Case-insensitive match against HTTP method or URI.") query: String? = null,
        @McpDescription("Case-insensitive match against the request URI only, for searching a request URL.") url: String? = null,
        @McpDescription("Only return requests of this host, e.g. from flutterx_http_hosts or flutterx_http (see the host field).") host: String? = null,
        @McpDescription("How many requests to return. Default 30, maximum 100. Ignored when requestId is set.") limit: Int? = null,
    ): String = guard {
        val app = requireApp(appId)
        val monitor = app.vmService.dartHttpMonitor
        val started = monitor.startMonitoring()
        if (!started && monitor.requests.value.isEmpty()) {
            mcpFail(monitor.statusMessage.value.ifBlank { "HTTP profiling is unavailable for this app" })
        }
        monitor.updateRequests()
        val token = query?.trim()?.lowercase().orEmpty()
        val urlToken = url?.trim()?.lowercase().orEmpty()
        val hostToken = host?.trim().orEmpty()
        val matched = monitor.requests.value.values
            .filter { request ->
                (hostToken.isEmpty() || request.host.equals(hostToken, ignoreCase = true)) &&
                        (urlToken.isEmpty() || request.uri.lowercase().contains(urlToken)) &&
                        (token.isEmpty() ||
                                request.method.lowercase().contains(token) ||
                                request.uri.lowercase().contains(token))
            }
            .sortedByDescending { it.startTime }

        if (!requestId.isNullOrBlank()) {
            val existing = matched.firstOrNull { it.id == requestId }
                ?: monitor.requests.value[requestId]
                ?: mcpFail("Unknown requestId '$requestId'. Call flutterx_http without requestId to list ids.")
            val detailed = monitor.getRequestDetails(requestId) ?: existing
            return@guard mapOf(
                "app" to app.toMcpSummary(),
                "monitoring" to monitor.isMonitoring.value,
                "request" to detailed.toMcpSummary(includeBodies = true),
            ).toMcpJson()
        }

        val count = clampCount(limit, defaultValue = 30, maxValue = 100)
        val page = matched.take(count)
        mapOf(
            "app" to app.toMcpSummary(),
            "monitoring" to monitor.isMonitoring.value,
            "status" to monitor.statusMessage.value,
            "host" to hostToken.ifBlank { null },
            "matched" to matched.size,
            "returned" to page.size,
            "requests" to page.map { it.toMcpSummary(includeBodies = false) },
            "hint" to "Pass requestId to read truncated request and response bodies. Pass host to list one host. Call flutterx_http_hosts for host groups.",
        ).toMcpJson()
    }

    @McpTool
    @McpToolHints(readOnlyHint = McpToolHintValue.TRUE, openWorldHint = McpToolHintValue.FALSE)
    @McpDescription(
        "List the host groups of HTTP requests captured by the Http Monitor tab, with a request count per host and the host currently selected in the UI. The first call starts Dart HTTP timeline logging. Pass a host from here to flutterx_http to list that host's requests."
    )
    suspend fun flutterx_http_hosts(
        @McpDescription("Flutter appId from flutterx_list_apps. Omit it to use the first running app.") appId: String? = null,
    ): String = guard {
        val app = requireApp(appId)
        val monitor = app.vmService.dartHttpMonitor
        val started = monitor.startMonitoring()
        if (!started && monitor.requests.value.isEmpty()) {
            mcpFail(monitor.statusMessage.value.ifBlank { "HTTP profiling is unavailable for this app" })
        }
        monitor.updateRequests()
        val uiState = DartHttpUiStateService.getInstance(currentProject()).snapshot(app.appId)
        mapOf(
            "app" to app.toMcpSummary(),
            "monitoring" to monitor.isMonitoring.value,
            "totalRequests" to monitor.requests.value.size,
            "selectedHost" to uiState.selectedHost,
            "selectedHostLabel" to (uiState.selectedHost ?: "all hosts"),
            "hosts" to monitor.hostSummaries().map { it.toMcpSummary() },
            "hint" to "Pass a host to flutterx_http to list its requests. The UI-selected host is in selectedHost.",
        ).toMcpJson()
    }

    @McpTool
    @McpToolHints(readOnlyHint = McpToolHintValue.TRUE, openWorldHint = McpToolHintValue.FALSE)
    @McpDescription(
        "Read the HTTP request the user currently selected in the Http Monitor tab UI, with requestHeaders, responseHeaders, and truncated request and response bodies. Also returns the UI-selected host. Fails when nothing is selected; use flutterx_http then, or have the user click a request in the tab."
    )
    suspend fun flutterx_http_selected(
        @McpDescription("Flutter appId from flutterx_list_apps. Omit it to use the first running app.") appId: String? = null,
    ): String = guard {
        val app = requireApp(appId)
        val monitor = app.vmService.dartHttpMonitor
        val uiState = DartHttpUiStateService.getInstance(currentProject()).snapshot(app.appId)
        val requestId = uiState.selectedRequestId
            ?: mcpFail("No HTTP request is selected in the Http Monitor tab. Open the tab and click a request, or use flutterx_http.")
        val existing = monitor.requests.value[requestId]
            ?: mcpFail("The selected request '$requestId' is no longer available. Pick another request in the UI.")
        val detailed = monitor.getRequestDetails(requestId) ?: existing
        mapOf(
            "app" to app.toMcpSummary(),
            "selectedHost" to uiState.selectedHost,
            "request" to detailed.toMcpSummary(includeBodies = true),
        ).toMcpJson()
    }

    @McpTool
    @McpToolHints(
        readOnlyHint = McpToolHintValue.FALSE,
        destructiveHint = McpToolHintValue.TRUE,
        openWorldHint = McpToolHintValue.TRUE,
    )
    @McpDescription("Re-issue a captured HTTP request from the IDE and return the response status, headers, body, responseBodyLength and responseBodySha256. Method, headers and body default to the captured request, so old requests from a previous isolate work too using cached data. Override url (full URL) or host (keeps path and query, optional port) to send the same request to another environment, then compare responseBodySha256 and the bodies for dev vs prod consistency. Replaying a non-idempotent request can change server data. Use a requestId from flutterx_http or flutterx_http_selected.")
    suspend fun flutterx_http_replay(
        @McpDescription("Flutter appId from flutterx_list_apps. Omit it to use the first running app.") appId: String? = null,
        @McpDescription("HTTP request id from flutterx_http or flutterx_http_selected. Required.") requestId: String? = null,
        @McpDescription("Full URL to send instead of the captured one. Takes priority over host.") url: String? = null,
        @McpDescription("Host (optionally with port) to swap into the captured URL, keeping its path and query.") host: String? = null,
        @McpDescription("HTTP method override. Defaults to the captured method.") method: String? = null,
        @McpDescription("Request body override. Defaults to the captured body.") body: String? = null,
        @McpDescription("JSON object of extra or replacement request headers, for example {\"Authorization\":\"Bearer token\"}.") headersJson: String? = null,
        @McpDescription("Truncate the returned response body to this many characters. Default 8000, maximum 20000.") bodyLimit: Int? = null,
    ): String = guard {
        val app = requireApp(appId)
        val targetId = requestId?.trim()?.takeIf { it.isNotEmpty() }
            ?: mcpFail("requestId is required. Get one from flutterx_http or flutterx_http_selected.")
        val monitor = app.vmService.dartHttpMonitor
        val cached = monitor.requests.value[targetId]
            ?: mcpFail("Unknown requestId '$targetId'. Call flutterx_http to list available ids.")
        val currentIsolate = app.vmService.getMainIsolateId()
        // 只有请求还属于当前 isolate 才能向 VM 拉详情;旧 isolate 的请求用缓存数据。
        val source = if (currentIsolate.isNotEmpty() && cached.isolateId == currentIsolate) {
            monitor.getRequestDetails(targetId) ?: cached
        } else {
            cached
        }
        val result = HttpRequestReplay.replay(
            source,
            url = url,
            host = host,
            method = method,
            body = body,
            extraHeaders = parseHeadersJson(headersJson),
        )
        val limit = clampCount(bodyLimit, defaultValue = 8000, maxValue = 20_000)
        mapOf(
            "app" to app.toMcpSummary(),
            "requestId" to targetId,
            "sourceUrl" to source.uri,
            "url" to result.url,
            "method" to result.method,
            "statusCode" to result.statusCode,
            "durationMs" to result.durationMs,
            "responseHeaders" to result.responseHeaders,
            "responseBodyLength" to result.bodyLength,
            "responseBodySha256" to result.bodySha256,
            "responseBody" to result.body.truncateForMcp(limit),
            "error" to result.error,
        ).toMcpJson()
    }

    private fun parseHeadersJson(headersJson: String?): Map<String, String> {
        val text = headersJson?.trim().orEmpty()
        if (text.isEmpty()) return emptyMap()
        return try {
            com.google.gson.JsonParser.parseString(text).asJsonObject.entrySet()
                .associate { (key, value) ->
                    key to if (value.isJsonArray) {
                        value.asJsonArray.joinToString(",") { it.asString }
                    } else {
                        value.asString
                    }
                }
        } catch (e: Exception) {
            throw IllegalArgumentException("headersJson is not a JSON object: ${e.message}")
        }
    }

    private fun HostSummary.toMcpSummary(): Map<String, Any?> = linkedMapOf(
        "host" to host,
        "count" to count,
        "lastRequestTime" to lastRequestTime,
        "lastRequestTimeText" to DartNetworkMonitor.formatTime(lastRequestTime),
    )

    private fun NetworkRequest.toMcpSummary(includeBodies: Boolean): Map<String, Any?> = linkedMapOf(
        "id" to id,
        "method" to method,
        "uri" to uri.truncateForMcp(500),
        "host" to host,
        "status" to status.name,
        "statusCode" to statusCode,
        "startTime" to startTime,
        "durationMs" to duration,
        "contentLength" to contentLength,
        "error" to error,
        "requestHeaders" to if (includeBodies) requestHeaders else null,
        "responseHeaders" to if (includeBodies) responseHeaders else null,
        "requestBody" to if (includeBodies) requestBody?.truncateForMcp(4000) else null,
        "responseBody" to if (includeBodies && !isLikelyImage) responseBody?.truncateForMcp(4000) else null,
        "responseBodyOmitted" to if (includeBodies && isLikelyImage) "image" else null,
    )
}
