package com.xingheyuzhuan.shiguangschedule.data.api.date

import com.xingheyuzhuan.shiguangschedule.data.repository.AppSettingsRepository
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonObject

/**
 * 节假日数据导入。
 *
 * 数据源：https://timor.tech/api/holiday/year
 * 返回形如：
 * ```
 * { "code":0,
 *   "holiday": {
 *     "10-01": { "holiday": true,  "name":"国庆节", "date":"2026-10-01" },
 *     "10-11": { "holiday": false, "name":"国庆节调休", "date":"2026-10-11" }
 *   } }
 * ```
 * `holiday=true` 是放假日，`holiday=false` 是**调休上班日**（那天要上课）。
 *
 * 实现上**刻意用手动解析**而不是 @Serializable DTO：
 * 之前用 DTO + 反射反序列化，在 release 包（开启 R8 混淆）里一旦被优化掉
 * 就会静默拿到空数据、用户完全看不出原因。手动解析只依赖 JsonObject，
 * 不涉及注解保留和生成序列化器，稳定得多。
 */
object ApiDateImporter {

    private const val BASE_URL = "https://timor.tech/api/holiday/year"

    /** 间隔多久自动更新一次：30 天近似「每月一次」 */
    private const val AUTO_UPDATE_INTERVAL_MILLIS = 30L * 24 * 60 * 60 * 1000

    private val client = HttpClient {
        install(HttpTimeout) {
            requestTimeoutMillis = 15_000
            connectTimeoutMillis = 15_000
        }
    }

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /** 解析结果 */
    data class HolidayData(
        /** 放假日（形如 2026-10-01） */
        val holidays: Set<String>,
        /** 调休上班日（那天其实要上课） */
        val workdays: Set<String>
    )

    /** 最近一次失败原因，便于界面提示排查 */
    @Volatile
    var lastError: String? = null
        private set

    /**
     * 拉取并解析节假日数据。失败返回 null。
     */
    suspend fun fetch(httpClient: HttpClient = client): HolidayData? {
        return try {
            val response = httpClient.get(BASE_URL) {
                header(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android 10; SM-G973F) AppleWebKit/537.36 " +
                        "(KHTML, like Gecko) Chrome/91.0.4472.120 Mobile Safari/537.36"
                )
            }
            if (!response.status.isSuccess()) {
                lastError = "HTTP ${response.status.value}"
                return null
            }
            parse(response.bodyAsText())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            lastError = e.message ?: e::class.simpleName ?: "未知错误"
            null
        }
    }

    /**
     * 解析接口返回的 JSON。纯函数，便于单测。
     */
    fun parse(rawText: String): HolidayData? {
        lastError = null
        return try {
            val root = json.parseToJsonElement(rawText).jsonObject

            // holiday 字段既可能是对象（按 MM-dd 作键），也可能是数组，两种都兜住
            val holidayNode = root["holiday"]
            if (holidayNode == null) {
                lastError = "返回内容缺少 holiday 字段"
                return null
            }

            val holidays = mutableSetOf<String>()
            val workdays = mutableSetOf<String>()

            val entries: List<JsonObject> = when {
                holidayNode is JsonObject -> holidayNode.values.mapNotNull { it as? JsonObject }
                holidayNode is kotlinx.serialization.json.JsonArray ->
                    holidayNode.mapNotNull { it as? JsonObject }
                else -> emptyList()
            }

            for (entry in entries) {
                val date = (entry["date"] as? JsonPrimitive)?.contentOrNullSafe() ?: continue
                val isHoliday = (entry["holiday"] as? JsonPrimitive)?.booleanOrNull
                    ?: (entry["holiday"] as? JsonPrimitive)?.contentOrNullSafe()?.toBooleanStrictOrNull()
                    ?: continue

                if (isHoliday) holidays.add(date) else workdays.add(date)
            }

            if (holidays.isEmpty() && workdays.isEmpty()) {
                lastError = "返回内容不包含有效的节假日或调休日期"
                null
            } else {
                HolidayData(holidays = holidays, workdays = workdays)
            }

        } catch (e: Exception) {
            lastError = "JSON 解析失败: ${e.message}"
            null
        }
    }

    private fun JsonPrimitive.contentOrNullSafe(): String? =
        try { content.takeIf { it.isNotBlank() && it != "null" } } catch (_: Exception) { null }

    /**
     * 是否该自动更新。
     *
     * 注意：**只有成功下载才记录时间戳**；失败时保持 0，
     * 下次启动会立刻重试，而不是白等 30 天。
     */
    suspend fun shouldAutoUpdate(appSettingsRepository: AppSettingsRepository): Boolean {
        val settings = appSettingsRepository.getAppSettingsOnce()
        val last = settings.lastHolidayUpdateMillis
        if (last <= 0L) return true
        return System.currentTimeMillis() - last >= AUTO_UPDATE_INTERVAL_MILLIS
    }

    /**
     * 拉取并保存节假日。
     *
     * 保存规则：
     * - 放假日 → 加入 skippedDates（课表淡化、不提示倒计时）
     * - **调休上班日 → 从 skippedDates 移除**（那天是要上课的，避免被误判成放假）
     *
     * @return 是否成功保存
     */
    suspend fun importAndSaveSkippedDates(
        appSettingsRepository: AppSettingsRepository,
        httpClient: HttpClient = client
    ): Boolean {
        val data = fetch(httpClient) ?: return false

        return try {
            appSettingsRepository.updateHolidayDates(data.holidays, data.workdays, System.currentTimeMillis())
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            lastError = e.message ?: "保存失败"
            false
        }
    }

    fun close() = client.close()
}
