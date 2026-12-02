import com.intellij.mcpserver.impl.util.asTools
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import kotlinx.serialization.json.Json
import shop.itbug.flutterx.mcp.FlutterXDartVmMcpTools
import shop.itbug.flutterx.mcp.tools.DartVmDriftMcpToolset
import shop.itbug.flutterx.mcp.tools.DartVmHiveMcpToolset
import shop.itbug.flutterx.mcp.tools.DartVmHttpMcpToolset
import shop.itbug.flutterx.mcp.tools.DartVmLoggingMcpToolset
import shop.itbug.flutterx.mcp.tools.DartVmMemoryMcpToolset
import shop.itbug.flutterx.mcp.tools.DartVmProviderMcpToolset
import shop.itbug.flutterx.mcp.tools.DartVmRiverpodMcpToolset
import shop.itbug.flutterx.mcp.tools.DartVmSharedPreferencesMcpToolset
import shop.itbug.flutterx.mcp.tools.DartVmStatusMcpToolset

/**
 * 校验 `@McpTool` 注解能被转换成 IDE 的 MCP 工具描述，避免出现「工具静默不注册」。
 */
class McpToolsetReflectionTest : BasePlatformTestCase() {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
        explicitNulls = false
    }

    fun testCoreToolsAreDiscovered() {
        val tools = FlutterXDartVmMcpTools().asTools(json)
        val names = tools.map { it.descriptor.name }.sorted()
        assertEquals(
            listOf("flutterx_list_apps", "flutterx_list_data_tools", "flutterx_vm_info"),
            names
        )
        val vmInfo = tools.first { it.descriptor.name == "flutterx_vm_info" }
        assertTrue(vmInfo.descriptor.description!!.contains("Dart VM"))
        // appId 带默认值，所以不是必填项
        assertEquals(emptySet<String>(), vmInfo.descriptor.inputSchema.requiredProperties)
        assertTrue(vmInfo.descriptor.inputSchema.propertiesSchema.containsKey("appId"))
    }

    fun testExtensionToolsAreDiscovered() {
        val tools = DartVmSharedPreferencesMcpToolset().asTools(json)
        assertEquals(listOf("flutterx_shared_preferences"), tools.map { it.descriptor.name })
        val tool = tools.first()
        assertEquals(emptySet<String>(), tool.descriptor.inputSchema.requiredProperties)
        assertTrue(tool.descriptor.inputSchema.propertiesSchema.containsKey("appId"))
        assertTrue(tool.descriptor.inputSchema.propertiesSchema.containsKey("key"))
    }

    fun testPanelToolsAreDiscovered() {
        val cases = listOf(
            DartVmStatusMcpToolset() to listOf("flutterx_vm_status"),
            DartVmMemoryMcpToolset() to listOf("flutterx_memory"),
            DartVmHttpMcpToolset() to listOf(
                "flutterx_http",
                "flutterx_http_hosts",
                "flutterx_http_selected",
                "flutterx_http_replay",
            ),
            DartVmLoggingMcpToolset() to listOf("flutterx_logs"),
            DartVmProviderMcpToolset() to listOf("flutterx_providers"),
            DartVmRiverpodMcpToolset() to listOf("flutterx_riverpod"),
            DartVmHiveMcpToolset() to listOf("flutterx_hive"),
            DartVmDriftMcpToolset() to listOf("flutterx_drift"),
        )
        cases.forEach { (toolset, names) ->
            val tools = toolset.asTools(json)
            assertEquals(
                toolset::class.java.simpleName,
                names.sorted(),
                tools.map { it.descriptor.name }.sorted(),
            )
            tools.forEach { tool ->
                assertFalse(tool.descriptor.description.isNullOrBlank())
                assertTrue(tool.descriptor.inputSchema.propertiesSchema.containsKey("appId"))
            }
        }
    }
}
