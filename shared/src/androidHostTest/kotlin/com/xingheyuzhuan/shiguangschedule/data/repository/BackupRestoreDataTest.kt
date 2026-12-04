package com.xingheyuzhuan.shiguangschedule.data.repository

import androidx.datastore.core.DataStore
import com.xingheyuzhuan.shiguangschedule.data.model.CourseImportExport
import com.xingheyuzhuan.shiguangschedule.data.model.CourseImportExport.CourseConfigJsonModel
import com.xingheyuzhuan.shiguangschedule.data.model.CourseImportExport.CourseTableExportModel
import com.xingheyuzhuan.shiguangschedule.data.model.CourseImportExport.CourseTableImportModel
import com.xingheyuzhuan.shiguangschedule.data.model.CourseImportExport.ExportCourseJsonModel
import com.xingheyuzhuan.shiguangschedule.data.model.CourseImportExport.ImportCourseJsonModel
import com.xingheyuzhuan.shiguangschedule.data.model.CourseImportExport.SingleTablePack
import com.xingheyuzhuan.shiguangschedule.data.model.CourseImportExport.TotalAppBackupEnvelope
import com.xingheyuzhuan.shiguangschedule.data.model.schedule_style.DualColorProto
import com.xingheyuzhuan.shiguangschedule.data.model.schedule_style.ScheduleGridStyleProto
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.ExperimentalSerializationApi

@OptIn(ExperimentalSerializationApi::class)
class BackupRestoreDataTest {
    private fun palette(size: Int) = ScheduleGridStyleProto(
        course_color_maps = List(size) { DualColorProto(0xFF000000 + it, 0xFFFFFFFF - it) }
    )

    @Test
    fun restoringWithCurrentPaletteNormalizesInvalidColorsAndDuplicateWeeks() = runBlocking {
        ScheduleTestDatabase().use { fixture ->
            with(fixture) {
                addTable("table")
                val conversion = conversion(StyleSettingsRepository(TestDataStore(palette(2))))
                val imported = ImportCourseJsonModel(
                    id = "negative", name = "Same", teacher = "", position = "", day = 1,
                    startSection = 1, endSection = 1, weeks = listOf(1, 1, 2), color = -1
                )
                conversion.importCourseTableFromJson("table", CourseTableImportModel(listOf(
                    imported, imported.copy(id = "exact", color = 1), imported.copy(id = "too-large", color = 2)
                )), createRecoveryPoint = false, preserveExistingColors = false)

                assertEquals(1, db.courseDao().getCourseWithWeeksById("exact")?.course?.colorInt)
                for (id in listOf("negative", "too-large")) {
                    val saved = db.courseDao().getCourseWithWeeksById(id)!!
                    assertTrue(saved.course.colorInt in 0..1)
                    assertEquals(listOf(1, 2), saved.weeks.map { it.weekNumber }.sorted())
                }
            }
        }
    }

    @Test
    fun fullRestoreUsesIncomingPaletteAndRetainsSnapshotsForEveryExistingTable() = runBlocking {
        ScheduleTestDatabase().use { fixture ->
            with(fixture) {
                val tableIds = (1..12).map { "old-$it" }
                tableIds.forEach { addTable(it) }
                val style = StyleSettingsRepository(TestDataStore(palette(1)))

                backup(style).restoreFullSoftwareBackup(packageWithPalette(4)).getOrThrow()

                val colors = db.courseDao().getCoursesByTableIdOnce("restored").associate { it.id to it.colorInt }
                assertEquals(3, colors["valid"])
                assertTrue(colors.getValue("invalid") in 0..3)
                assertEquals(4, style.getStyleOnce().courseColorMaps.size)
                recoveryStore.refresh()
                assertEquals(tableIds.toSet(), recoveryStore.points.value.map { it.tableId }.toSet())
                recoveryStore.points.value.forEach { assertEquals(it, recoveryStore.load(it.id)) }
            }
        }
    }

    @Test
    fun styleWriteFailureReportsThatCoursesWereAlreadyRestored() = runBlocking {
        ScheduleTestDatabase().use { fixture ->
            with(fixture) {
                addTable("old")
                val writeFailure = IllegalStateException("style storage unavailable")
                val originalStyle = TestDataStore(palette(1))
                val failingStore = object : DataStore<ScheduleGridStyleProto> by originalStyle {
                    override suspend fun updateData(
                        transform: suspend (ScheduleGridStyleProto) -> ScheduleGridStyleProto
                    ): ScheduleGridStyleProto = throw writeFailure
                }

                val error = assertNotNull(backup(StyleSettingsRepository(failingStore))
                    .restoreFullSoftwareBackup(packageWithPalette(4)).exceptionOrNull())
                assertEquals(writeFailure, error.cause)
                assertContains(error.message.orEmpty(), "课表已恢复，但样式恢复失败（style storage unavailable）")
                assertEquals(setOf("valid", "invalid"), db.courseDao().getCoursesByTableIdOnce("restored").map { it.id }.toSet())
                assertEquals("old", recoveryStore.points.value.single().tableId)
            }
        }
    }

    private fun packageWithPalette(size: Int): AppBackupPackage {
        val valid = ExportCourseJsonModel(
            id = "valid", name = "valid", teacher = "", position = "", day = 1,
            startSection = 1, endSection = 1, color = size - 1, weeks = listOf(1), remark = null
        )
        val model = CourseTableExportModel(
            listOf(valid, valid.copy(id = "invalid", name = "invalid", color = size)),
            emptyList(),
            CourseConfigJsonModel()
        )
        val course = TotalAppBackupEnvelope(1L, 1, "restored", listOf(SingleTablePack("restored", "restored", 1L, model)))
        val style = StyleBackupEnvelope(1L, 1, ScheduleGridStyleProto.ADAPTER.encode(palette(size)))
        return AppBackupPackage(
            // 即使备份列表先列出样式，课表也使用目标色板，样式应用安排在课表之后。
            BackupMeta(1L, 1, "test", listOf(ModuleInfo("style", 1), ModuleInfo("course", 1))),
            mapOf(
                "course" to CourseImportExport.cbor.encodeToByteArray(TotalAppBackupEnvelope.serializer(), course),
                "style" to CourseImportExport.cbor.encodeToByteArray(StyleBackupEnvelope.serializer(), style)
            )
        )
    }
}
