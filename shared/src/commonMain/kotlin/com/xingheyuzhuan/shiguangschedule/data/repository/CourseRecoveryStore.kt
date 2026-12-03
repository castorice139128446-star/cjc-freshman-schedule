package com.xingheyuzhuan.shiguangschedule.data.repository

import com.xingheyuzhuan.shiguangschedule.data.db.main.CourseTable
import com.xingheyuzhuan.shiguangschedule.data.model.CourseImportExport
import com.xingheyuzhuan.shiguangschedule.data.model.CourseImportExport.CourseTableExportModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import okio.FileSystem
import okio.Path
import org.koin.core.annotation.Named
import org.koin.core.annotation.Single
import kotlin.time.Clock
import kotlin.uuid.Uuid
import kotlin.uuid.ExperimentalUuidApi

@Serializable
data class CourseRecoveryPoint(
    val id: String,
    val createdAt: Long,
    val tableId: String,
    val tableName: String,
    val tableCreatedAt: Long,
    val reason: String,
    val data: CourseTableExportModel,
    val schemaVersion: Int = 1
)

/** 仅保存课表数据，不包含教务密码；恢复点保存在应用私有目录，最多保留十份。 */
@Single
class CourseRecoveryStore(private val fileSystem: FileSystem, @Named("FilesDir") filesDir: Path) {
    private val directory = filesDir / "course_recovery"
    private val mutex = Mutex()
    private val _points = MutableStateFlow<List<CourseRecoveryPoint>>(emptyList())
    val points = _points.asStateFlow()
    private val idPattern = Regex("[0-9a-f-]{36}")

    private fun readPoints(): List<CourseRecoveryPoint> = fileSystem.listOrNull(directory).orEmpty()
        .filter { it.name.endsWith(".json") && idPattern.matches(it.name.removeSuffix(".json")) }
        .mapNotNull { file -> runCatching {
            CourseImportExport.json.decodeFromString(CourseRecoveryPoint.serializer(), fileSystem.read(file) { readUtf8() })
                .also { require(it.schemaVersion == 1 && file.name == "${it.id}.json") }
        }.getOrNull() }
        .sortedWith(compareByDescending<CourseRecoveryPoint> { it.createdAt }.thenBy { it.id })

    suspend fun refresh() = withContext(Dispatchers.IO) { mutex.withLock { _points.value = readPoints() } }

    @OptIn(ExperimentalUuidApi::class)
    suspend fun save(table: CourseTable, data: CourseTableExportModel, reason: String) = withContext(Dispatchers.IO) {
        mutex.withLock {
            fileSystem.createDirectories(directory)
            val createdAt = maxOf(Clock.System.now().toEpochMilliseconds(), (readPoints().firstOrNull()?.createdAt ?: 0L) + 1L)
            val point = CourseRecoveryPoint(Uuid.random().toString(), createdAt,
                table.id, table.name, table.createdAt, reason, data)
            val temporary = directory / "${point.id}.tmp"
            val destination = directory / "${point.id}.json"
            try {
                fileSystem.write(temporary) { writeUtf8(CourseImportExport.json.encodeToString(CourseRecoveryPoint.serializer(), point)) }
                fileSystem.atomicMove(temporary, destination)
            } finally { fileSystem.delete(temporary, mustExist = false) }
            val all = readPoints()
            all.drop(10).forEach { fileSystem.delete(directory / "${it.id}.json") }
            _points.value = all.take(10)
            point
        }
    }

    suspend fun load(id: String): CourseRecoveryPoint = withContext(Dispatchers.IO) {
        require(idPattern.matches(id)) { "恢复点编号无效" }
        mutex.withLock {
            val point = CourseImportExport.json.decodeFromString(CourseRecoveryPoint.serializer(),
                fileSystem.read(directory / "$id.json") { readUtf8() })
            require(point.id == id && point.schemaVersion == 1) { "恢复点版本或内容无效" }
            point
        }
    }
}
