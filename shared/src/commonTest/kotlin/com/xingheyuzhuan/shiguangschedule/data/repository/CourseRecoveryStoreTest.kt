package com.xingheyuzhuan.shiguangschedule.data.repository

import com.xingheyuzhuan.shiguangschedule.data.db.main.CourseTable
import com.xingheyuzhuan.shiguangschedule.data.model.CourseImportExport
import kotlinx.coroutines.runBlocking
import okio.FileSystem
import okio.SYSTEM
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertTrue

class CourseRecoveryStoreTest {
    private val fs = FileSystem.SYSTEM
    private val data = CourseImportExport.CourseTableExportModel(emptyList(), emptyList(),
        CourseImportExport.CourseConfigJsonModel(showWeekends = true))
    private val table = CourseTable("table", "测试课表", 0)

    private suspend fun withStore(block: suspend (CourseRecoveryStore, okio.Path) -> Unit) {
        val root = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "cjc-recovery-test-${Random.nextInt(100000, 999999)}"
        try { block(CourseRecoveryStore(fs, root), root) }
        finally {
            val child = root / "course_recovery"
            fs.listOrNull(child).orEmpty().forEach { fs.delete(it) }
            fs.delete(child, mustExist = false)
            fs.delete(root, mustExist = false)
        }
    }
    @Test fun 恢复点保存后可跨实例读取且保留设置() = runBlocking {
        withStore { store, root ->
            val point = store.save(table, data, "导入前")
            val reopened = CourseRecoveryStore(fs, root)
            reopened.refresh()
            assertEquals(point, reopened.load(point.id))
            assertEquals(true, reopened.points.value.single().data.config.showWeekends)
        }
    }
    @Test fun 只保留最近十份且最新恢复点不会被清理() = runBlocking {
        withStore { store, root ->
            var last: CourseRecoveryPoint? = null
            repeat(12) { last = store.save(table, data, "导入前 $it") }
            assertEquals(10, store.points.value.size)
            assertEquals(last, store.points.value.first())
            assertEquals(10, fs.list(root / "course_recovery").size)
        }
    }
    @Test fun 全量恢复期间其他保存不能淘汰本轮快照() = runBlocking {
        withStore { store, _ ->
            val batch = (1..12).map { table.copy(id = it.toString()) to data }
            store.protectDuringRestore {
                val snapshots = store.saveAll(batch, "恢复备份前")
                store.save(table, data, "导入前")
                snapshots.forEach { assertEquals(it, store.load(it.id)) }
            }
            store.save(table, data, "编辑前")
            assertEquals(10, store.points.value.size)
        }
    }
    @Test fun 损坏恢复点不可加载且不能用路径读取其他文件() = runBlocking {
        withStore { store, root ->
            val point = store.save(table, data, "导入前")
            fs.write(root / "course_recovery" / "${point.id}.json") { writeUtf8("broken") }
            assertFails { store.load(point.id) }
            assertFails { store.load("../other") }
            store.refresh()
            assertTrue(store.points.value.isEmpty())
        }
    }
}
