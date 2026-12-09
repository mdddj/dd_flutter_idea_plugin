package codegen
// 自动生成的插件信息类,不要修改这个文件,否则会导致插件功能失效
object FlutterXPluginInfo {
    const val VERSION: String = "7.3.5"
    const val NAME: String = "FlutterX"
    const val CHANGELOG: String = """
<h2>7.3.5 - 2026-12-09</h2>

<h3>New Features</h3>

<ul><li>The HTTP monitor groups captured requests by host. A host sidebar shows the request count and last-request time of each host and filters the list; &quot;all hosts&quot; clears the filter.</li><li>Captured requests can be re-issued from the IDE. The <code>Replay request</code> right-click action sends the request again with its method, headers, and body, and opens the response in an editor.</li><li>Added three MCP tools for the HTTP monitor: <code>flutterx_http_hosts</code> lists the captured hosts, <code>flutterx_http_selected</code> returns what is currently selected in the panel, and <code>flutterx_http_replay</code> re-issues a request. <code>flutterx_http_replay</code> takes <code>url</code>, <code>host</code>, <code>method</code>, <code>body</code>, and <code>headersJson</code> overrides, so one request can be aimed at another environment (the <code>host</code> override keeps the path and query), and it reports <code>responseBodyLength</code> and <code>responseBodySha256</code> so two environments can be compared. <code>flutterx_http</code> gained <code>host</code> and <code>url</code> parameters and reports the host of each request.</li></ul>

<h3>Improvements</h3>

<ul><li>Updated the bundled Dart plugin to 512.0.0 and the Flutter plugin to 99.0.0.</li><li>Bumped the Gradle wrapper to 9.9.3.</li><li>The documentation links in the VM tool window point at the new docs site, and the two-entry documentation dropdown became a single link now that the docs have one host.</li></ul>

<h3>Fixes</h3>

<ul><li>HTTP request and response headers are returned by the MCP tools again, and survive a hot restart. Headers are now read from the VM's <code>getHttpProfileRequest</code> payload, which the request list can omit, and cached bodies are no longer overwritten with null.</li><li>Truncated strings from the Dart VM service now return their full value instead of nothing. <code>Instance</code> follows the protocol hierarchy, where <code>Instance</code> extends <code>Obj</code> rather than <code>InstanceRef</code>, so long values resume correctly.</li><li>Documentation links use <code>https://flutterx.daihub.cc</code>. Links to pages that only existed on the old Writerside site were mapped to the pages that replaced them.</li></ul>
"""

}