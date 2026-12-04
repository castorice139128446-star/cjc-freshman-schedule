package com.xingheyuzhuan.shiguangschedule.data.repository

import com.xingheyuzhuan.shiguangschedule.data.db.main.CourseTable
import com.xingheyuzhuan.shiguangschedule.data.db.main.CourseTableDao
import com.xingheyuzhuan.shiguangschedule.data.db.main.MainAppDatabase
import androidx.room3.withWriteTransaction
import com.xingheyuzhuan.shiguangschedule.data.model.CourseImportExport
import com.xingheyuzhuan.shiguangschedule.data.model.CourseImportExport.SingleTablePack
import com.xingheyuzhuan.shiguangschedule.data.model.CourseImportExport.TotalAppBackupEnvelope
import com.xingheyuzhuan.shiguangschedule.data.model.schedule_style.ScheduleGridStyleProto
import com.xingheyuzhuan.shiguangschedule.data.model.toCompose
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.getString
import org.koin.core.annotation.Named
import org.koin.core.annotation.Single
import shiguangschedule.shared.generated.resources.Res
import shiguangschedule.shared.generated.resources.backup_err_corrupted
import shiguangschedule.shared.generated.resources.backup_err_empty
import shiguangschedule.shared.generated.resources.backup_err_version_too_new
import kotlin.time.Clock

/**
 * 模块化备份定义
 */
enum class BackupModule(val key: String) {
    COURSE("course"),
    STYLE("style")
}

/**
 * 各模块的物理隔离载体
 */
data class AppBackupPackage(
    val meta: BackupMeta,
    val payloadMap: Map<String, ByteArray>
)

@Serializable
data class BackupMeta(
    val backupTimestamp: Long,
    val appVersionCode: Int,
    val appVersionName: String,
    val modules: List<ModuleInfo>
)

@Serializable
data class ModuleInfo(
    val key: String,
    val schemaVersion: Int
)

/** 课表模块已提交，随后写入样式失败。 */
internal class StyleRestoreException(cause: Throwable) : IllegalStateException(
    "课表已恢复，但样式恢复失败（${cause.message ?: cause}）",
    cause
) {
    val reason: String = cause.message ?: cause.toString()
}

/**
 * 备份与恢复的中央总仓库（KMP 共享层）
 * 职责：调度各业务模块的原子化备份与恢复，确保全软件数据的一致性与扩展性。
 */
@Single
class BackupRepository(
    @Named("AppVersionCode") private val appVersionCode: Int,
    @Named("AppVersionName") private val appVersionName: String,
    private val courseTableDao: CourseTableDao,
    private val courseTableRepository: CourseTableRepository,
    private val courseConversionRepository: CourseConversionRepository,
    private val appSettingsRepository: AppSettingsRepository,
    private val styleSettingsRepository: StyleSettingsRepository,
    private val database: MainAppDatabase,
    private val recoveryStore: CourseRecoveryStore
) {

    /**
     * 构建全软件多模块统一内存备份包
     */
    suspend fun createFullSoftwareBackup(modules: List<BackupModule>): AppBackupPackage? = withContext(Dispatchers.IO) {
        try {
            val payloadMap = mutableMapOf<String, ByteArray>()
            val moduleInfos = mutableListOf<ModuleInfo>()

            modules.forEach { module ->
                when (module) {
                    BackupModule.COURSE -> {
                        (exportAllCourseTablesCbor() ?: error("无法完整备份课表")).let {
                            payloadMap[module.key] = it
                            moduleInfos.add(ModuleInfo(module.key, CourseImportExport.COURSE_SCHEMA_VERSION))
                        }
                    }
                    BackupModule.STYLE -> {
                        (exportAppStyleBytes() ?: error("无法完整备份样式")).let {
                            payloadMap[module.key] = it
                            moduleInfos.add(ModuleInfo(module.key, StyleSettingsRepository.STYLE_SCHEMA_VERSION))
                        }
                    }
                }
            }

            if (payloadMap.isEmpty()) return@withContext null

            AppBackupPackage(
                meta = BackupMeta(
                    backupTimestamp = Clock.System.now().toEpochMilliseconds(),
                    appVersionCode = appVersionCode,
                    appVersionName = appVersionName,
                    modules = moduleInfos
                ),
                payloadMap = payloadMap
            )
        } catch (e: Exception) {
            null
        }
    }

    /**
     * 原子化分发恢复网关
     */
    suspend fun restoreFullSoftwareBackup(backupPackage: AppBackupPackage): Result<Unit> =
        recoveryStore.protectDuringRestore { restoreBackupModules(backupPackage) }

    @OptIn(ExperimentalSerializationApi::class)
    private suspend fun restoreBackupModules(backupPackage: AppBackupPackage): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            // 所有模块先解码校验，避免先覆盖课表后才发现样式已损坏。
            try {
                validateBackupPackage(backupPackage)
            } catch (_: Exception) {
                return@withContext Result.failure(IllegalArgumentException(BACKUP_VALIDATION_ERROR))
            }
            val modules = backupPackage.meta.modules.map { it.key }
            val styleData = backupPackage.payloadMap[BackupModule.STYLE.key]?.takeIf { BackupModule.STYLE.key in modules }
            val courseData = backupPackage.payloadMap[BackupModule.COURSE.key]?.takeIf { BackupModule.COURSE.key in modules }
            if (courseData != null) {
                val targetColorSize = styleData?.let { bytes ->
                    val envelope = CourseImportExport.cbor.decodeFromByteArray(StyleBackupEnvelope.serializer(), bytes)
                    ScheduleGridStyleProto.ADAPTER.decode(envelope.styleProtoBytes).toCompose().courseColorMaps.size
                }
                val courseResult = restoreCourseModule(courseData, targetColorSize)
                if (courseResult.isFailure) return@withContext courseResult
            }
            if (styleData != null) {
                val styleResult = restoreAppStyleBytes(styleData)
                val failure = styleResult.exceptionOrNull()
                if (failure is CancellationException) throw failure
                if (failure != null && courseData != null) {
                    return@withContext Result.failure(StyleRestoreException(failure))
                }
                return@withContext styleResult
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // 1. 课表核心业务通道

    @OptIn(ExperimentalSerializationApi::class)
    suspend fun exportAllCourseTablesCbor(): ByteArray? = withContext(Dispatchers.IO) {
        try {
            val allTablesFromDb = courseTableRepository.getAllCourseTables().first()
            if (allTablesFromDb.isEmpty()) return@withContext null
            val appSettings = appSettingsRepository.getAppSettingsOnce()

            val tablePacks = allTablesFromDb.map { table ->
                val exportModel = courseConversionRepository.exportCourseTableToJson(table.id) ?: error("无法完整读取课表")
                SingleTablePack(table.id, table.name, table.createdAt, exportModel)
            }

            val envelope = TotalAppBackupEnvelope(
                backupTimestamp = Clock.System.now().toEpochMilliseconds(),
                appVersionCode = CourseImportExport.COURSE_SCHEMA_VERSION,
                currentCourseTableId = appSettings.currentCourseTableId,
                allTables = tablePacks
            )

            CourseImportExport.cbor.encodeToByteArray(TotalAppBackupEnvelope.serializer(), envelope)
        } catch (e: Exception) {
            null
        }
    }

    suspend fun restoreAllCourseTablesCbor(cborBytes: ByteArray): Result<Unit> =
        recoveryStore.protectDuringRestore { restoreCourseModule(cborBytes, targetColorSize = null) }

    @OptIn(ExperimentalSerializationApi::class)
    private suspend fun restoreCourseModule(
        cborBytes: ByteArray,
        targetColorSize: Int?
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            if (cborBytes.isEmpty()) {
                return@withContext Result.failure(IllegalArgumentException(getString(Res.string.backup_err_empty)))
            }

            val envelope = try {
                CourseImportExport.cbor.decodeFromByteArray(TotalAppBackupEnvelope.serializer(), cborBytes)
            } catch (_: Exception) {
                return@withContext Result.failure(IllegalStateException(getString(Res.string.backup_err_corrupted)))
            }

            if (envelope.appVersionCode > CourseImportExport.COURSE_SCHEMA_VERSION) {
                return@withContext Result.failure(IllegalStateException(getString(Res.string.backup_err_version_too_new)))
            }

            validateCourseBackup(envelope)
            database.withWriteTransaction {
                val existing = courseTableRepository.getAllCourseTables().first()
                val previousConfigs = existing.associate { it.id to appSettingsRepository.getCourseConfigOnce(it.id) }
                courseConversionRepository.captureRecoveryPoints(existing, "恢复备份前")
                existing.forEach { courseTableDao.delete(it) }
                envelope.allTables.forEach { pack ->
                    courseTableDao.insert(CourseTable(pack.tableId, pack.tableName, pack.createdAt))
                    val model = pack.tableData.toImportModel()
                    val config = model.config?.copy(showWeekends = model.config.showWeekends ?: previousConfigs[pack.tableId]?.showWeekends ?: true)
                    courseConversionRepository.importCourseTableFromJson(pack.tableId, model.copy(config = config),
                        createRecoveryPoint = false, preserveExistingColors = false, targetColorSize = targetColorSize)
                }
            }

            val backupTargetTableId = envelope.currentCourseTableId
            val finalTableId = if (envelope.allTables.any { it.tableId == backupTargetTableId }) {
                backupTargetTableId
            } else {
                envelope.allTables.firstOrNull()?.tableId ?: ""
            }

            val currentSettings = appSettingsRepository.getAppSettingsOnce()
            appSettingsRepository.insertOrUpdateAppSettings(currentSettings.copy(currentCourseTableId = finalTableId))

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // 2. 个性化样式核心业务通道

    /**
     * 导出样式独立通道
     */
    @OptIn(ExperimentalSerializationApi::class)
    suspend fun exportAppStyleBytes(): ByteArray? = withContext(Dispatchers.IO) {
        try {
            val rawProtoBytes = styleSettingsRepository.exportRawStyleBytes()
            val envelope = StyleBackupEnvelope(
                backupTimestamp = Clock.System.now().toEpochMilliseconds(),
                appVersionCode = StyleSettingsRepository.STYLE_SCHEMA_VERSION,
                styleProtoBytes = rawProtoBytes
            )
            CourseImportExport.cbor.encodeToByteArray(StyleBackupEnvelope.serializer(), envelope)
        } catch (e: Exception) {
            null
        }
    }

    /**
     * 样式恢复独立通道
     */
    @OptIn(ExperimentalSerializationApi::class)
    suspend fun restoreAppStyleBytes(styleBytes: ByteArray): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            if (styleBytes.isEmpty()) {
                return@withContext Result.failure(IllegalArgumentException(getString(Res.string.backup_err_empty)))
            }

            val envelope = try {
                CourseImportExport.cbor.decodeFromByteArray(StyleBackupEnvelope.serializer(), styleBytes)
            } catch (_: Exception) {
                return@withContext Result.failure(IllegalStateException(getString(Res.string.backup_err_corrupted)))
            }

            if (envelope.appVersionCode > StyleSettingsRepository.STYLE_SCHEMA_VERSION) {
                return@withContext Result.failure(IllegalStateException(getString(Res.string.backup_err_version_too_new)))
            }

            val migratedProtoBytes = if (envelope.appVersionCode < StyleSettingsRepository.STYLE_SCHEMA_VERSION) {
                envelope.styleProtoBytes
            } else {
                envelope.styleProtoBytes
            }
            styleSettingsRepository.restoreRawStyleBytes(migratedProtoBytes)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
