package com.xingheyuzhuan.shiguangschedule.tool

import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngineBase
import io.ktor.client.engine.HttpClientEngineConfig
import io.ktor.client.engine.callContext
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpProtocolVersion
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.util.date.GMTDate
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.InternalAPI
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.security.cert.CertPathValidatorException
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking

class UpdateCheckerTest {
    @Test fun primaryCertificateFailureIsReportedAlongsideBackupHtml401() = runBlocking {
        val cause = IOException(
            "Primary handshake failed",
            IOException("Connection closed", CertPathValidatorException("Trust anchor missing"))
        )
        val error = assertIs<UpdateStatus.Error>(checkWithFailingPrimary(cause, "text/html; charset=utf-8"))
        val (headline, primary, backup) = error.message.lines()
        assertContains(headline, "安全证书异常")
        assertContains(primary, "laodakebiao.top")
        assertContains(primary, "Primary handshake failed")
        assertContains(primary, "CertPathValidatorException: Trust anchor missing")
        assertContains(backup, "edgeone.dev")
        assertContains(backup, "HTTP 401")
        assertContains(backup, "HTML")
    }

    @Test fun primaryTimeoutIsReportedBeforeBackup401() = runBlocking {
        val error = assertIs<UpdateStatus.Error>(
            checkWithFailingPrimary(SocketTimeoutException("Read timed out"), "text/plain")
        )
        val (headline, primary, backup) = error.message.lines()
        assertContains(headline, "主更新源检查失败")
        assertContains(primary, "laodakebiao.top")
        assertContains(primary, "SocketTimeoutException: Read timed out")
        assertContains(backup, "edgeone.dev")
        assertContains(backup, "HTTP 401")
        assertFalse(error.message.contains("HTML"))
    }

    @Test fun healthyBackupCanReturnAWebReleaseAfterPrimaryDnsFailure() = runBlocking {
        val pageUrl = "https://example.test/release"
        val result = checkWith { request ->
            if (request.url.toString() == UpdateConfig.LATEST_JSON_URL) throw UnknownHostException("Primary DNS failure")
            reply(HttpStatusCode.OK, "application/json", """{"tag_name":"v9.40","html_url":"$pageUrl"}""")
        }
        assertEquals(UpdateStatus.Found("v9.40", "", pageUrl, false), result)
    }

    @Test fun upToDatePrimaryDoesNotUseBackup() = runBlocking {
        val requested = mutableListOf<String>()
        val result = checkWith { request ->
            requested += request.url.toString()
            reply(HttpStatusCode.OK, "application/json", """{"tag_name":"v9.39"}""")
        }
        assertEquals(UpdateStatus.Latest("v9.39"), result)
        assertEquals(listOf(UpdateConfig.LATEST_JSON_URL), requested)
    }

    @Test fun incompletePrimaryWithWebPageYieldsToCompatibleBackupApk() = runBlocking {
        val primaryUrl = "https://example.test/primary.apk"
        val backupUrl = "https://example.test/backup.apk"
        val hash = "aB".repeat(32)
        val requested = mutableListOf<String>()
        val result = withChecker(handle = { request ->
            val url = request.url.toString()
            requested += url
            if (url == UpdateConfig.LATEST_JSON_URL) {
                reply(HttpStatusCode.OK, "application/json", """{
                    "tag_name":"v9.40", "html_url":"https://example.test/release",
                    "assets":[
                        {"name":"app-arm64-v8a.apk","browser_download_url":"$primaryUrl","size":100},
                        {"name":"app-armeabi-v7a.apk","browser_download_url":"$primaryUrl","sha256":"$hash"},
                        {"name":"app-x86_64.apk","browser_download_url":"$primaryUrl","size":100,"sha256":"$hash"}
                    ]
                }""")
            } else {
                reply(HttpStatusCode.OK, "application/json", """{
                    "tag_name":"v9.40", "versionCode":130, "body":"backup",
                    "assets":[{"name":"app-arm64-v8a.apk","browser_download_url":"$backupUrl","size":1024,"sha256":"$hash"}]
                }""")
            }
        }) { checker ->
            checker.checkUpdate("v9.39") { selectTargetAsset(it, listOf("arm64-v8a", "armeabi-v7a")) }.also {
                assertEquals(UpdateArtifactIntegrity(1024, hash, 130), checker.artifactIntegrity("v9.40", backupUrl))
                assertNull(checker.artifactIntegrity("v9.40", primaryUrl))
            }
        }
        assertEquals(UpdateStatus.Found("v9.40", "backup", backupUrl, true), result)
        assertEquals(UpdateConfig.LATEST_JSON_URLS, requested)
    }

    @Test fun incompletePrimaryRemainsWebFallbackWhenBackupFails() = runBlocking {
        val pageUrl = "https://example.test/release"
        val requested = mutableListOf<String>()
        val result = checkWith { request ->
            val url = request.url.toString()
            requested += url
            if (url == UpdateConfig.LATEST_JSON_URL) incompleteManifest(pageUrl)
            else reply(HttpStatusCode.Unauthorized, "text/plain", "Unauthorized")
        }
        assertEquals(UpdateStatus.Found("v9.40", "", pageUrl, false), result)
        assertEquals(UpdateConfig.LATEST_JSON_URLS, requested)
    }

    @Test fun primaryUsesCompleteUniversalApkAfterFilteringInvalidAssets() = runBlocking {
        val universalUrl = "https://example.test/universal.apk"
        val hash = "A".repeat(64)
        val requested = mutableListOf<String>()
        val result = withChecker(handle = { request ->
            requested += request.url.toString()
            reply(HttpStatusCode.OK, "application/json", """{
                "tag_name":"v9.40",
                "assets":[
                    {"name":"app-arm64-v8a.apk","browser_download_url":"   ","size":100,"sha256":"$hash"},
                    {"name":"app-arm64-v8a.apk","browser_download_url":"https://example.test/bad.apk","size":100,"sha256":"${"G".repeat(64)}"},
                    {"name":"app-universal.apk","browser_download_url":"$universalUrl","size":200,"sha256":"$hash"}
                ]
            }""")
        }) { checker ->
            checker.checkUpdate("v9.39") { selectTargetAsset(it, listOf("arm64-v8a")) }
        }
        assertEquals(UpdateStatus.Found("v9.40", "", universalUrl, true), result)
        assertEquals(listOf(UpdateConfig.LATEST_JSON_URL), requested)
    }

    @Test fun incompletePrimaryWithoutValidWebPageReportsBothFailures() = runBlocking {
        for (pageUrl in listOf("", "https://", "ftp://example.test/release")) {
            val result = checkWith { request ->
                if (request.url.toString() == UpdateConfig.LATEST_JSON_URL) incompleteManifest(pageUrl)
                else reply(HttpStatusCode.Unauthorized, "text/plain", "Unauthorized")
            }
            val (headline, primary, backup) = assertIs<UpdateStatus.Error>(result).message.lines()
            assertContains(headline, "主更新源检查失败")
            assertContains(primary, "清单缺少完整安装包校验信息或可用下载地址")
            assertContains(backup, "HTTP 401")
        }
    }

    @Test fun cancelledPrimaryRequestDoesNotUseBackup() = runBlocking {
        val error = assertFailsWith<CancellationException> {
            checkWith { request ->
                assertEquals(UpdateConfig.LATEST_JSON_URL, request.url.toString())
                throw CancellationException("Update check cancelled")
            }
        }
        assertContains(error.message.orEmpty(), "Update check cancelled")
    }

    private suspend fun checkWithFailingPrimary(failure: Exception, backupContentType: String) =
        checkWith { request ->
            if (request.url.toString() == UpdateConfig.LATEST_JSON_URL) throw failure
            assertEquals(UpdateConfig.LATEST_JSON_URLS[1], request.url.toString())
            val body = if (backupContentType.startsWith("text/html")) "<html>Access denied</html>" else "Unauthorized"
            reply(HttpStatusCode.Unauthorized, backupContentType, body)
        }

    private suspend fun checkWith(handle: suspend (HttpRequestData) -> HttpResponseData): UpdateStatus =
        withChecker(handle) { it.checkUpdate(UpdatePlatform.CUSTOM, "v9.39") }

    private suspend fun <T> withChecker(
        handle: suspend (HttpRequestData) -> HttpResponseData,
        block: suspend (UpdateChecker) -> T
    ): T =
        TestUpdateEngine(handle).use { engine ->
            HttpClient(engine).use { client -> block(UpdateChecker(client)) }
        }

    private suspend fun incompleteManifest(pageUrl: String) = reply(HttpStatusCode.OK, "application/json", """{
        "tag_name":"v9.40", "html_url":"$pageUrl",
        "assets":[{"name":"app-universal.apk","browser_download_url":"https://example.test/update.apk"}]
    }""")

    @OptIn(InternalAPI::class)
    private suspend fun reply(status: HttpStatusCode, contentType: String, body: String) = HttpResponseData(
        status,
        GMTDate(),
        headersOf(HttpHeaders.ContentType, contentType),
        HttpProtocolVersion.HTTP_1_1,
        ByteReadChannel(body.encodeToByteArray()),
        callContext()
    )

    private class TestUpdateEngine(
        private val handle: suspend (HttpRequestData) -> HttpResponseData
    ) : HttpClientEngineBase("UpdateCheckerTest") {
        override val config = HttpClientEngineConfig()

        @OptIn(InternalAPI::class)
        override suspend fun execute(data: HttpRequestData): HttpResponseData = handle(data)
    }
}
