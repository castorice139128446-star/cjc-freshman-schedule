package com.xingheyuzhuan.shiguangschedule.ui.schedule

import com.xingheyuzhuan.shiguangschedule.data.db.main.Course
import com.xingheyuzhuan.shiguangschedule.data.repository.StaggeredTimeMigrator

/** 横向移动保留真实时间；按节次调整已识别的错峰课程时沿用其 A/B 组。 */
internal fun rescheduleCourseSections(course: Course, day: Int, start: Int, end: Int): Course {
    if (course.startSection == start && course.endSection == end) return course.copy(day = day)
    val group = StaggeredTimeMigrator.groupOfCourse(course)
    val oldStart = course.startSection?.let { StaggeredTimeMigrator.slotOf(group, it)?.first }
    val oldEnd = course.endSection?.let { StaggeredTimeMigrator.slotOf(group, it)?.second }
    val newStart = StaggeredTimeMigrator.slotOf(group, start)?.first
    val newEnd = StaggeredTimeMigrator.slotOf(group, end)?.second
    val staggered = course.isCustomTime && oldStart != null && oldEnd != null &&
        course.customStartTime == oldStart && course.customEndTime == oldEnd && newStart != null && newEnd != null
    return course.copy(
        day = day, startSection = start, endSection = end,
        isCustomTime = staggered, customStartTime = if (staggered) newStart else null,
        customEndTime = if (staggered) newEnd else null
    )
}
