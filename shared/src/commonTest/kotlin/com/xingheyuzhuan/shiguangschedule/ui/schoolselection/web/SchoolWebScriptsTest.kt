package com.xingheyuzhuan.shiguangschedule.ui.schoolselection.web

import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SchoolWebScriptsTest {
    private val entry = "http://jwgl.cjc.edu.cn/jsxsd/xskb/xskb_list.do"
    private val policy = assertNotNull(SchoolWebPolicy.fromInitialUrl(entry))

    @Test
    fun adapterHostAndChangjiSchoolSubdomainsAreAllowed() {
        assertEquals("jwgl.cjc.edu.cn", policy.allowedOrigin(entry)?.host)
        assertEquals("sso.cjc.edu.cn", policy.allowedOrigin("https://SSO.CJC.EDU.CN/login")?.host)
        assertContains(policy.bridgeOriginRules, "http://jwgl.cjc.edu.cn")
        assertContains(policy.bridgeOriginRules, "https://*.cjc.edu.cn")
        assertFalse("*" in policy.bridgeOriginRules)
        val anotherSchool = assertNotNull(SchoolWebPolicy.fromInitialUrl("https://jw.other.edu.cn"))
        assertNotNull(anotherSchool.allowedOrigin("https://jw.other.edu.cn/login"))
        assertNull(anotherSchool.allowedOrigin("https://third-party.other.edu.cn"))
    }

    @Test
    fun unrelatedNavigationAndLookalikeHostsCannotReceiveCredentials() {
        for (url in listOf(
            "https://example.com", "https://evilcjc.edu.cn", "https://cjc.edu.cn.example.com",
            "https://jwgl.cjc.edu.cn@example.com/", "https://example.com@jwgl.cjc.edu.cn/",
            "https://jwgl.cjc.edu.cn\\@example.com", "data:text/html,login", "about:blank",
            "https://jwgl.cjc.edu.cn:8443/"
        )) {
            assertNull(policy.allowedOrigin(url), url)
            assertNull(AutoFillScript.build("test", "secret", policy, url), url)
        }
        assertNull(SchoolWebPolicy.fromInitialUrl(null))
        assertNull(SchoolWebPolicy.fromInitialUrl("about:blank"))
    }

    @Test
    fun bridgeAllowsTheAdapterCustomPortAndOnlyStandardPortsForOtherSchoolHosts() {
        val customPortPolicy = assertNotNull(SchoolWebPolicy.fromInitialUrl("https://jwgl.cjc.edu.cn:8443/schedule"))
        assertEquals(
            setOf(
                "https://jwgl.cjc.edu.cn:8443", "https://jwgl.cjc.edu.cn", "http://jwgl.cjc.edu.cn",
                "https://cjc.edu.cn", "http://cjc.edu.cn", "https://*.cjc.edu.cn", "http://*.cjc.edu.cn"
            ),
            customPortPolicy.bridgeOriginRules
        )
        assertEquals(8443, customPortPolicy.allowedOrigin("https://jwgl.cjc.edu.cn:8443/schedule")?.port)
        assertNull(customPortPolicy.allowedOrigin("https://sso.cjc.edu.cn:8443/login"))
    }

    @Test
    fun httpDisablesSilentSubmissionAndHttpsRespectsTheSetting() {
        val secure = "https://sso.cjc.edu.cn/login"
        assertFalse(policy.allowsAutoSubmit(entry, requested = true))
        assertTrue(policy.allowsAutoSubmit(secure, requested = true))
        assertFalse(policy.allowsAutoSubmit(secure, requested = false))
        val http = assertNotNull(AutoFillScript.build("test", "secret", policy, entry, autoSubmit = true))
        val https = assertNotNull(AutoFillScript.build("test", "secret", policy, secure, autoSubmit = true))
        assertContains(http, "var AUTO_SUBMIT = false")
        assertContains(https, "var AUTO_SUBMIT = true")
        assertContains(https, "window.location.protocol === 'https:'")
    }

    @Test
    fun credentialFillChecksPageAndFormBeforeWritingThenMarksOnlySuccessfulFill() {
        val script = assertNotNull(AutoFillScript.build("test", "secret", policy, entry))
        assertContains(script, "allowedHost(window.location.hostname)")
        assertContains(script, "new URL(action, window.location.href)")
        assertContains(script, "allowedTarget(formAction(form))")
        assertContains(script, "HTMLFormElement.prototype, 'action'")
        assertContains(script, "allowedTarget(new URL(el.formAction, window.location.href))")
        assertContains(script, "window !== window.top")
        val checksInOrder = listOf(
            "if (!allowedForm(form)) return", "!setValue(userField, USER)", "!setValue(pw, PASS)",
            "if (userField.value !== USER || pw.value !== PASS", "window.__laodaAutoFillDone = true"
        )
        val positions = checksInOrder.map { script.indexOf(it).also { index -> assertTrue(index >= 0, it) } }
        assertEquals(positions.sorted(), positions)
        assertEquals(1, Regex("__laodaAutoFillDone = true").findAll(script).count())
    }

    @Test
    fun autoPilotOwnsOneTimerAndClearsItOnClickTimeoutOrPageExit() {
        val script = AutoPilotScript.build()
        val guard = script.indexOf("window.__laodaAutoPilotTimer != null) return")
        val install = script.indexOf("window.__laodaAutoPilotTimer = setInterval")
        assertTrue(guard >= 0 && guard < install)
        assertEquals(1, Regex("setInterval\\(").findAll(script).count())
        assertContains(script, "clearInterval(window.__laodaAutoPilotTimer)")
        assertContains(script, "delete window.__laodaAutoPilotTimer")
        assertContains(script, "window.__laodaAutoPilotStopped = true")
        assertContains(script, "if (++polls >= MAX_POLLS) stop()")
        assertContains(script, "window.addEventListener('pagehide', stop)")
        assertContains(script, "window.addEventListener('beforeunload', stop)")
        assertTrue(Regex("if \\(doClick\\(el\\)\\) \\{\\s+ssSet\\(DONE_KEY, '1'\\);\\s+stop\\(\\);").containsMatchIn(script))
    }
}
