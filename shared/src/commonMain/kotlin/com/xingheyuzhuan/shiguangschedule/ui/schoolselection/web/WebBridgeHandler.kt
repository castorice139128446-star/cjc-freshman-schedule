package com.xingheyuzhuan.shiguangschedule.ui.schoolselection.web

import com.xingheyuzhuan.shiguangschedule.data.model.CourseImportExport
import com.xingheyuzhuan.shiguangschedule.data.model.CourseImportExport.CourseConfigJsonModel
import com.xingheyuzhuan.shiguangschedule.data.model.CourseImportExport.CourseTableImportModel
import com.xingheyuzhuan.shiguangschedule.data.model.CourseImportExport.ImportCourseJsonModel
import com.xingheyuzhuan.shiguangschedule.data.model.CourseImportExport.TimeSlotJsonModel
import com.xingheyuzhuan.shiguangschedule.data.repository.validateCourseImport
import com.xingheyuzhuan.shiguangschedule.ui.components.ToastManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.SendChannel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/** Native WebView callbacks and session state are confined to the UI thread. */
class WebBridgeHandler internal constructor(
    private val coroutineScope: CoroutineScope,
    private val uiEventChannel: SendChannel<WebUiEvent>,
    internal val policy: SchoolWebPolicy?,
    private val importCourseTable: suspend (String, CourseTableImportModel) -> Unit,
    private val importMetadata: suspend (String, CourseTableImportModel) -> Unit,
    private val requestSemesterSetup: suspend (String) -> Unit,
    private val onTaskCompleted: () -> Unit,
    private val evaluateJs: (SchoolWebOrigin, String, ((String?) -> Unit)?) -> Unit,
    private val showToast: (String) -> Unit = ToastManager::show
) {
    private enum class State { Staging, Writing, Committed, Failed }

    private class Session(val token: String, val tableId: String, val origin: SchoolWebOrigin) {
        var state = State.Staging
        var pendingConfig: CourseConfigJsonModel? = null
        var pendingTimeSlots: List<TimeSlotJsonModel>? = null
        var successfullyImportedTableId: String? = null
        var awaitingAlert = false

        fun takeModel(courses: List<ImportCourseJsonModel> = emptyList()) =
            CourseTableImportModel(courses, pendingTimeSlots, pendingConfig).also { clearPending() }

        fun clearPending() {
            pendingConfig = null
            pendingTimeSlots = null
        }
    }

    private val json = CourseImportExport.json
    private var session: Session? = null
    private var importJob: Job? = null

    @OptIn(ExperimentalUuidApi::class)
    internal fun beginImport(tableId: String, pageUrl: String): String? {
        invalidateImport()
        val origin = policy?.allowedOrigin(pageUrl) ?: return null
        return Uuid.random().toString().also { session = Session(it, tableId, origin) }
    }

    internal fun invalidateImport(token: String? = null) {
        if (token != null && session?.token != token) return
        session?.clearPending()
        session = null
        importJob?.cancel()
        importJob = null
    }

    internal fun onMessageReceived(jsonString: String, sourceUrl: String, mainFrameUrl: String, isMainFrame: Boolean) {
        if (!isMainFrame) return
        val origin = policy?.allowedOrigin(mainFrameUrl) ?: return
        if (SchoolWebOrigin.parse(sourceUrl) != origin) return

        val message = runCatching { bridgeJson.decodeFromString<JsBridgeMessage>(jsonString) }.getOrNull() ?: return
        val active = session
        if (active == null || active.token != message.importToken || active.origin != origin) {
            reply(origin, message.callbackId, false, bridgeJson.encodeToString("导入会话已失效，请重新执行导入。"))
            return
        }

        try {
            when (message.action) {
                "showToast" -> showToast(message.payloadAs<ShowToastPayload>().message)
                "showAlert" -> showAlert(active, message.payloadAs(), message.callbackId)
                "showPrompt" -> showPrompt(active, message.payloadAs(), message.callbackId)
                "showSingleSelection" -> showSingleSelection(active, message.payloadAs(), message.callbackId)
                "saveCourseConfig", "savePresetTimeSlots", "saveImportedCourses" -> handleWrite(active, message)
                "notifyTaskCompletion" -> complete(active)
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            fail(active.origin, message.callbackId, e)
        }
    }

    private fun handleWrite(active: Session, message: JsBridgeMessage) {
        check(active.state == State.Staging && !active.awaitingAlert) { "当前导入会话无法接收写入。" }
        try {
            when (message.action) {
                "saveCourseConfig" -> {
                    val config = json.decodeFromString<CourseConfigJsonModel>(message.payloadAs<SaveConfigPayload>().configJsonString)
                    validateCourseImport(CourseTableImportModel(emptyList(), config = config))
                    active.pendingConfig = config
                }
                "savePresetTimeSlots" -> {
                    val slots = json.decodeFromString<List<TimeSlotJsonModel>>(message.payloadAs<SaveTimeSlotsPayload>().timeSlotsJsonString)
                    validateCourseImport(CourseTableImportModel(emptyList(), timeSlots = slots))
                    active.pendingTimeSlots = slots
                }
                "saveImportedCourses" -> {
                    val courses = json.decodeFromString<List<ImportCourseJsonModel>>(message.payloadAs<SaveCoursesPayload>().coursesJsonString)
                    val model = active.takeModel(courses)
                    validateCourseImport(model)
                    active.state = State.Writing
                    launchImport {
                        try {
                            importCourseTable(active.tableId, model)
                            if (session !== active) return@launchImport
                            active.successfullyImportedTableId = active.tableId
                            active.state = State.Committed
                            showToast("课程导入成功！课表已更新。")
                            reply(active.origin, message.callbackId, true, "true")
                        } catch (e: Exception) {
                            if (e is CancellationException) throw e
                            active.state = State.Failed
                            if (session === active) fail(active.origin, message.callbackId, e)
                        }
                    }
                    return
                }
            }
        } catch (e: Exception) {
            active.clearPending()
            active.state = State.Failed
            throw e
        }
        reply(active.origin, message.callbackId, true, "true")
    }

    private fun complete(active: Session) {
        if (active.state == State.Writing || active.awaitingAlert) return
        val model = active.takeModel()
        session = null
        if (active.state == State.Failed) return

        launchImport {
            try {
                if (model.config != null || model.timeSlots != null) importMetadata(active.tableId, model)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                fail(active.origin, null, e)
                return@launchImport
            }
            active.successfullyImportedTableId?.let { requestSemesterSetup(it) }
            onTaskCompleted()
        }
    }

    private fun launchImport(block: suspend () -> Unit) {
        importJob = coroutineScope.launch(start = CoroutineStart.LAZY) { block() }.also { it.start() }
    }

    private fun showAlert(active: Session, payload: ShowAlertPayload, callbackId: String?) {
        check(!active.awaitingAlert) { "已有导入确认等待处理。" }
        active.awaitingAlert = true
        val data = AlertDialogData(payload.titleText, payload.contentText, payload.confirmText ?: "确定")
        val sent = uiEventChannel.trySend(WebUiEvent.ShowAlert(data) { confirmed ->
            if (session === active) {
                active.awaitingAlert = false
                if (!confirmed) invalidateImport(active.token)
                reply(active.origin, callbackId, true, confirmed.toString())
            }
        })
        if (sent.isFailure) {
            invalidateImport(active.token)
            error("无法显示导入确认。")
        }
    }

    private fun showPrompt(active: Session, payload: ShowPromptPayload, callbackId: String?) {
        val validator = payload.validatorJsFunction
        val data = PromptDialogData(payload.titleText, payload.tipText, payload.defaultText, validator)
        val errorFlow = MutableSharedFlow<String?>(extraBufferCapacity = 1)
        val onCancel = {
            if (session === active) {
                invalidateImport(active.token)
                reply(active.origin, callbackId, true, "null")
            }
        }
        val validate: (String, () -> Unit) -> Unit = validation@{ input, onSuccess ->
            if (session !== active) {
                onSuccess()
                return@validation
            }
            val encodedInput = bridgeJson.encodeToString(input)
            if (validator.isNullOrEmpty()) {
                reply(active.origin, callbackId, true, encodedInput)
                onSuccess()
            } else {
                evaluateJs(active.origin, "$validator($encodedInput)") { result ->
                    if (session !== active) return@evaluateJs
                    val error = result?.trim('"')
                    if (error.isNullOrEmpty() || error.equals("false", ignoreCase = true)) {
                        reply(active.origin, callbackId, true, encodedInput)
                        onSuccess()
                    } else {
                        errorFlow.tryEmit(error)
                    }
                }
            }
        }
        check(uiEventChannel.trySend(WebUiEvent.ShowPrompt(data, validate, errorFlow.asSharedFlow(), onCancel)).isSuccess) {
            "无法显示输入弹窗。"
        }
    }

    private fun showSingleSelection(active: Session, payload: ShowSingleSelectionPayload, callbackId: String?) {
        val items = json.decodeFromString<List<String>>(payload.itemsJsonString)
        val data = SingleSelectionDialogData(payload.titleText, items, payload.defaultSelectedIndex)
        check(uiEventChannel.trySend(WebUiEvent.ShowSingleSelection(data) { index ->
            if (session === active) {
                if (index == null) invalidateImport(active.token)
                reply(active.origin, callbackId, true, index?.toString() ?: "null")
            }
        }).isSuccess) { "无法显示选项列表。" }
    }

    private inline fun <reified T> JsBridgeMessage.payloadAs(): T =
        bridgeJson.decodeFromString(requireNotNull(payload) { "导入消息缺少数据。" })

    private fun reply(origin: SchoolWebOrigin, callbackId: String?, success: Boolean, result: String) {
        if (callbackId != null) evaluateJs(origin, buildJsCallbackScript(callbackId, success, result), null)
    }

    private fun fail(origin: SchoolWebOrigin, callbackId: String?, exception: Exception) {
        val error = "导入失败：${exception.message ?: "未知错误"}"
        showToast(error)
        reply(origin, callbackId, false, bridgeJson.encodeToString(error))
    }
}
