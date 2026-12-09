package shop.itbug.flutterx.actions.vm.network

import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.application.EDT
import com.intellij.openapi.project.DumbAware
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import shop.itbug.flutterx.actions.api
import shop.itbug.flutterx.document.copyTextToClipboard
import shop.itbug.flutterx.i18n.PluginBundle
import shop.itbug.flutterx.model.HttpRequestReplay
import shop.itbug.flutterx.model.toCurlStringAsDartDevTools
import shop.itbug.flutterx.util.MyFileUtil
import shop.itbug.flutterx.util.launchBackgroundProgress
import shop.itbug.flutterx.util.toast
import shop.itbug.flutterx.util.toastWithError


//拷贝 cURL
class HttpCopyToCurlAction : AnAction() {
    override fun actionPerformed(e: AnActionEvent) {
        e.api()!!.toCurlStringAsDartDevTools().copyTextToClipboard()
    }

    override fun update(e: AnActionEvent) {
        e.presentation.text = "${PluginBundle.get("copy")} cURL"
        e.presentation.isEnabled = e.api() != null
        super.update(e)
    }

    override fun getActionUpdateThread(): ActionUpdateThread {
        return ActionUpdateThread.BGT
    }

}

/**
 * 重新发起当前选中的请求,method、请求头和请求体都沿用原请求,
 * 响应在编辑器里打开。
 */
class DartVmHttpReplayRequestAction : AnAction(), DumbAware {

    override fun actionPerformed(e: AnActionEvent) {
        val project = e.project ?: return
        val request = e.api() ?: return
        project.launchBackgroundProgress(PluginBundle.get("vm.http.replay.title")) {
            val result = HttpRequestReplay.replay(request)
            withContext(Dispatchers.EDT) {
                if (project.isDisposed) return@withContext
                MyFileUtil.showTextInEditor(project, "flutterx_http_replay.txt", result.toDisplayText())
                if (result.error != null) {
                    project.toastWithError(PluginBundle.get("vm.http.replay.failed", result.error))
                } else {
                    project.toast(PluginBundle.get("vm.http.replay.success", result.statusCode))
                }
            }
        }
    }

    override fun update(e: AnActionEvent) {
        e.presentation.text = PluginBundle.get("vm.http.replay")
        e.presentation.isEnabled = e.api() != null
        super.update(e)
    }

    override fun getActionUpdateThread(): ActionUpdateThread {
        return ActionUpdateThread.BGT
    }
}
