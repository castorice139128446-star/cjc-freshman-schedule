package com.xingheyuzhuan.shiguangschedule.ui.schoolselection.web

internal data class SchoolWebOrigin(val scheme: String, val host: String, val port: Int) {
    val value: String
        get() = "$scheme://$host" + if (port == defaultPort(scheme)) "" else ":$port"

    companion object {
        private val webUrl = Regex(
            """^(https?)://([a-z0-9-]+(?:\.[a-z0-9-]+)*)(?::([0-9]{1,5}))?(?:[/?#][^\p{Cc}\\]*)?$""",
            RegexOption.IGNORE_CASE
        )

        fun parse(url: String?): SchoolWebOrigin? {
            val match = url?.let(webUrl::matchEntire) ?: return null
            val scheme = match.groupValues[1].lowercase()
            val host = match.groupValues[2].lowercase()
            val port = match.groups[3]?.value?.toInt() ?: defaultPort(scheme)
            return if (port in 1..65535) SchoolWebOrigin(scheme, host, port) else null
        }

        fun defaultPort(scheme: String) = if (scheme == "https") 443 else 80
    }
}

internal class SchoolWebPolicy private constructor(private val initialOrigin: SchoolWebOrigin) {
    val initialHost: String get() = initialOrigin.host

    // Only explicitly known school domains extend trust beyond the adapter's host.
    val schoolDomain = "cjc.edu.cn".takeIf { initialHost == it || initialHost.endsWith(".$it") }

    fun allowedOrigin(url: String?): SchoolWebOrigin? = SchoolWebOrigin.parse(url)?.takeIf { origin ->
        origin == initialOrigin || (origin.port == SchoolWebOrigin.defaultPort(origin.scheme) &&
            (origin.host == initialHost || schoolDomain?.let { origin.host == it || origin.host.endsWith(".$it") } == true))
    }

    fun allowsAutoSubmit(url: String?, requested: Boolean): Boolean =
        requested && allowedOrigin(url)?.scheme == "https"

    val bridgeOriginRules: Set<String> get() = buildSet {
        add(initialOrigin.value)
        for (scheme in listOf("http", "https")) {
            add("$scheme://$initialHost")
            schoolDomain?.let {
                add("$scheme://$it")
                add("$scheme://*.$it")
            }
        }
    }

    companion object {
        fun fromInitialUrl(url: String?): SchoolWebPolicy? = SchoolWebOrigin.parse(url)?.let(::SchoolWebPolicy)
    }
}
