package com.xingheyuzhuan.shiguangschedule.ui.schoolselection.web

import kotlin.test.Test
import kotlin.test.assertEquals

class AndroidWebDocumentStateTest {
    private val state = AndroidWebDocumentState()
    private val login = "https://ids.cjc.edu.cn/login"
    private val schedule = "http://jwgl.cjc.edu.cn/jsxsd/xskb/xskb_list.do"

    @Test
    fun pageFinishedUsesRedirectDestinationWhenVisibleCommitDidNotFire() {
        state.onPageCommitVisible(login, login)
        state.onNavigationStarted()
        assertEquals("", state.currentDocumentUrl(login, 100))
        assertEquals("", state.currentDocumentUrl(schedule, 80))

        state.onPageFinished(login, schedule)
        assertEquals(schedule, state.currentDocumentUrl(schedule, 80))
        assertEquals("", state.currentDocumentUrl(login, 100))
    }

    @Test
    fun visibleCommitUsesItsUrlEvenWhenWebViewUrlLags() {
        state.onNavigationStarted()
        state.onPageCommitVisible(schedule, login)
        assertEquals("", state.currentDocumentUrl(login, 100))
        assertEquals(schedule, state.currentDocumentUrl(schedule, 80))
    }

    @Test
    fun commitAndFinishFallBackToTheOtherUrlWhenTheirPreferredUrlIsBlank() {
        state.onNavigationStarted()
        state.onPageCommitVisible("", schedule)
        assertEquals(schedule, state.currentDocumentUrl(schedule, 80))

        state.onNavigationStarted()
        state.onPageFinished(schedule, "")
        assertEquals(schedule, state.currentDocumentUrl(schedule, 80))
    }

    @Test
    fun completedProgressRecoversMissingCommitOnlyForAValidWebUrl() {
        state.onNavigationStarted()
        state.onProgressChanged(25)
        assertEquals("", state.currentDocumentUrl(schedule, 99))
        assertEquals(schedule, state.currentDocumentUrl(schedule, 100))
        assertEquals("", state.currentDocumentUrl("about:blank", 100))
        assertEquals("", state.currentDocumentUrl("https://user@jwgl.cjc.edu.cn/", 100))
    }
}
