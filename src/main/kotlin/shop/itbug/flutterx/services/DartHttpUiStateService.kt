package shop.itbug.flutterx.services

import com.intellij.openapi.components.Service
import com.intellij.openapi.components.service
import com.intellij.openapi.project.Project
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap

/**
 * Http Monitor 面板对 AI 暴露的当前 UI 状态。
 *
 * Compose 侧把用户选择的 host 和请求写进来,MCP 工具读出去,
 * 这样 AI 才能知道"当前选中的请求"是哪一个。
 */
data class DartHttpUiState(
    /** 当前选中的 host,null 表示 "全部 host"。 */
    val selectedHost: String? = null,
    /** 当前在列表里选中的请求 id,null 表示没有选中。 */
    val selectedRequestId: String? = null,
)

/**
 * 按 Flutter appId 保存 Http Monitor 面板的 UI 选择状态。
 */
@Service(Service.Level.PROJECT)
class DartHttpUiStateService {

    private val states = ConcurrentHashMap<String, MutableStateFlow<DartHttpUiState>>()

    private fun flowOf(appId: String): MutableStateFlow<DartHttpUiState> =
        states.computeIfAbsent(appId) { MutableStateFlow(DartHttpUiState()) }

    /** 只读状态流,供 Compose collect。 */
    fun stateFlow(appId: String): StateFlow<DartHttpUiState> = flowOf(appId).asStateFlow()

    /** 当前快照,供非 Compose 调用方(MCP)直接读取。 */
    fun snapshot(appId: String): DartHttpUiState = flowOf(appId).value

    fun setSelectedHost(appId: String, host: String?) {
        val flow = flowOf(appId)
        flow.value = flow.value.copy(selectedHost = host)
    }

    fun setSelectedRequestId(appId: String, requestId: String?) {
        val flow = flowOf(appId)
        flow.value = flow.value.copy(selectedRequestId = requestId)
    }

    /**
     * 切换 host,并在选中请求不属于该 host 时清掉选中项。
     */
    fun selectHost(appId: String, host: String?, requestHost: String?) {
        val flow = flowOf(appId)
        val current = flow.value
        val keepRequest = host == null || requestHost == host
        flow.value = current.copy(
            selectedHost = host,
            selectedRequestId = if (keepRequest) current.selectedRequestId else null,
        )
    }

    companion object {
        fun getInstance(project: Project): DartHttpUiStateService = project.service()
    }
}
