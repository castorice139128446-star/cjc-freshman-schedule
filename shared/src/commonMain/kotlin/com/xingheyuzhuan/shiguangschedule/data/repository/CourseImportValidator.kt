package com.xingheyuzhuan.shiguangschedule.data.repository

import com.xingheyuzhuan.shiguangschedule.data.model.CourseImportExport.CourseTableImportModel
import com.xingheyuzhuan.shiguangschedule.data.model.CourseImportExport
import com.xingheyuzhuan.shiguangschedule.data.model.CourseImportExport.CourseTableExportModel
import com.xingheyuzhuan.shiguangschedule.data.model.CourseImportExport.ImportCourseJsonModel
import com.xingheyuzhuan.shiguangschedule.data.model.schedule_style.ScheduleGridStyleProto
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

internal const val BACKUP_VALIDATION_ERROR = "备份不完整、已损坏或版本不兼容，原有数据未更改。"
private val importTimePattern = Regex("^(0[0-9]|1[0-9]|2[0-3]):[0-5][0-9]$")

/** 在删除现有数据之前完成所有输入校验。 */
internal fun validateCourseImport(model: CourseTableImportModel) {
    val ids = model.courses.mapNotNull { it.id }
    require(ids.all { it.isNotBlank() } && ids.distinct().size == ids.size) { "课程 ID 为空或重复" }
    model.courses.forEach { course ->
        require(course.name.isNotBlank()) { "课程名称不能为空" }
        require(course.day in 1..7 && course.weeks.all { it in 1..60 }) { "课程星期或周次无效" }
        if (course.isCustomTime) {
            val start = parseImportTime(requireNotNull(course.customStartTime) { "缺少开始时间" })
            val end = parseImportTime(requireNotNull(course.customEndTime) { "缺少结束时间" })
            require(start < end) { "开始时间必须早于结束时间" }
        } else {
            require(course.startSection != null && course.endSection != null &&
                course.startSection in 1..24 && course.endSection in course.startSection..24) { "课程节次无效" }
        }
    }
    var lastEnd: LocalTime? = null
    model.timeSlots.orEmpty().sortedBy { it.number }.forEachIndexed { index, slot ->
        val start = parseImportTime(slot.startTime)
        val end = parseImportTime(slot.endTime)
        require(slot.number == index + 1 && start < end && (lastEnd == null || start >= lastEnd!!)) { "作息编号、时间或顺序无效" }
        lastEnd = end
    }
    model.config?.let { config ->
        require(config.semesterTotalWeeks in 1..60 && config.firstDayOfWeek in 1..7) { "学期周数或每周首日无效" }
        require(config.defaultClassDuration in 1..1440 && config.defaultBreakDuration in 0..1440) { "课时长度无效" }
        config.semesterStartDate?.let { LocalDate.parse(it) }
    }
}

private fun parseImportTime(value: String): LocalTime {
    require(importTimePattern.matches(value)) { "时间格式错误" }
    return LocalTime.parse(value)
}

internal fun CourseTableExportModel.toImportModel() = CourseTableImportModel(
    courses.map { ImportCourseJsonModel(it.id, it.name, it.teacher, it.position, it.day,
        it.startSection, it.endSection, it.weeks, it.isCustomTime, it.customStartTime, it.customEndTime, it.color, it.remark) },
    timeSlots, config
)

internal fun validateCourseBackup(envelope: CourseImportExport.TotalAppBackupEnvelope) {
    require(envelope.appVersionCode in 1..CourseImportExport.COURSE_SCHEMA_VERSION) { "备份数据版本不兼容" }
    require(envelope.allTables.isNotEmpty()) { "备份没有课表，已取消恢复" }
    val tables = envelope.allTables
    require(tables.all { it.tableId.isNotBlank() && it.tableName.isNotBlank() } &&
        tables.map { it.tableId }.distinct().size == tables.size) { "备份课表编号为空或重复" }
    val courseIds = tables.flatMap { it.tableData.courses }.map { it.id }
    require(courseIds.distinct().size == courseIds.size) { "不同课表包含重复课程 ID" }
    tables.forEach { validateCourseImport(it.tableData.toImportModel()) }
}

@OptIn(ExperimentalSerializationApi::class)
internal fun validateBackupPackage(backup: AppBackupPackage) {
    val modules = backup.meta.modules
    require(modules.isNotEmpty() && modules.map { it.key }.distinct().size == modules.size) { "备份模块缺失或重复" }
    modules.forEach { module ->
        val bytes = backup.payloadMap[module.key] ?: error("备份缺少 ${module.key} 数据，已取消恢复")
        when (module.key) {
            BackupModule.COURSE.key -> {
                require(module.schemaVersion in 1..CourseImportExport.COURSE_SCHEMA_VERSION) { "课表备份版本不兼容" }
                validateCourseBackup(CourseImportExport.cbor.decodeFromByteArray(CourseImportExport.TotalAppBackupEnvelope.serializer(), bytes))
            }
            BackupModule.STYLE.key -> {
                require(module.schemaVersion in 1..StyleSettingsRepository.STYLE_SCHEMA_VERSION) { "样式备份版本不兼容" }
                val style = CourseImportExport.cbor.decodeFromByteArray(StyleBackupEnvelope.serializer(), bytes)
                require(style.appVersionCode in 1..StyleSettingsRepository.STYLE_SCHEMA_VERSION) { "样式备份版本不兼容" }
                ScheduleGridStyleProto.ADAPTER.decode(style.styleProtoBytes)
            }
            else -> error("备份包含不支持的模块：${module.key}")
        }
    }
}
