package com.xingheyuzhuan.shiguangschedule.data.repository

import com.xingheyuzhuan.shiguangschedule.data.model.CourseImportExport
import com.xingheyuzhuan.shiguangschedule.data.model.CourseImportExport.CourseTableExportModel
import com.xingheyuzhuan.shiguangschedule.data.model.CourseImportExport.CourseConfigJsonModel
import com.xingheyuzhuan.shiguangschedule.data.model.CourseImportExport.ExportCourseJsonModel
import com.xingheyuzhuan.shiguangschedule.data.model.CourseImportExport.TimeSlotJsonModel
import com.xingheyuzhuan.shiguangschedule.data.model.CourseImportExport.TotalAppBackupEnvelope
import com.xingheyuzhuan.shiguangschedule.data.model.CourseImportExport.SingleTablePack
import kotlinx.serialization.ExperimentalSerializationApi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith

class CourseImportSafetyTest {
    private fun table() = CourseTableExportModel(
        courses = listOf(ExportCourseJsonModel(id = "course", name = "测试课", teacher = "", position = "南6116", day = 1,
            startSection = 1, endSection = 1, color = 0, weeks = listOf(7), isCustomTime = true,
            customStartTime = "10:00", customEndTime = "11:40", remark = "保留备注")),
        timeSlots = listOf(TimeSlotJsonModel(1, "10:00", "11:40")),
        config = CourseConfigJsonModel(semesterStartDate = "2026-09-01", showWeekends = true)
    )
    private fun envelope() = TotalAppBackupEnvelope(0, 1, "table", listOf(SingleTablePack("table", "课表", 0, table())))

    @Test fun 有效错峰课程通过校验且保留备注与周末设置() {
        val model = table().toImportModel()
        validateCourseImport(model)
        assertEquals(true, model.config?.showWeekends)
        assertEquals("保留备注", model.courses.single().remark)
    }
    @Test fun 旧JSON没有周末字段时仍可读取() {
        val old = CourseImportExport.json.decodeFromString(CourseConfigJsonModel.serializer(), "{\"semesterStartDate\":\"2026-09-01\"}")
        assertEquals(null, old.showWeekends)
    }
    @Test fun 重复课程编号会在替换数据前被拒绝() {
        val model = table().toImportModel()
        assertFailsWith<IllegalArgumentException> { validateCourseImport(model.copy(courses = model.courses + model.courses)) }
    }
    @Test fun 无效星期周次自定义时间和学期配置被拒绝() {
        val model = table().toImportModel()
        for (course in listOf(model.courses[0].copy(day = 8), model.courses[0].copy(weeks = listOf(0)),
            model.courses[0].copy(customEndTime = "09:00"))) {
            assertFails { validateCourseImport(model.copy(courses = listOf(course))) }
        }
        assertFails { validateCourseImport(model.copy(config = model.config!!.copy(semesterStartDate = "2026-99-01"))) }
        assertFails { validateCourseImport(model.copy(config = model.config!!.copy(semesterTotalWeeks = 0))) }
    }
    @Test fun 错误作息顺序和普通课程节次被拒绝() {
        val model = table().toImportModel()
        assertFails { validateCourseImport(model.copy(timeSlots = listOf(TimeSlotJsonModel(2, "10:00", "11:40")))) }
        assertFails { validateCourseImport(model.copy(courses = listOf(model.courses[0].copy(isCustomTime = false, startSection = 3, endSection = 2)))) }
    }
    @Test fun 空备份重复课表和跨表重复课程编号均被拒绝() {
        val backup = envelope()
        validateCourseBackup(backup)
        assertFails { validateCourseBackup(backup.copy(allTables = emptyList())) }
        assertFails { validateCourseBackup(backup.copy(allTables = backup.allTables + backup.allTables)) }
        assertFails { validateCourseBackup(backup.copy(allTables = backup.allTables + backup.allTables[0].copy(tableId = "other"))) }
    }
    @OptIn(ExperimentalSerializationApi::class)
    @Test fun 模块丢失或损坏不能伪装成恢复成功() {
        val meta = BackupMeta(0, 125, "9.35", listOf(ModuleInfo("course", 1)))
        assertFails { validateBackupPackage(AppBackupPackage(meta, emptyMap())) }
        assertFails { validateBackupPackage(AppBackupPackage(meta, mapOf("course" to byteArrayOf(1, 2)))) }
        val courseBytes = CourseImportExport.cbor.encodeToByteArray(TotalAppBackupEnvelope.serializer(), envelope())
        validateBackupPackage(AppBackupPackage(meta, mapOf("course" to courseBytes)))
        val corruptStyle = AppBackupPackage(meta.copy(modules = meta.modules + ModuleInfo("style", 1)),
            mapOf("course" to courseBytes, "style" to byteArrayOf(1)))
        assertFails { validateBackupPackage(corruptStyle) }
    }
}
