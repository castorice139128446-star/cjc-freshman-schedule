package com.xingheyuzhuan.shiguangschedule.data.repository

import com.xingheyuzhuan.shiguangschedule.data.db.main.CourseTable
import com.xingheyuzhuan.shiguangschedule.data.model.CourseImportExport
import com.xingheyuzhuan.shiguangschedule.data.model.CourseImportExport.CourseTableExportModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.NonCancellable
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

/** 仅保存课表数据，不包含教务密码；恢复点保存在应用私有目录；通常保留十份，全量恢复可一次保留更多。 */
@Single
class CourseRecoveryStore(private val fileSystem: FileSystem, @Named("FilesDir") filesDir: Path) {
    private val directory = filesDir / "course_recovery"
    private val mutex = Mutex()
    private val _points = MutableStateFlow<List<CourseRecoveryPoint>>(emptyList())
    val points = _points.asStateFlow()
    private val idPattern = Regex("[0-9a-f-]{36}")
    private var activeRestores = 0
    private val protectedPointIds = mutableSetOf<String>()

    internal suspend fun <T> protectDuringRestore(restore: suspend () -> T): T {
        mutex.withLock { activeRestores++ }
        try {
            return restore()
        } finally {
            withContext(NonCancellable) {
                mutex.withLock {
                    activeRestores--
                    if (activeRestores == 0) protectedPointIds.clear()
                }
            }
        }
    }

    private fun readPoints(): List<CourseRecoveryPoint> = fileSystem.listOrNull(directory).orEmpty()
        .filter { it.name.endsWith(".json") && idPattern.matches(it.name.removeSuffix(".json")) }
        .mapNotNull { file -> runCatching {
            CourseImportExport.json.decodeFromString(CourseRecoveryPoint.serializer(), fileSystem.read(file) { readUtf8() })
                .also { require(it.schemaVersion == 1 && file.name == "${it.id}.json") }
        }.getOrNull() }
        .sortedWith(compareByDescending<CourseRecoveryPoint> { it.createdAt }.thenBy { it.id })

    suspend fun refresh() = withContext(Dispatchers.IO) { mutex.withLock { _points.value = readPoints() } }

    suspend fun save(table: CourseTable, data: CourseTableExportModel, reason: String): CourseRecoveryPoint =
        savePoints(listOf(table to data), reason, protectBatch = false).single()

    internal suspend fun saveAll(
        snapshots: List<Pair<CourseTable, CourseTableExportModel>>,
        reason: String
    ): List<CourseRecoveryPoint> = savePoints(snapshots, reason, protectBatch = true)

    @OptIn(ExperimentalUuidApi::class)
    private suspend fun savePoints(
        snapshots: List<Pair<CourseTable, CourseTableExportModel>>,
        reason: String,
        protectBatch: Boolean
    ): List<CourseRecoveryPoint> = withContext(Dispatchers.IO) {
        if (snapshots.isEmpty()) return@withContext emptyList()
        mutex.withLock {
            fileSystem.createDirectories(directory)
            val existing = readPoints()
            val createdAt = maxOf(Clock.System.now().toEpochMilliseconds(), (existing.firstOrNull()?.createdAt ?: 0L) + 1L)
            val saved = snapshots.mapIndexed { index, (table, data) ->
                val point = CourseRecoveryPoint(Uuid.random().toString(), createdAt + index,
                    table.id, table.name, table.createdAt, reason, data)
                val temporary = directory / "${point.id}.tmp"
                val destination = directory / "${point.id}.json"
                try {
                    fileSystem.write(temporary) {
                        writeUtf8(CourseImportExport.json.encodeToString(CourseRecoveryPoint.serializer(), point))
                    }
                    fileSystem.atomicMove(temporary, destination)
                } finally {
                    fileSystem.delete(temporary, mustExist = false)
                }
                if (protectBatch && activeRestores > 0) protectedPointIds += point.id
                point
            }
            // 同一轮全量恢复的所有快照一起写入和裁剪。
            val all = saved.asReversed() + existing
            val limit = maxOf(10, saved.size)
            val (protected, expired) = all.drop(limit).partition { it.id in protectedPointIds }
            expired.forEach { fileSystem.delete(directory / "${it.id}.json") }
            _points.value = all.take(limit) + protected
            saved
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
