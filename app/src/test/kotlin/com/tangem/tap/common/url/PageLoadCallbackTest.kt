package com.tangem.tap.common.url

import androidx.browser.customtabs.CustomTabsCallback.NAVIGATION_ABORTED
import androidx.browser.customtabs.CustomTabsCallback.NAVIGATION_FAILED
import androidx.browser.customtabs.CustomTabsCallback.NAVIGATION_FINISHED
import androidx.browser.customtabs.CustomTabsCallback.NAVIGATION_STARTED
import androidx.browser.customtabs.CustomTabsCallback.TAB_HIDDEN
import androidx.browser.customtabs.CustomTabsCallback.TAB_SHOWN
import com.google.common.truth.Truth.assertThat
import com.tangem.core.navigation.url.TrackedUrlOpener.PageLoadResult
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class PageLoadCallbackTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN tab navigation events WHEN they arrive THEN the load settles at most once`(model: EventsModel) {
        // Arrange
        val results = mutableListOf<PageLoadResult>()
        val callback = PageLoadCallback(onResult = results::add)

        // Act
        model.events.forEach { callback.onNavigationEvent(it, null) }

        // Assert
        assertThat(results).isEqualTo(model.expected)
    }

    data class EventsModel(val description: String, val events: List<Int>, val expected: List<PageLoadResult>)

    private fun provideTestModels() = listOf(
        EventsModel(
            description = "page loaded",
            events = listOf(TAB_SHOWN, NAVIGATION_STARTED, NAVIGATION_FINISHED, TAB_HIDDEN),
            expected = listOf(PageLoadResult.Loaded),
        ),
        EventsModel(
            description = "left the tab before the load",
            events = listOf(TAB_SHOWN, NAVIGATION_STARTED, TAB_HIDDEN, NAVIGATION_FINISHED),
            expected = listOf(PageLoadResult.LeftBeforeLoad),
        ),
        EventsModel(
            description = "offline: error page finished",
            events = listOf(NAVIGATION_STARTED, NAVIGATION_FAILED, NAVIGATION_FINISHED),
            expected = emptyList(),
        ),
        EventsModel(
            description = "offline, then closed",
            events = listOf(NAVIGATION_STARTED, NAVIGATION_FAILED, NAVIGATION_FINISHED, TAB_HIDDEN),
            expected = listOf(PageLoadResult.LeftBeforeLoad),
        ),
        EventsModel(
            description = "offline, then reloaded in the same tab",
            events = listOf(
                NAVIGATION_STARTED,
                NAVIGATION_FAILED,
                NAVIGATION_FINISHED,
                NAVIGATION_STARTED,
                NAVIGATION_FINISHED,
            ),
            expected = listOf(PageLoadResult.Loaded),
        ),
        EventsModel(
            description = "aborted without a new navigation",
            events = listOf(NAVIGATION_STARTED, NAVIGATION_ABORTED, NAVIGATION_FINISHED),
            expected = emptyList(),
        ),
        EventsModel(
            description = "aborted, then navigated again",
            events = listOf(NAVIGATION_STARTED, NAVIGATION_ABORTED, NAVIGATION_STARTED, NAVIGATION_FINISHED),
            expected = listOf(PageLoadResult.Loaded),
        ),
        EventsModel(
            description = "browser sends no events",
            events = emptyList(),
            expected = emptyList(),
        ),
    )
}