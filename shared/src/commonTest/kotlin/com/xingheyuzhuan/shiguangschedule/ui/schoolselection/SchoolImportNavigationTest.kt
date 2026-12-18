package com.xingheyuzhuan.shiguangschedule.ui.schoolselection

import com.xingheyuzhuan.shiguangschedule.Destination
import school_index.Adapter
import school_index.AdapterCategory
import school_index.School
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SchoolImportNavigationTest {

    private fun cjcAdapter(
        id: String = "CJC_QZ_01",
        category: AdapterCategory = AdapterCategory.BACHELOR_AND_ASSOCIATE,
        jsPath: String = "cjc_qz_01.js",
        importUrl: String? = "http://jwgl.cjc.edu.cn/jsxsd/"
    ) = Adapter(
        adapter_id = id,
        adapter_name = "昌吉学院强智教务（jsxsd）",
        category = category,
        asset_js_path = jsPath,
        import_url = importUrl
    )

    private fun school(
        id: String = "CJC",
        name: String = "昌吉学院",
        folder: String = "CJC",
        adapters: List<Adapter>
    ) = School(
        id = id,
        name = name,
        initial = "C",
        resource_folder = folder,
        adapters = adapters
    )

    @Test
    fun singleSchoolSingleAdapter_navigatesDirectlyToWebView() {
        val cjc = school(adapters = listOf(cjcAdapter()))

        val (dest, history) = resolveSingleSchoolImportDestination(listOf(cjc))

        assertEquals(
            Destination.WebView(
                initialUrl = "http://jwgl.cjc.edu.cn/jsxsd/",
                assetJsPath = "CJC/cjc_qz_01.js",
                autoImport = false
            ),
            dest
        )
        assertEquals(AdapterCategory.BACHELOR_AND_ASSOCIATE to cjc, history)
    }

    @Test
    fun singleSchoolSingleAdapter_blankJsPathFallsBackToAdapterId() {
        val cjc = school(adapters = listOf(cjcAdapter(jsPath = "", importUrl = null)))

        val (dest, _) = resolveSingleSchoolImportDestination(listOf(cjc))

        assertEquals(
            Destination.WebView(
                initialUrl = "about:blank",
                assetJsPath = "CJC/CJC_QZ_01.js",
                autoImport = false
            ),
            dest
        )
    }

    @Test
    fun singleSchoolMultipleAdaptersSameCategory_skipsSchoolListToAdapterSelection() {
        val cjc = school(
            adapters = listOf(
                cjcAdapter(id = "CJC_QZ_01"),
                cjcAdapter(id = "CJC_QZ_02", jsPath = "cjc_qz_02.js")
            )
        )

        val (dest, history) = resolveSingleSchoolImportDestination(listOf(cjc))

        assertEquals(
            Destination.AdapterSelection(
                schoolId = "CJC",
                schoolName = "昌吉学院",
                categoryNumber = AdapterCategory.BACHELOR_AND_ASSOCIATE.value,
                resourceFolder = "CJC"
            ),
            dest
        )
        assertEquals(AdapterCategory.BACHELOR_AND_ASSOCIATE to cjc, history)
    }

    @Test
    fun singleSchoolMultipleCategories_fallsBackToSchoolList() {
        val cjc = school(
            adapters = listOf(
                cjcAdapter(id = "CJC_QZ_01", category = AdapterCategory.BACHELOR_AND_ASSOCIATE),
                cjcAdapter(id = "CJC_PG_01", category = AdapterCategory.POSTGRADUATE)
            )
        )

        val (dest, history) = resolveSingleSchoolImportDestination(listOf(cjc))

        assertEquals(Destination.SchoolSelectionListScreen, dest)
        assertNull(history)
    }

    @Test
    fun multipleSchoolsOrEmpty_fallsBackToSchoolList() {
        val s1 = school(id = "CJC", name = "昌吉学院", adapters = listOf(cjcAdapter()))
        val s2 = school(id = "OTHER", name = "其他学校", folder = "OTHER", adapters = listOf(cjcAdapter()))

        assertEquals(Destination.SchoolSelectionListScreen to null, resolveSingleSchoolImportDestination(emptyList()))
        assertEquals(Destination.SchoolSelectionListScreen to null, resolveSingleSchoolImportDestination(listOf(s1, s2)))
    }
}
