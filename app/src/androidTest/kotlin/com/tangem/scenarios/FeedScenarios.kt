package com.tangem.scenarios

import androidx.test.InstrumentationRegistry.getTargetContext
import com.tangem.common.BaseTestCase
import com.tangem.common.constants.TestConstants.WAIT_UNTIL_TIMEOUT
import com.tangem.common.extensions.restartApp
import com.tangem.common.utils.setFeedLastAutoOpenAt
import com.tangem.screens.onMarketsScreen
import io.qameta.allure.kotlin.Allure.step
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse

private const val FEED_SETTLE_WINDOW_MILLIS = 3_000L

fun BaseTestCase.expandFeed() {
    onMarketsScreen { searchField.performClick() }
    waitForIdle()
}

fun BaseTestCase.assertFeedIsPreOpened() {
    step("Assert 'For You' block is displayed") {
        awaitSuccess { onMarketsScreen { forYouBlock.assertIsDisplayed() } }
    }
    step("Assert 'Market Pulse' title is not displayed for 3 seconds") {
        assertForWholeWindow(FEED_SETTLE_WINDOW_MILLIS) {
            var isDisplayed = true
            onMarketsScreen { isDisplayed = isMarketPulseHeaderDisplayed() }
            assertFalse("'Market Pulse' title must not be displayed", isDisplayed)
        }
    }
}

fun BaseTestCase.assertFeedIsNotPreOpened() {
    step("Assert 'Markets' search field is displayed") {
        awaitSuccess { onMarketsScreen { searchField.assertIsDisplayed() } }
    }
    step("Assert 'For You' block is not displayed for 20 seconds") {
        assertForWholeWindow(WAIT_UNTIL_TIMEOUT) {
            var isDisplayed = false
            onMarketsScreen { isDisplayed = isForYouBlockDisplayed() }
            assertFalse("'For You' block must not be displayed", isDisplayed)
        }
    }
}

fun BaseTestCase.dismissPreOpenedFeedBySwipe() {
    step("Assert 'For You' block is displayed") {
        awaitSuccess { onMarketsScreen { forYouBlock.assertIsDisplayed() } }
    }
    step("Swipe 'Feed' down") {
        onMarketsScreen { collapseFeedBySwipeDown() }
    }
    step("Assert 'For You' block is not displayed") {
        awaitSuccess {
            var isDisplayed = true
            onMarketsScreen { isDisplayed = isForYouBlockDisplayed() }
            assertFalse("'For You' block must not be displayed", isDisplayed)
        }
    }
}

fun BaseTestCase.reopenAppWithFeedLastAutoOpenAt(lastAutoOpenAtMillis: Long) {
    step("Minimize app") {
        device.uiDevice.pressHome()
    }
    step("Set last 'Feed' auto-open time") {
        runBlocking { appPreferencesStore.editData { it.setFeedLastAutoOpenAt(lastAutoOpenAtMillis) } }
    }
    step("Restart app") {
        restartApp(getTargetContext().packageName)
    }
}