package shop.itbug.flutterx.window.vm

import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.JsonObject
import com.intellij.ide.BrowserUtil
import com.intellij.openapi.actionSystem.impl.SimpleDataContext
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.SystemInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.jewel.foundation.ExperimentalJewelApi
import org.jetbrains.jewel.foundation.theme.JewelTheme
import org.jetbrains.jewel.ui.Orientation
import org.jetbrains.jewel.ui.component.*
import org.jetbrains.jewel.ui.icons.AllIconsKeys
import org.jetbrains.jewel.ui.theme.simpleListItemStyle
import shop.itbug.flutterx.actions.isValidJson
import shop.itbug.flutterx.api.vm.DartVmApp
import shop.itbug.flutterx.api.vm.DartVmDevToolContext
import shop.itbug.flutterx.common.jsonToFreezedRun
import shop.itbug.flutterx.config.DioListingUiConfig
import shop.itbug.flutterx.document.copyTextToClipboard
import shop.itbug.flutterx.dsl.formatUrl
import shop.itbug.flutterx.i18n.PluginBundle
import shop.itbug.flutterx.model.toCurlStringAsDartDevTools
import shop.itbug.flutterx.services.DartHttpUiStateService
import shop.itbug.flutterx.model.toPowerShellString
import shop.itbug.flutterx.util.ComposeHelper
import shop.itbug.flutterx.util.MyFileUtil
import shop.itbug.flutterx.util.RunUtil
import shop.itbug.flutterx.util.contextMenu
import shop.itbug.flutterx.widget.CustomTabRow
import shop.itbug.flutterx.widget.SearchResultCard
import vm.VmService
import vm.network.DartNetworkMonitor
import vm.network.NetworkRequest
import kotlin.time.Duration.Companion.microseconds
import kotlin.time.Duration.Companion.milliseconds


@Composable
fun DartHttpUI(context: DartVmDevToolContext) {
    FlutterAppsTabComponent(context) {
        AppContentPanel(it, context.project)
    }
}

@Composable
private fun AppContentPanel(app: DartVmApp, project: Project) {
    val vmService = app.vmService
    val uiStateService = remember(project) { DartHttpUiStateService.getInstance(project) }
    val uiState by uiStateService.stateFlow(app.appId).collectAsState()
    val httpRequests = vmService.dartHttpMonitor.requests.collectAsState().value.values.reversed()
    val selectedRequest = httpRequests.firstOrNull { it.id == uiState.selectedRequestId }
    var outerSplitState by remember { mutableStateOf(SplitLayoutState(0.65f)) }

    LaunchedEffect(vmService) {
        vmService.dartHttpMonitor.startMonitoring()
    }

    HorizontalSplitLayout(
        state = outerSplitState,
        modifier = Modifier.fillMaxSize().border(1.dp, color = JewelTheme.globalColors.borders.normal),
        first = {
            RequestListPanel(
                vmService = vmService,
                requests = httpRequests,
                selectedHost = uiState.selectedHost,
                selectedRequest = selectedRequest,
                project = project,
                onHostChange = { host ->
                    uiStateService.selectHost(app.appId, host, selectedRequest?.host)
                },
                onSelectionChange = {
                    uiStateService.setSelectedRequestId(app.appId, it.id)
                },
                onStart = {
                    vmService.runInScope {
                        vmService.dartHttpMonitor.startMonitoring(300L)
                    }
                },
                onClean = {
                    vmService.runInScope {
                        dartHttpMonitor.clearRequests()
                    }
                }
            )
        },
        second = {
            RequestDetailPanel(request = selectedRequest, vmService, project)
        },
        firstPaneMinWidth = 300.dp,
        secondPaneMinWidth = 200.dp,
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RequestListPanel(
    vmService: VmService,
    requests: List<NetworkRequest>,
    selectedHost: String?,
    selectedRequest: NetworkRequest?,
    project: Project,
    onHostChange: (String?) -> Unit,
    onSelectionChange: (NetworkRequest) -> Unit,
    onStart: () -> Unit,
    onClean: () -> Unit,
) {

    val isRunning by vmService.dartHttpMonitor.isMonitoring.collectAsState()
    val statusMessage by vmService.dartHttpMonitor.statusMessage.collectAsState()
    val searchState = rememberTextFieldState("")
    var debouncedSearchText by remember { mutableStateOf("") }
    var showImageRequest by remember { mutableStateOf(false) }
    LaunchedEffect(searchState.text.toString()) {
        delay(300.milliseconds)
        debouncedSearchText = searchState.text.toString()
    }

    //过滤图片请求,和空 path请求
    fun filterImageRequestsAndEmptyPaths(request: List<NetworkRequest>): List<NetworkRequest> {
        val requests = if (showImageRequest) request else request.filter { !it.isLikelyImage }
        return requests.filter { hasMeaningfulPathWithOkHttp(it.uri) }
    }

    //当前 host 过滤下的完整列表(未做搜索),用来算 host 计数
    val baseRequests = filterImageRequestsAndEmptyPaths(requests.toList())
    val hostCounts = baseRequests.groupBy { it.host }
        .map { (host, list) -> host to list.size }
        .sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first })

    val filteredRequests by derivedStateOf {
        if (debouncedSearchText.isNotBlank()) {
            filterImageRequestsAndEmptyPaths(
                vmService.dartHttpMonitor.filterRequests(
                    containsUrl = debouncedSearchText,
                    host = selectedHost,
                )
            )
        } else {
            filterImageRequestsAndEmptyPaths(
                if (selectedHost == null) requests.toList() else requests.filter { it.host == selectedHost }
            )
        }
    }


    Row(modifier = Modifier.fillMaxSize()) {
        HostSidebar(
            hosts = hostCounts,
            totalCount = baseRequests.size,
            selectedHost = selectedHost,
            onHostChange = onHostChange,
            modifier = Modifier.width(190.dp).fillMaxHeight(),
        )
        Divider(Orientation.Vertical, Modifier.fillMaxHeight())

        Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(8.dp, 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val toolTip =
                if (isRunning) PluginBundle.get("compose.dart.vm.listener.stop.icon.button") else PluginBundle.get(
                    "compose.dart.vm.listener.start.icon.button"
                )
            IconActionButton(
                key = if (isRunning) AllIconsKeys.Run.Stop else AllIconsKeys.Debugger.ThreadRunning,
                contentDescription = toolTip,
                onClick = {
                    if (isRunning) {
                        vmService.dartHttpMonitor.stop()
                    } else {
                        onStart()
                    }
                },
            ) {
                Text(toolTip)
            }
            IconActionButton(
                key = AllIconsKeys.General.Delete,
                contentDescription = PluginBundle.get("compose.dart.vm.listener.clean.all"),
                onClick = {
                    onClean()
                }
            ) {
                Text(PluginBundle.get("compose.dart.vm.listener.clean.all"))
            }
            SelectableIconActionButton(
                key = AllIconsKeys.FileTypes.Image,
                contentDescription = PluginBundle.get("compose.dart.vm.network.list.showimage"),
                onClick = {
                    showImageRequest = !showImageRequest
                },
                selected = showImageRequest
            ) {
                Text(PluginBundle.get("compose.dart.vm.network.list.showimage"))
            }
            Spacer(Modifier.weight(1f))
            TextField(
                state = searchState,
                placeholder = {
                    Text("${PluginBundle.get("search")}...")
                },
                modifier = Modifier.width(200.dp),
            )
        }
        Divider(Orientation.Horizontal, Modifier.fillMaxWidth())

        // Table Header
        RequestTableHeader()
        Divider(Orientation.Horizontal, Modifier.fillMaxWidth())

        if (requests.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize().weight(1f), contentAlignment = Alignment.Center) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("${PluginBundle.get("compose.dart.vm.listener.working")}...")
                    if (statusMessage.isNotBlank()) {
                        Text(
                            statusMessage,
                            fontSize = 11.sp,
                            color = JewelTheme.globalColors.text.info
                        )
                    }
                }
            }
        } else {
            val listState = rememberLazyListState()
            Box(modifier = Modifier.fillMaxSize().weight(1f)) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize()
                ) {
                    itemsIndexed(filteredRequests) { _, item ->
                        RequestRow(
                            vmService = vmService,
                            request = item,
                            isSelected = item.id == selectedRequest?.id,
                            project = project,
                            searchText = searchState.text.toString(),
                            onClick = { onSelectionChange(item) }
                        )
                    }
                }

                VerticalScrollbar(
                    adapter = rememberScrollbarAdapter(listState),
                    modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight()
                )
            }
        }

        // Status bar
        if (statusMessage.isNotBlank()) {
            Divider(Orientation.Horizontal, Modifier.fillMaxWidth())
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    key = AllIconsKeys.General.Information,
                    contentDescription = null,
                    modifier = Modifier.size(12.dp)
                )
                Text(
                    statusMessage,
                    fontSize = 11.sp,
                    color = JewelTheme.globalColors.text.info,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        }
    }
}


@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HostSidebar(
    hosts: List<Pair<String, Int>>,
    totalCount: Int,
    selectedHost: String?,
    onHostChange: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.background(JewelTheme.globalColors.panelBackground)) {
        Text(
            PluginBundle.get("vm.http.hosts"),
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = JewelTheme.globalColors.text.info,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
        )
        Divider(Orientation.Horizontal, Modifier.fillMaxWidth())
        val listState = rememberLazyListState()
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                item {
                    HostRow(
                        label = PluginBundle.get("vm.http.all.hosts"),
                        count = totalCount,
                        selected = selectedHost == null,
                        onClick = { onHostChange(null) },
                    )
                }
                itemsIndexed(hosts) { _, item ->
                    HostRow(
                        label = item.first,
                        count = item.second,
                        selected = item.first == selectedHost,
                        onClick = { onHostChange(item.first) },
                    )
                }
            }
            VerticalScrollbar(
                adapter = rememberScrollbarAdapter(listState),
                modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight()
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HostRow(
    label: String,
    count: Int,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    val backgroundColor = when {
        selected -> JewelTheme.simpleListItemStyle.colors.backgroundSelectedActive
        isHovered -> JewelTheme.simpleListItemStyle.colors.backgroundActive
        else -> JewelTheme.simpleListItemStyle.colors.background
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .hoverable(interactionSource)
            .pointerHoverIcon(PointerIcon.Hand)
            .background(backgroundColor)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            count.toString(),
            fontSize = 11.sp,
            color = JewelTheme.globalColors.text.info,
        )
    }
}


@OptIn(ExperimentalJewelApi::class)
@Composable
private fun RequestDetailPanel(
    request: NetworkRequest?,
    vmService: VmService,
    project: Project
) {

    if (request == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(PluginBundle.get("compose.dart.vm.listener.select.a.show.details"))
        }
        return
    }

    var detailedRequest by remember(request, request.status, request.responseBody) { mutableStateOf(request) }

    var selectedTabIndex by remember { mutableIntStateOf(0) }
    val tabs = listOf("Overview", "Headers", "Request Body", "Response Body")

    val mainIsolateId by vmService.mainIsolateIdFlow.collectAsState()
    //热重启后 isolateId 会变化,旧请求的 id 可能和新 isolate 的请求 id 撞车,
    //这种情况只展示已缓存的数据,不再向 VM 拉详情。
    val isOutOfDate = request.isolateId != mainIsolateId

    LaunchedEffect(request, isOutOfDate) {
        if (isOutOfDate) return@LaunchedEffect
        vmService.runInScope {
            val detailInfo = request.networkMonitor?.getRequestDetails(request.id)
            if (detailInfo != null) {
                detailedRequest = detailInfo // 更新 state
            }
        }
    }


    Column(modifier = Modifier.fillMaxSize()) {
        CustomTabRow(
            selectedTabIndex,
            tabs = tabs,
            onTabClick = {
                selectedTabIndex = it
            },
            modifier = Modifier.fillMaxWidth().background(JewelTheme.globalColors.panelBackground)
        )
        Divider(Orientation.Horizontal, Modifier.fillMaxWidth())
        Box(modifier = Modifier.weight(1f).fillMaxWidth().padding(8.dp)) {
            when (selectedTabIndex) {
                0 -> OverviewTab(detailedRequest, project)
                1 -> HeadersTab(detailedRequest.requestHeaders, detailedRequest.responseHeaders)
                2 -> JsonTextPanel(detailedRequest.requestBody ?: "", project)
                3 -> if (detailedRequest.isLikelyImage) ImageTab(detailedRequest) else JsonTextPanel(
                    detailedRequest.responseBody ?: "",
                    project
                )
            }
        }

    }

}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun OverviewTab(request: NetworkRequest, project: Project) {
    fun formatTime(dur: Long): String {
        return DartNetworkMonitor.formatTime(dur)
    }

    val curlText = request.toCurlStringAsDartDevTools()
    val powerShellText = request.toPowerShellString()
    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
    ) {
        SelectionContainer {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                KeyValueText(PluginBundle.get("vm.http.url"), request.uri)
                KeyValueText(PluginBundle.get("vm.http.method"), request.method)
                KeyValueText(PluginBundle.get("vm.http.status"), "") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        request.statusCode?.let { HttpStatusIndicator(it) }
                        Text("${request.statusCode ?: PluginBundle.get("vm.http.na")} (${request.status})")
                    }
                }
                KeyValueText(
                    PluginBundle.get("vm.http.duration"),
                    "${request.duration?.microseconds?.inWholeMilliseconds?.toString() ?: PluginBundle.get("vm.http.na")} ms"
                )
                KeyValueText(PluginBundle.get("vm.http.start.time"), formatTime(request.startTime))
                request.endTime?.let { KeyValueText(PluginBundle.get("vm.http.end.time"), formatTime(it)) }
                request.error?.let { KeyValueText(PluginBundle.get("vm.http.error"), it) }
            }
        }
        Row {
            OutlinedButton(onClick = {
                val gson = GsonBuilder().setPrettyPrinting().create()
                MyFileUtil.showJsonInEditor(project, gson.toJson(request))
            }) { Text(PluginBundle.get("show.raw.data")) }
        }
        Divider(Orientation.Horizontal, modifier = Modifier.fillMaxWidth())
        Title(PluginBundle.get("vm.http.curl"))
        Text(curlText)
        Row {
            IconActionButton(AllIconsKeys.Actions.Copy, contentDescription = PluginBundle.get("copy"), onClick = {
                curlText.copyTextToClipboard()
            }) {
                Text(PluginBundle.get("vm.http.copy.curl"))
            }
            IconActionButton(AllIconsKeys.Debugger.ThreadRunning, contentDescription = PluginBundle.get("vm.http.run.command"), onClick = {
                RunUtil.runCommand(project, "cURL", curlText)
            }) {
                Text(PluginBundle.get("vm.http.run.command"))
            }
        }
        if (SystemInfo.isWindows) {
            Divider(Orientation.Horizontal, modifier = Modifier.fillMaxWidth())
            Title(PluginBundle.get("vm.http.powershell"))
            Text(powerShellText)
            Row {
                IconActionButton(AllIconsKeys.Actions.Copy, contentDescription = PluginBundle.get("copy"), onClick = {
                    powerShellText.copyTextToClipboard()
                }) {
                    Text(PluginBundle.get("vm.http.copy.powershell"))
                }
            }
        }
        Divider(Orientation.Horizontal, modifier = Modifier.fillMaxWidth())
        Title(PluginBundle.get("vm.http.events"))
        Events(request)
    }
}


@Composable
private fun HeadersTab(requestHeaders: Map<String, String>?, responseHeaders: Map<String, String>?) {
    SelectionContainer {
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(PluginBundle.get("vm.http.request.headers"), fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(6.dp))
            KeyValueTable(requestHeaders)
            Divider(orientation = Orientation.Horizontal, modifier = Modifier.fillMaxWidth().padding(12.dp))
            Text(text = PluginBundle.get("vm.http.response.headers"), fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(6.dp))
            KeyValueTable(responseHeaders)
        }

    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RequestRow(
    vmService: VmService,
    request: NetworkRequest,
    isSelected: Boolean,
    searchText: String,
    project: Project,
    onClick: () -> Unit
) {
    val mainIsolateId = vmService.mainIsolateIdFlow.collectAsState().value
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    val backgroundColor = when {
        isSelected -> JewelTheme.simpleListItemStyle.colors.backgroundSelectedActive
        isHovered -> JewelTheme.simpleListItemStyle.colors.backgroundActive
        else -> JewelTheme.simpleListItemStyle.colors.background
    }
    val isOutOfDate = mainIsolateId != request.isolateId
    val outOfDateColor = if (isOutOfDate) JewelTheme.globalColors.text.info else Color.Unspecified
    Box(
        modifier = Modifier.hoverable(interactionSource)
            .pointerHoverIcon(PointerIcon.Hand)
            .background(backgroundColor)
            .clickable(onClick = onClick)
            .contextMenu(
                actionGroupId = "dio-window-view-params",
                dataContext = {
                    val lastUpdateRequest = request.networkMonitor?.getRequestDetails(request.id) ?: request
                    val parent = SimpleDataContext.getProjectContext(project)
                    return@contextMenu SimpleDataContext.getSimpleContext(
                        ComposeHelper.networkRequestDataKey,
                        lastUpdateRequest,
                        parent
                    )
                },
                onRightClickable = {
                    onClick.invoke()
                }
            )
    ) {
        RequestTableRow(
            request = request,
            searchText = searchText,
            isOutOfDate = isOutOfDate,
            outOfDateColor = outOfDateColor
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RequestTableRow(
    request: NetworkRequest,
    searchText: String,
    isOutOfDate: Boolean,
    outOfDateColor: Color
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Method column - 70dp
        Box(modifier = Modifier.width(70.dp)) {
            Text(
                request.method,
                color = outOfDateColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        // Status Code column - 60dp
        Row(
            modifier = Modifier.width(60.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            request.statusCode?.let {
                HttpStatusIndicator(it)
                Spacer(modifier = Modifier.width(4.dp))
            }
            Text(
                request.statusCode?.toString() ?: "...",
                color = outOfDateColor,
                maxLines = 1
            )
        }

        // URL column - flexible
        Box(modifier = Modifier.weight(1f)) {
            Tooltip(tooltip = { Text(PluginBundle.get("vm.http.obsolete")) }, enabled = isOutOfDate) {
                SearchResultCard(
                    request.formatUrl(DioListingUiConfig.setting),
                    searchQuery = searchText,
                    true,
                    enableAnimation = true,
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 1,
                    color = if (isOutOfDate) JewelTheme.globalColors.text.info else null
                )
            }
        }

        // Duration column - 80dp
        Box(modifier = Modifier.width(85.dp), contentAlignment = Alignment.CenterEnd) {
            Text(
                request.duration?.let { "${it.microseconds.inWholeMilliseconds}ms" } ?: "...",
                fontSize = 11.sp,
                color = JewelTheme.globalColors.text.info,
                maxLines = 1
            )
        }

        // Time column - 145dp
        Box(modifier = Modifier.width(145.dp), contentAlignment = Alignment.CenterEnd) {
            Text(
                request.endTime?.let { DartNetworkMonitor.formatTime(it) } ?: "...",
                fontSize = 11.sp,
                color = JewelTheme.globalColors.text.info,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun RequestTableHeader() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(JewelTheme.globalColors.panelBackground)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Method column - 70dp
        Box(modifier = Modifier.width(70.dp)) {
            Text(
                PluginBundle.get("vm.http.method"),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = JewelTheme.globalColors.text.info
            )
        }

        // Status Code column - 60dp
        Box(modifier = Modifier.width(60.dp), contentAlignment = Alignment.Center) {
            Text(
                PluginBundle.get("vm.http.status"),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = JewelTheme.globalColors.text.info
            )
        }

        // URL column - flexible
        Box(modifier = Modifier.weight(1f)) {
            Text(
                PluginBundle.get("vm.http.url"),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = JewelTheme.globalColors.text.info
            )
        }

        // Duration column - 80dp
        Box(modifier = Modifier.width(80.dp), contentAlignment = Alignment.CenterEnd) {
            Text(
                PluginBundle.get("vm.http.duration"),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = JewelTheme.globalColors.text.info
            )
        }

        // Time column - 120dp
        Box(modifier = Modifier.width(145.dp), contentAlignment = Alignment.CenterEnd) {
            Text(
                PluginBundle.get("time"),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = JewelTheme.globalColors.text.info
            )
        }
    }
}

@Composable
private fun KeyValueTable(data: Map<String, String>?) {
    if (data.isNullOrEmpty()) {
        Text(PluginBundle.get("empty"))
        return
    }
    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        data.forEach { (key, value) ->
            KeyValueText(key, value)
        }
    }
}

@Composable
private fun ImageTab(request: NetworkRequest) {
    val responseBytes = request.responseByteArray
    val isImage = request.isLikelyImage
    if (responseBytes == null || isImage.not()) {
        Text(PluginBundle.get("vm.http.none"))
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(PluginBundle.get("compose.not.support.image"))
            Row {
                //浏览器中打开
                OutlinedButton({
                    BrowserUtil.browse(request.uri)
                }) {
                    Text(PluginBundle.get("compose.image.show.in.browser"))
                }
            }
        }
    }

}


@Composable
private fun JsonTextPanel(text: String, project: Project) {
    JsonTextPanelWithCoroutine(text, project)
//    val textState = rememberTextFieldState(text)
//    val isJson = isValidJson(textState.text.toString())
//    Column(modifier = Modifier.fillMaxSize().padding(8.dp, 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
//        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
//            OutlinedButton(onClick = {
//                MyFileUtil.showJsonInEditor(project, text)
//            }, enabled = text.trim().isNotBlank()) { Text(PluginBundle.get("open.in.editor")) }
//            OutlinedButton({
//                project.jsonToFreezedRun(text)
//            }, enabled = text.isNotBlank() && isJson) {
//                Text("Json to freezed")
//            }
//            OutlinedButton({
//                val text = textState.text.toString()
//                val gson = GsonBuilder().setPrettyPrinting().create()
//                val newObject = gson.fromJson(text, JsonObject::class.java)
//                textState.edit {
//                    delete(0, length)
//                    insert(0, gson.toJson(newObject))
//                }
//            }, enabled = isJson) {
//                Text("Format Json")
//            }
//        }
//        TextArea(
//            state = textState,
//            modifier = Modifier.weight(1f).fillMaxSize()
//        )
//    }
}


@Composable
private fun Events(networkRequest: NetworkRequest) {
    val events = networkRequest.events
    SelectionContainer {
        Column {
            for (event in events) {
                KeyValueText(event.event, event.time1)
            }
        }
    }
}

@Composable
private fun KeyValueText(title: String, value: String, valueComp: (@Composable () -> Unit)? = null) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, modifier = Modifier.width(200.dp), color = JewelTheme.globalColors.text.normal)
        if (valueComp != null) {
            valueComp()
        } else {
            Text(value)
        }
    }
}

@Composable
private fun Title(text: String) {
    Text(text = text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
}


/**
 * 一个根据 HTTP 响应状态码显示状态的小圆点组件。
 *
 * @param statusCode HTTP 响应状态码 (例如: 200, 404, 500).
 * @param modifier Modifier 用于自定义布局.
 * @param size 圆点的大小，默认为 8.dp.
 * @param successColor 成功状态 (2xx) 的颜色，默认为绿色.
 * @param failureColor 失败状态 (4xx, 5xx) 的颜色，默认为红色.
 * @param otherColor 其他状态 (1xx, 3xx 等) 的颜色，默认为灰色.
 */
@Composable
fun HttpStatusIndicator(
    statusCode: Int,
    modifier: Modifier = Modifier,
    size: Dp = 8.dp,
    successColor: Color = Color(0xFF4CAF50), // 一个柔和的绿色
    failureColor: Color = Color(0xFFF44336), // 一个柔和的红色
    otherColor: Color = Color.Gray
) {
    val indicatorColor = when (statusCode) {
        in 200..299 -> successColor // 2xx 范围表示成功
        in 400..599 -> failureColor // 4xx 和 5xx 范围表示失败
        else -> otherColor          // 其他所有情况 (如 1xx, 3xx)
    }

    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape) // 将 Box 裁剪为圆形
            .background(indicatorColor) // 设置背景颜色
    )
}


@Composable
private fun JsonTextPanelWithCoroutine(text: String, project: Project) {
    val textState = rememberTextFieldState()
    val isJson by remember { derivedStateOf { isValidJson(textState.text.toString()) } }
    val gson = remember { GsonBuilder().setPrettyPrinting().create() }
    val scope = rememberCoroutineScope()
    var formatJson: String? by remember { mutableStateOf(null) }

    LaunchedEffect(text) {
        textState.setTextAndPlaceCursorAtEnd(text)
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(8.dp, 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { MyFileUtil.showJsonInEditor(project, formatJson ?: text) },
                enabled = text.trim().isNotBlank()
            ) {
                Text(PluginBundle.get("open.in.editor"))
            }

            OutlinedButton(
                onClick = { project.jsonToFreezedRun(text) },
                enabled = text.isNotBlank() && isJson
            ) {
                Text(PluginBundle.get("freezed.btn.text"))
            }

            OutlinedButton(
                onClick = {
                    scope.launch {
                        formatJson = formatJsonAsync(textState, gson, textState.text.toString())
                    }
                },
                enabled = isJson
            ) {
                Text(PluginBundle.get("vm.http.format.json"))
            }
        }

        TextArea(
            state = textState,
            modifier = Modifier.weight(1f).fillMaxSize()
        )
    }
}

private suspend fun formatJsonAsync(textState: TextFieldState, gson: Gson, text: String): String? {
    return try {
        val formattedJson = withContext(Dispatchers.Default) {
            val jsonObject = gson.fromJson(text, JsonObject::class.java)
            gson.toJson(jsonObject)
        }
        textState.setTextAndPlaceCursorAtEnd(formattedJson)
        formattedJson
    } catch (_: Exception) {
        null
    }
}

//检测 path
fun hasMeaningfulPathWithOkHttp(urlString: String): Boolean {
    val httpUrl = urlString.toHttpUrlOrNull() ?: return false
    val segments = httpUrl.pathSegments
    return segments.size > 1 || (segments.size == 1 && segments.first().isNotEmpty())
}

private data class SimpleHttpUrl(val pathSegments: List<String>)

private fun String.toHttpUrlOrNull(): SimpleHttpUrl? {
    return try {
        val uri = java.net.URI(this)
        val path = uri.path ?: return null
        val segments = path.split('/').filter { it.isNotEmpty() }
        SimpleHttpUrl(segments)
    } catch (_: Exception) {
        null
    }
}
