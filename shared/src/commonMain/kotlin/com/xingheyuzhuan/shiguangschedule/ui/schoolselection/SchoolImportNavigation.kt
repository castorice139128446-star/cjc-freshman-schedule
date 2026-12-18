package com.xingheyuzhuan.shiguangschedule.ui.schoolselection

import com.xingheyuzhuan.shiguangschedule.Destination
import com.xingheyuzhuan.shiguangschedule.data.repository.SchoolHistoryRepository
import com.xingheyuzhuan.shiguangschedule.data.repository.SchoolRepository
import school_index.Adapter
import school_index.AdapterCategory
import school_index.School

private val RELEVANT_IMPORT_CATEGORIES = setOf(
    AdapterCategory.BACHELOR_AND_ASSOCIATE,
    AdapterCategory.POSTGRADUATE,
    AdapterCategory.GENERAL_TOOL
)

internal fun buildAdapterWebViewDestination(
    resourceFolder: String,
    adapter: Adapter,
    autoImport: Boolean = false
): Destination.WebView {
    val jsFileName = adapter.asset_js_path
    val assetJsPath = if (jsFileName.isNotBlank()) {
        "$resourceFolder/$jsFileName"
    } else {
        "$resourceFolder/${adapter.adapter_id}.js"
    }
    return Destination.WebView(
        initialUrl = (adapter.import_url ?: "").ifBlank { "about:blank" },
        assetJsPath = assetJsPath,
        autoImport = autoImport
    )
}

internal fun resolveSingleSchoolImportDestination(
    schools: List<School>
): Pair<Destination, Pair<AdapterCategory, School>?> {
    if (schools.size != 1) {
        return Destination.SchoolSelectionListScreen to null
    }
    val school = schools.first()
    val adapters = school.adapters.filter { it.category in RELEVANT_IMPORT_CATEGORIES }
    return when {
        adapters.size == 1 -> {
            val adapter = adapters.first()
            buildAdapterWebViewDestination(
                resourceFolder = school.resource_folder,
                adapter = adapter,
                autoImport = false
            ) to (adapter.category to school)
        }
        adapters.size > 1 -> {
            val categories = adapters.map { it.category }.distinct()
            if (categories.size == 1) {
                Destination.AdapterSelection(
                    schoolId = school.id,
                    schoolName = school.name,
                    categoryNumber = categories.first().value,
                    resourceFolder = school.resource_folder
                ) to (categories.first() to school)
            } else {
                Destination.SchoolSelectionListScreen to null
            }
        }
        else -> Destination.SchoolSelectionListScreen to null
    }
}

/**
 * 解析教务系统导入目标页：
 * - 只有 1 所学校且该学校只有 1 个可用适配器时，直接跳进 WebView 导入页；
 * - 只有 1 所学校但同一分类下有多个适配器时，跳过学校列表直接进适配器选择页；
 * - 其余情况（多所学校、跨分类或加载失败）回退到学校选择列表。
 */
suspend fun resolveSchoolImportDestination(
    schoolRepository: SchoolRepository,
    schoolHistoryRepository: SchoolHistoryRepository
): Destination {
    return try {
        val schools = schoolRepository.getSchools()
        val (dest, historyEntry) = resolveSingleSchoolImportDestination(schools)
        if (historyEntry != null) {
            runCatching { schoolHistoryRepository.saveLastSchool(historyEntry.first, historyEntry.second) }
        }
        dest
    } catch (_: Exception) {
        Destination.SchoolSelectionListScreen
    }
}
