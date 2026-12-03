package com.xingheyuzhuan.shiguangschedule.data.repository

import androidx.room3.withWriteTransaction
import com.xingheyuzhuan.shiguangschedule.data.db.main.CourseTableConfig
import com.xingheyuzhuan.shiguangschedule.data.db.main.CourseTableConfigDao
import com.xingheyuzhuan.shiguangschedule.data.db.main.CourseTableDao
import com.xingheyuzhuan.shiguangschedule.data.db.main.MainAppDatabase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.datetime.LocalDate
import org.koin.core.annotation.Single

data class ImportedSemester(
    val tableId: String,
    val tableName: String,
    val startDate: LocalDate?
)

/** Kept above navigation so the prompt survives leaving the import WebView. */
@Single
class ImportSemesterSetup(
    private val database: MainAppDatabase,
    private val courseTableDao: CourseTableDao,
    private val configDao: CourseTableConfigDao
) {
    private val _pending = MutableStateFlow<ImportedSemester?>(null)
    val pending = _pending.asStateFlow()

    suspend fun request(tableId: String) {
        val table = courseTableDao.getCourseTableById(tableId) ?: return
        val date = configDao.getConfigOnce(tableId)?.semesterStartDate
            ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        _pending.value = ImportedSemester(table.id, table.name, date)
    }

    fun dismiss(request: ImportedSemester) {
        _pending.compareAndSet(request, null)
    }

    suspend fun confirm(request: ImportedSemester, date: LocalDate) {
        database.withWriteTransaction {
            checkNotNull(courseTableDao.getCourseTableById(request.tableId))
            val config = configDao.getConfigOnce(request.tableId)
                ?: CourseTableConfig(courseTableId = request.tableId)
            configDao.insertOrUpdate(config.copy(semesterStartDate = date.toString()))
        }
        dismiss(request)
    }
}
