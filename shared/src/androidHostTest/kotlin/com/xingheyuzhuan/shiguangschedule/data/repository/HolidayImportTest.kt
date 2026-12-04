package com.xingheyuzhuan.shiguangschedule.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.preferencesOf
import com.xingheyuzhuan.shiguangschedule.data.api.date.ApiDateImporter
import com.xingheyuzhuan.shiguangschedule.data.model.AppSettingsModel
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
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

class HolidayImportTest {
    private val workdayOnly = """{"code":0,"holiday":{"09-06":{"date":"2026-09-06","holiday":false}}}"""

    @Test
    fun nonSuccessHttpStatusWinsOverEvenAValidBody() = runBlocking {
        withClient(HttpStatusCode.ServiceUnavailable, workdayOnly) { client ->
            assertNull(ApiDateImporter.fetch(client))
            assertEquals("HTTP 503", ApiDateImporter.lastError)
        }
    }

    @Test
    fun specificParseErrorSurvivesFetch() = runBlocking {
        withClient(HttpStatusCode.OK, "{broken") { client ->
            assertNull(ApiDateImporter.fetch(client))
            assertContains(ApiDateImporter.lastError.orEmpty(), "JSON 解析失败")
        }
        withClient(HttpStatusCode.OK, """{"code":0}""") { client ->
            assertNull(ApiDateImporter.fetch(client))
            assertContains(ApiDateImporter.lastError.orEmpty(), "缺少 holiday 字段")
        }
    }

    @Test
    fun workdayOnlyPatchMergesLatestDatesAndPreservesConcurrentSettingsChanges() = runBlocking {
        val tableKey = AppSettingsModel.KEY_CURRENT_COURSE_TABLE_ID
        val reminderKey = AppSettingsModel.KEY_REMINDER_ENABLED
        val dateKey = AppSettingsModel.KEY_SKIPPED_DATES
        ScheduleTestDatabase(
            preferencesOf(tableKey to "old", reminderKey to false, dateKey to setOf("2026-09-06"))
        ).use { fixture ->
            withClient(HttpStatusCode.OK, workdayOnly) { client ->
                withTimeout(5_000) {
                    val updateArrived = CompletableDeferred<Unit>()
                    val resumeUpdate = CompletableDeferred<Unit>()
                    val delayedStore = object : DataStore<Preferences> by fixture.prefs {
                        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
                            updateArrived.complete(Unit)
                            resumeUpdate.await()
                            return fixture.prefs.updateData(transform)
                        }
                    }
                    val settings = AppSettingsRepository(delayedStore, fixture.db.courseTableDao(), fixture.db.courseTableConfigDao())

                    val update = async { ApiDateImporter.importAndSaveSkippedDates(settings, client) }
                    updateArrived.await()
                    fixture.prefs.edit { prefs ->
                        prefs[tableKey] = "new"
                        prefs[reminderKey] = true
                        prefs[dateKey] = setOf("2026-09-06", "2026-10-01")
                    }
                    resumeUpdate.complete(Unit)

                    assertTrue(update.await())
                    assertNull(ApiDateImporter.lastError)
                    val latest = fixture.prefs.data.value
                    assertEquals("new", latest[tableKey])
                    assertEquals(true, latest[reminderKey])
                    assertEquals(setOf("2026-10-01"), latest[dateKey])
                    assertTrue(latest[AppSettingsModel.KEY_LAST_HOLIDAY_UPDATE]!! > 0)
                    assertFalse(ApiDateImporter.shouldAutoUpdate(settings))
                }
            }
        }
    }

    @Test
    fun requestAndSettingsCancellationPropagate() = runBlocking {
        ScheduleTestDatabase().use { fixture ->
            withClient(HttpStatusCode.OK, workdayOnly, failure = CancellationException("cancel request")) { client ->
                assertFailsWith<CancellationException> { ApiDateImporter.fetch(client) }
                assertFailsWith<CancellationException> { ApiDateImporter.importAndSaveSkippedDates(fixture.appSettings, client) }
            }
            val cancelledStore = object : DataStore<Preferences> by fixture.prefs {
                override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
                    throw CancellationException("cancel settings")
                }
            }
            val settings = AppSettingsRepository(cancelledStore, fixture.db.courseTableDao(), fixture.db.courseTableConfigDao())
            withClient(HttpStatusCode.OK, workdayOnly) { client ->
                assertFailsWith<CancellationException> { ApiDateImporter.importAndSaveSkippedDates(settings, client) }
            }
            assertNull(fixture.prefs.data.value[AppSettingsModel.KEY_LAST_HOLIDAY_UPDATE])
        }
    }

    private suspend fun withClient(
        status: HttpStatusCode,
        body: String,
        failure: CancellationException? = null,
        block: suspend (HttpClient) -> Unit
    ) {
        val engine = object : HttpClientEngineBase("HolidayImporterTest") {
            override val config = HttpClientEngineConfig()

            @OptIn(InternalAPI::class)
            override suspend fun execute(data: HttpRequestData): HttpResponseData {
                failure?.let { throw it }
                return HttpResponseData(
                    status, GMTDate(), headersOf(HttpHeaders.ContentType, "application/json"),
                    HttpProtocolVersion.HTTP_1_1, ByteReadChannel(body.encodeToByteArray()), callContext()
                )
            }
        }
        engine.use { HttpClient(it).use { client -> block(client) } }
    }
}
