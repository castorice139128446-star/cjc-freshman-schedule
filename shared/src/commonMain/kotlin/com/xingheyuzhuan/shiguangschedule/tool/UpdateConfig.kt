package com.xingheyuzhuan.shiguangschedule.tool

/**
 * 自动更新配置。
 *
 * 站点只需要是「静态文件」即可，不需要服务器/数据库：
 *
 *   <BASE_URL>/latest.json              版本信息（tag_name / body / assets[]）
 *   <BASE_URL>/laoda-schedule-arm64-v8a.apk
 *   <BASE_URL>/laoda-schedule-armeabi-v7a.apk
 *   <BASE_URL>/laoda-schedule-x86_64.apk
 *
 * ## 为什么是「一组」地址
 *
 * 早期用过 Cloudflare Pages（`*.pages.dev`），但那个域名在国内被 DNS 污染，
 * 更新检查会一直失败。后来迁到 EdgeOne Pages + 自有域名 `laodakebiao.top`。
 *
 * 为避免再次「换了域名就更新不了」，这里维护一个候选列表：
 * 按顺序逐个尝试，**第一个成功的就用它**，全部失败才报告错误。
 * 以后换域名只改这个列表即可，其余代码无需改动。
 */
object UpdateConfig {

    /**
     * 更新站点候选地址（按优先级排列，结尾不要带 `/`）。
     *
     * 第一个是自有域名；后续是可以作为备用的镜像地址。
     */
    val BASE_URLS: List<String> = listOf(
        // 自有域名（主用）
        "https://laodakebiao.top",
        // EdgeOne 自动分配的域名（备用；该项目默认域名带访问保护，
        // 只有当它对外可用时才会被用到，正常情况下不会走到这里）
        "https://laoda-schedule-ykflsl06.edgeone.dev",
    )

    /** 首选地址，供界面展示用 */
    val BASE_URL: String get() = BASE_URLS.first()

    /** 候选的版本信息文件地址（按优先级排列） */
    val LATEST_JSON_URLS: List<String> get() = BASE_URLS.map { "$it/latest.json" }

    /** 兼容旧调用：首选版本信息文件地址 */
    val LATEST_JSON_URL: String get() = LATEST_JSON_URLS.first()
}
