package com.xingheyuzhuan.shiguangschedule.tool

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class UpdateTargetUrlTest {
    @Test fun followsDeviceOrderAndFallsBackToItsSecondAbi() {
        val arm32 = asset("app-armeabi-v7a.apk")
        val arm64 = asset("app-arm64-v8a.apk")
        val deviceAbis = listOf("arm64-v8a", "armeabi-v7a")
        assertEquals(arm64.downloadUrl, selectTargetUrl(ApiReleaseResponse(assets = listOf(arm32, arm64)), deviceAbis))
        assertEquals(arm32.downloadUrl, selectTargetUrl(ApiReleaseResponse(assets = listOf(arm32)), deviceAbis))
    }

    @Test fun usesUniversalOnlyAfterDeviceAbis() {
        val universal = asset("app-universal-release.apk")
        val arm32 = asset("app-armeabi-v7a.apk")
        val release = ApiReleaseResponse(assets = listOf(universal, arm32))
        assertEquals(universal.downloadUrl, selectTargetUrl(release, listOf("x86_64", "x86")))
        assertEquals(universal.downloadUrl, selectTargetUrl(release, emptyList()))
        assertEquals(arm32.downloadUrl, selectTargetUrl(release, listOf("arm64-v8a", "armeabi-v7a")))
    }

    @Test fun incompatibleApksReturnNullSoTheReleasePageCanBeUsed() {
        val release = ApiReleaseResponse(assets = listOf(asset("app-arm64-v8a.apk"), asset("app-universal.zip")))
        assertNull(selectTargetUrl(release, listOf("x86_64", "x86")))
    }

    @Test fun x86AndX86_64RemainSeparateForLooseAndExactFileNames() {
        for ((x86Name, x64Name) in listOf("app-x86.apk" to "app-x86_64.apk", "app_x86.apk" to "app_x86_64.apk")) {
            val x86 = asset(x86Name)
            val x64 = asset(x64Name)
            val x86Only = ApiReleaseResponse(assets = listOf(x86))
            val x64Only = ApiReleaseResponse(assets = listOf(x64))
            assertNull(selectTargetUrl(x64Only, listOf("x86")))
            assertNull(selectTargetUrl(x86Only, listOf("x86_64")))
            assertEquals(x64.downloadUrl, selectTargetUrl(x64Only, listOf("x86_64")))
            assertEquals(x86.downloadUrl, selectTargetUrl(x86Only, listOf("x86_64", "x86")))
        }
    }

    @Test fun exactFileNameTakesPriorityAndLooseNamesFillMissingAbis() {
        val exactX86 = asset("app-x86-release.apk")
        val looseX86 = asset("app_x86.apk")
        val looseX64 = asset("app_x86_64.apk")
        val release = ApiReleaseResponse(assets = listOf(exactX86, looseX86, looseX64))
        assertEquals(exactX86.downloadUrl, selectTargetUrl(release, listOf("x86")))
        assertEquals(looseX64.downloadUrl, selectTargetUrl(release, listOf("x86_64", "x86")))
    }

    private fun asset(name: String) = ApiAsset(name = name, downloadUrl = "https://example.test/$name")
}
