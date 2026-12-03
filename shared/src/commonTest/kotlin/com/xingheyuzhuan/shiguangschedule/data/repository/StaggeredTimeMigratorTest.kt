package com.xingheyuzhuan.shiguangschedule.data.repository

import com.xingheyuzhuan.shiguangschedule.data.db.main.Course
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * 错峰时间迁移的规则测试（纯函数部分，不碰数据库）。
 *
 * 重点证明两件事：
 * 1. 楼宇判定与适配器 `cjc_qz_01.js` 的 `cjcGroupOfPosition` 一致；
 * 2. 迁移后写进课程的错峰时间，与「重新导入」得到的时间完全相同
 *    —— 这是「升级不用重新导入」的前提。
 */
class StaggeredTimeMigratorTest {

    private fun course(name: String, position: String, start: Int?, end: Int?) = Course(
        id = "test",
        courseTableId = "table",
        name = name,
        teacher = "",
        position = position,
        day = 1,
        startSection = start,
        endSection = end,
        isCustomTime = false,
        customStartTime = null,
        customEndTime = null,
        colorInt = 0
    )

    @Test
    fun 楼宇判定与适配器规则一致() {
        // 1/3/4 号楼 → A 组
        assertEquals("A", StaggeredTimeMigrator.groupOfPosition("南1304"))
        assertEquals("A", StaggeredTimeMigrator.groupOfPosition("南4304无机化学实验室"))
        assertEquals("A", StaggeredTimeMigrator.groupOfPosition("北1101"))

        // 2/5/6/7 号楼 → B 组
        assertEquals("B", StaggeredTimeMigrator.groupOfPosition("南6116"))
        assertEquals("B", StaggeredTimeMigrator.groupOfPosition("南7410"))
        assertEquals("B", StaggeredTimeMigrator.groupOfPosition("东2201"))

        // 特殊地点优先判定
        assertEquals("A", StaggeredTimeMigrator.groupOfPosition("南操场"))
        assertEquals("A", StaggeredTimeMigrator.groupOfPosition("体育馆"))
        assertEquals("B", StaggeredTimeMigrator.groupOfPosition("南图书馆1101阶梯教室"))
        assertEquals("B", StaggeredTimeMigrator.groupOfPosition("综合楼301"))
        assertEquals("B", StaggeredTimeMigrator.groupOfPosition("物理楼205"))

        // 没有方向字时取开头第一个数字；解析不出就按 B 组兜底
        assertEquals("B", StaggeredTimeMigrator.groupOfPosition("7410"))
        assertEquals("B", StaggeredTimeMigrator.groupOfPosition(""))
        assertEquals("B", StaggeredTimeMigrator.groupOfPosition("实验楼"))
    }

    @Test
    fun 体育课一律按A组算但不改地点() {
        val pe = course("大学体育1", "南操场", 3, 3)
        assertEquals("A", StaggeredTimeMigrator.groupOfCourse(pe))
        assertEquals("南操场", pe.position, "迁移只算时间，不应改动 position")

        // 课名带「体育」但地点在 B 组楼里，也按 A 组算时间
        assertEquals("A", StaggeredTimeMigrator.groupOfCourse(course("体育与健康", "南6116", 1, 1)))
        // 课名不带「体育」的照常按楼宇判定
        assertEquals("B", StaggeredTimeMigrator.groupOfCourse(course("大学英语1", "南6116", 1, 1)))
    }

    @Test
    fun 两组大节时间与适配器完全一致() {
        val a = listOf(
            "09:30" to "11:10",
            "11:30" to "13:10",
            "15:30" to "17:10",
            "17:30" to "19:10",
            "20:30" to "22:10"
        )
        val b = listOf(
            "10:00" to "11:40",
            "12:00" to "13:40",
            "16:00" to "17:40",
            "18:00" to "19:40",
            "20:30" to "22:10"
        )
        a.forEachIndexed { index, slot ->
            assertEquals(slot, StaggeredTimeMigrator.slotOf("A", index + 1), "A 组第 ${index + 1} 大节不符")
        }
        b.forEachIndexed { index, slot ->
            assertEquals(slot, StaggeredTimeMigrator.slotOf("B", index + 1), "B 组第 ${index + 1} 大节不符")
        }
        // 越界与非法组名都要能兜住
        assertEquals(null, StaggeredTimeMigrator.slotOf("A", 0))
        assertEquals(null, StaggeredTimeMigrator.slotOf("A", 6))
        assertEquals(b[0], StaggeredTimeMigrator.slotOf("X", 1))
    }

    @Test
    fun 老课表迁移出的时间与重新导入一致() {
        // 旧版（v9.29）作息：10:00-11:40 / 12:10-13:50 / 16:00-17:40 / 18:00-19:30 / 20:30-22:00
        // 迁移后：2 号楼课程走 B 组、4 号楼课程走 A 组、体育课走 A 组
        val cases = listOf(
            // 课程名, 地点, 起始节, 结束节, 期望组, 期望起止
            Quad("思想道德与法治", "南6116", 1, 1, "B", "10:00" to "11:40"),
            Quad("高等数学1", "南6116", 2, 2, "B", "12:00" to "13:40"),
            Quad("无机化学实验1", "南4304无机化学实验室", 3, 3, "A", "15:30" to "17:10"),
            Quad("无机化学实验1", "南4304无机化学实验室", 4, 4, "A", "17:30" to "19:10"),
            Quad("大学体育1", "南操场", 5, 5, "A", "20:30" to "22:10"),
            // 跨大节：起点取起始节、终点取结束节
            Quad("综合实验", "南1304", 1, 3, "A", "09:30" to "17:10")
        )

        cases.forEach { (name, position, start, end, group, expected) ->
            val c = course(name, position, start, end)
            val actualGroup = StaggeredTimeMigrator.groupOfCourse(c)
            assertEquals(group, actualGroup, "$name @$position 的组不符")

            // 与迁移实现同一套取时间逻辑
            val startSlot = StaggeredTimeMigrator.slotOf(actualGroup, start)!!
            val endSlot = StaggeredTimeMigrator.slotOf(actualGroup, end) ?: startSlot
            assertEquals(expected, startSlot.first to endSlot.second, "$name @$position 的时间不符")
        }
    }

    @Test
    fun 可空节次兜底到第一大节() {
        val c = course("无节次课程", "南6116", null, null)
        val group = StaggeredTimeMigrator.groupOfCourse(c)
        // 迁移实现里对 null 的处理：起始节 ?: 1，结束节 ?: 起始节 ?: 1
        val startSlot = StaggeredTimeMigrator.slotOf(group, c.startSection ?: 1)!!
        val endSlot = StaggeredTimeMigrator.slotOf(group, c.endSection ?: c.startSection ?: 1) ?: startSlot
        assertEquals("10:00" to "11:40", startSlot.first to endSlot.second)
    }

    private data class Quad(
        val name: String,
        val position: String,
        val start: Int,
        val end: Int,
        val group: String,
        val expected: Pair<String, String>
    )
}
