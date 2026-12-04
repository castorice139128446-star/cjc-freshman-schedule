package com.xingheyuzhuan.shiguangschedule.ui.schoolselection.web

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.emptyPreferences
import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.xingheyuzhuan.shiguangschedule.data.db.main.CourseTable
import com.xingheyuzhuan.shiguangschedule.data.db.main.MainAppDatabase
import com.xingheyuzhuan.shiguangschedule.data.db.main.MainAppDatabaseConstructor
import com.xingheyuzhuan.shiguangschedule.data.model.CourseImportExport.CourseConfigJsonModel
import com.xingheyuzhuan.shiguangschedule.data.model.CourseImportExport.CourseTableExportModel
import com.xingheyuzhuan.shiguangschedule.data.model.CourseImportExport.CourseTableImportModel
import com.xingheyuzhuan.shiguangschedule.data.model.CourseImportExport.ImportCourseJsonModel
import com.xingheyuzhuan.shiguangschedule.data.model.CourseImportExport.TimeSlotJsonModel
import com.xingheyuzhuan.shiguangschedule.data.model.CourseImportExport.json
import com.xingheyuzhuan.shiguangschedule.data.model.schedule_style.ScheduleGridStyleProto
import com.xingheyuzhuan.shiguangschedule.data.repository.AppSettingsRepository
import com.xingheyuzhuan.shiguangschedule.data.repository.CourseConversionRepository
import com.xingheyuzhuan.shiguangschedule.data.repository.CourseRecoveryStore
import com.xingheyuzhuan.shiguangschedule.data.repository.StyleSettingsRepository
import com.xingheyuzhuan.shiguangschedule.data.repository.TimeScheduleRepository
import java.nio.file.Files
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okio.FileSystem
import okio.Path.Companion.toOkioPath
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class WebBridgeHandlerTest {
    @Test
    fun stagesConfigAndSlotsThenCommitsOneImportAfterCapturingOldState() = runBlocking {
        withFixture {
            val token = start()
            stage(token)
            assertEquals(oldData, repository.exportCourseTableToJson(TABLE))
            assertTrue(recovery.points.value.isEmpty())
            assertTrue(imports.isEmpty())

            sendCourses(token)
            expectReply(true)
            assertEquals(listOf(TABLE to CourseTableImportModel(listOf(newCourse), newSlots, newConfig)), imports)
            val snapshot = recovery.points.value.single()
            assertEquals("导入前", snapshot.reason)
            assertEquals(oldData, recovery.load(snapshot.id).data)
            val current = assertNotNull(repository.exportCourseTableToJson(TABLE))
            assertEquals(newConfig, current.config)
            assertEquals(newSlots, current.timeSlots)
            assertEquals(newCourse.name, current.courses.single().name)

            send("notifyTaskCompletion", token, callback = null)
            withTimeout(5000) { completion.receive() }
            assertEquals(listOf(TABLE), semesterRequests)
            sendCourses(token)
            expectReply(false)
            assertEquals(1, imports.size)
        }
    }

    @Test
    fun invalidCoursesDiscardStagedDataAndCannotFallBackOnCompletion() = runBlocking {
        withFixture {
            val token = start()
            stage(token)
            sendCourses(token, newCourse.copy(day = 8))
            expectReply(false)
            send("notifyTaskCompletion", token, callback = null)
            sendCourses(token)
            expectReply(false)
            assertTrue(imports.isEmpty())
            assertTrue(metadataImports.isEmpty())
            assertTrue(recovery.points.value.isEmpty())
            assertEquals(oldData, repository.exportCourseTableToJson(TABLE))
        }
    }

    @Test
    fun databaseWriteFailureRollsBackCoursesAndDiscardsPendingMetadata() = runBlocking {
        withFixture {
            database.courseTableDao().insert(CourseTable("other", "Other table", 0))
            repository.importCourseTableFromJson(
                "other", CourseTableImportModel(listOf(newCourse.copy(id = "already-used"))), createRecoveryPoint = false
            )
            val token = start()
            stage(token)
            sendCourses(token, newCourse.copy(id = "already-used"))
            expectReply(false)
            send("notifyTaskCompletion", token, callback = null)
            assertEquals(1, imports.size)
            assertTrue(metadataImports.isEmpty())
            assertEquals(oldData, repository.exportCourseTableToJson(TABLE))
            assertEquals("already-used", repository.exportCourseTableToJson("other")?.courses?.single()?.id)
        }
    }

    @Test
    fun metadataOnlyCompletionPreservesExistingCoursesAndWritesOnce() = runBlocking {
        withFixture {
            val token = start()
            stage(token)
            send("notifyTaskCompletion", token, callback = null)
            send("notifyTaskCompletion", token, callback = null)
            withTimeout(5000) { completion.receive() }
            assertEquals(listOf(TABLE to CourseTableImportModel(emptyList(), newSlots, newConfig)), metadataImports)
            assertTrue(imports.isEmpty())
            assertTrue(semesterRequests.isEmpty())
            assertEquals(oldData, recovery.points.value.single().data)
            val current = assertNotNull(repository.exportCourseTableToJson(TABLE))
            assertEquals(oldData.courses, current.courses)
            assertEquals(newConfig, current.config)
            assertEquals(newSlots, current.timeSlots)
        }
    }

    @Test
    fun invalidTimeSlotsRejectPromiseAndDiscardPreviouslyStagedConfig() = runBlocking {
        withFixture {
            val token = start()
            send("saveCourseConfig", token, bridgeJson.encodeToString(SaveConfigPayload(json.encodeToString(newConfig))))
            expectReply(true)
            val badSlots = listOf(TimeSlotJsonModel(1, "09:00", "09:45"), TimeSlotJsonModel(2, "09:40", "10:30"))
            send("savePresetTimeSlots", token, bridgeJson.encodeToString(SaveTimeSlotsPayload(json.encodeToString(badSlots))))
            expectReply(false)
            send("notifyTaskCompletion", token, callback = null)
            assertTrue(metadataImports.isEmpty())
            assertEquals(oldData, repository.exportCourseTableToJson(TABLE))
        }
    }

    @Test
    fun closingTablePickerAfterSelectionPreservesTheNewImportSession() = runBlocking {
        withFixture {
            val previous = start()
            val picker = ManualImportPicker { handler.invalidateImport() }
            picker.open()
            sendCourses(previous)
            expectReply(false)

            val selected = start()
            picker.close()
            assertFalse(picker.isOpen)
            send("showAlert", selected, bridgeJson.encodeToString(ShowAlertPayload("导入", "确认后继续")))
            val confirmation = withTimeout(5000) { events.receive() } as WebUiEvent.ShowAlert
            confirmation.callback(true)
            expectReply(true, result = "true")
        }
    }

    @Test
    fun cancelAlertInvalidatesSessionAndRejectsFurtherWrites() = runBlocking {
        withFixture {
            val token = start()
            stage(token)
            send("showAlert", token, bridgeJson.encodeToString(ShowAlertPayload("导入", "确认后继续")))
            val alert = events.receive() as WebUiEvent.ShowAlert
            alert.callback(false)
            expectReply(true, result = "false")
            sendCourses(token)
            expectReply(false)
            send("notifyTaskCompletion", token, callback = null)
            assertTrue(imports.isEmpty())
            assertTrue(metadataImports.isEmpty())
            assertEquals(oldData, repository.exportCourseTableToJson(TABLE))
        }
    }

    @Test
    fun navigationInvalidatesAndNewSessionRejectsOldTokenAndOldDialogCallback() = runBlocking {
        withFixture {
            val previous = start()
            stage(previous)
            send("showAlert", previous, bridgeJson.encodeToString(ShowAlertPayload("导入", "确认后继续")))
            val staleAlert = events.receive() as WebUiEvent.ShowAlert
            handler.invalidateImport()
            sendCourses(previous)
            expectReply(false)

            val current = start()
            assertNotEquals(previous, current)
            staleAlert.callback(false)
            assertTrue(replies.tryReceive().isFailure)
            sendCourses(previous)
            expectReply(false)
            sendCourses(current)
            expectReply(true)
            assertEquals(listOf(TABLE to CourseTableImportModel(listOf(newCourse), null, null)), imports)
            val currentData = assertNotNull(repository.exportCourseTableToJson(TABLE))
            assertEquals(oldData.config, currentData.config)
            assertEquals(oldData.timeSlots, currentData.timeSlots)
        }
    }

    @Test
    fun forgedFrameOriginAndMissingTokensCannotWriteToActiveTable() = runBlocking {
        withFixture {
            val token = start()
            val payload = bridgeJson.encodeToString(SaveCoursesPayload(json.encodeToString(listOf(newCourse))))
            send("saveImportedCourses", token, payload, isMainFrame = false)
            send("saveImportedCourses", token, payload, source = "https://unrelated.example")
            send("saveImportedCourses", token, payload, page = "https://unrelated.example")
            assertTrue(replies.tryReceive().isFailure)
            send("saveImportedCourses", token, payload, source = "https://sso.cjc.edu.cn", page = "https://sso.cjc.edu.cn/login")
            expectReply(false)
            send("saveImportedCourses", null, payload)
            expectReply(false)
            assertTrue(imports.isEmpty())
            assertEquals(oldData, repository.exportCourseTableToJson(TABLE))
        }
    }

    private suspend fun CoroutineScope.withFixture(block: suspend Fixture.() -> Unit) {
        val root = Files.createTempDirectory("web-import-test-")
        val database = Room.inMemoryDatabaseBuilder(factory = { MainAppDatabaseConstructor.initialize() })
            .setDriver(BundledSQLiteDriver())
            .build()
        val fixture = Fixture(this, database, CourseRecoveryStore(FileSystem.SYSTEM, root.toOkioPath()))
        try {
            fixture.seed()
            fixture.block()
        } finally {
            fixture.handler.invalidateImport()
            database.close()
            root.toFile().deleteRecursively()
        }
    }

    private class Fixture(scope: CoroutineScope, val database: MainAppDatabase, val recovery: CourseRecoveryStore) {
        val newConfig = CourseConfigJsonModel(semesterStartDate = "2026-09-07", defaultClassDuration = 50, showWeekends = false)
        val newSlots = listOf(TimeSlotJsonModel(1, "10:00", "10:50", "新作息"))
        val newCourse = ImportCourseJsonModel(id = "new", name = "新课程", teacher = "", position = "", day = 1,
            startSection = 1, endSection = 1, weeks = listOf(1))
        val repository = CourseConversionRepository(
            database.courseDao(), database.courseWeekDao(), database.timeSlotDao(),
            AppSettingsRepository(MemoryDataStore(emptyPreferences()), database.courseTableDao(), database.courseTableConfigDao()),
            StyleSettingsRepository(MemoryDataStore(ScheduleGridStyleProto())),
            TimeScheduleRepository(database, database.timeTableDao(), database.timeSlotDao(), database.courseTimeBindingDao(),
                database.timeTableComboDao()),
            database, database.courseTableDao(), recovery
        )
        lateinit var oldData: CourseTableExportModel
        val imports = mutableListOf<Pair<String, CourseTableImportModel>>()
        val metadataImports = mutableListOf<Pair<String, CourseTableImportModel>>()
        val semesterRequests = mutableListOf<String>()
        val events = Channel<WebUiEvent>(Channel.UNLIMITED)
        val replies = Channel<String>(Channel.UNLIMITED)
        val completion = Channel<Unit>(Channel.UNLIMITED)
        val handler = WebBridgeHandler(
            scope, events, SchoolWebPolicy.fromInitialUrl(PAGE),
            importCourseTable = { tableId, model ->
                imports += tableId to model
                repository.importCourseTableFromJson(tableId, model)
            },
            importMetadata = { tableId, model ->
                metadataImports += tableId to model
                repository.importCourseTableMetadata(tableId, model)
            },
            requestSemesterSetup = { semesterRequests += it },
            onTaskCompleted = { completion.trySend(Unit) },
            evaluateJs = { _, script, _ -> replies.trySend(script) },
            showToast = {}
        )

        suspend fun seed() {
            database.courseTableDao().insert(CourseTable(TABLE, "原课表", 0))
            repository.importCourseTableFromJson(
                TABLE,
                CourseTableImportModel(
                    listOf(newCourse.copy(id = "old", name = "原课程")),
                    listOf(TimeSlotJsonModel(1, "08:00", "08:45", "旧作息")),
                    CourseConfigJsonModel(semesterStartDate = "2026-03-02", showWeekends = true)
                ),
                createRecoveryPoint = false
            )
            oldData = assertNotNull(repository.exportCourseTableToJson(TABLE))
        }

        fun start() = assertNotNull(handler.beginImport(TABLE, PAGE))

        fun send(
            action: String, token: String?, payload: String? = null, callback: String? = "cb",
            source: String = ORIGIN, page: String = PAGE, isMainFrame: Boolean = true
        ) {
            handler.onMessageReceived(bridgeJson.encodeToString(JsBridgeMessage(action, callback, payload, token)), source, page, isMainFrame)
        }

        fun sendCourses(token: String, course: ImportCourseJsonModel = newCourse) {
            send("saveImportedCourses", token, bridgeJson.encodeToString(SaveCoursesPayload(json.encodeToString(listOf(course)))))
        }

        suspend fun stage(token: String) {
            send("saveCourseConfig", token, bridgeJson.encodeToString(SaveConfigPayload(json.encodeToString(newConfig))))
            expectReply(true)
            send("savePresetTimeSlots", token, bridgeJson.encodeToString(SaveTimeSlotsPayload(json.encodeToString(newSlots))))
            expectReply(true)
        }

        suspend fun expectReply(success: Boolean, result: String? = null) {
            val reply = withTimeout(5000) { replies.receive() }
            assertContains(reply, "window._shiguangNativeCallback(\"cb\", $success, ")
            if (result != null) assertTrue(reply.endsWith(", $result);"), reply)
        }
    }

    private class MemoryDataStore<T>(initial: T) : DataStore<T> {
        override val data = MutableStateFlow(initial)

        override suspend fun updateData(transform: suspend (T) -> T): T =
            transform(data.value).also { data.value = it }
    }

    private companion object {
        const val TABLE = "school"
        const val ORIGIN = "http://jwgl.cjc.edu.cn"
        const val PAGE = "$ORIGIN/jsxsd/xskb/xskb_list.do"
    }
}
