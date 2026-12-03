package com.tangem.scenarios

import com.tangem.common.BaseTestCase
import com.tangem.common.constants.TestConstants.WAIT_UNTIL_TIMEOUT_LONG
import com.tangem.common.extensions.clickWithAssertion
import com.tangem.screens.onDetailsScreen
import com.tangem.screens.onMainScreenTopBar
import com.tangem.screens.tangempay.onTangemPayGroup
import io.qameta.allure.kotlin.Allure.step
import org.junit.Assert.assertFalse

fun BaseTestCase.waitForTangemPayGroupHeader(text: String) {
    step("Assert 'Pay' group header with '$text' is displayed") {
        awaitSuccess(WAIT_UNTIL_TIMEOUT_LONG) { onTangemPayGroup { headerWithText(text).assertIsDisplayed() } }
    }
}

fun BaseTestCase.expandTangemPayGroup(accountsLabel: String) {
    waitForTangemPayGroupHeader(accountsLabel)
    step("Click on 'Pay' group header") { onTangemPayGroup { clickHeaderViaOnClickAction() } }
    step("Assert Tangem Pay card row is displayed") {
        awaitSuccess { onTangemPayGroup { cardRow.assertIsDisplayed() } }
    }
}

fun BaseTestCase.collapseTangemPayGroup() {
    step("Click on 'Pay' group header") { onTangemPayGroup { clickHeaderViaOnClickAction() } }
    step("Assert Tangem Pay card row is not displayed") {
        awaitSuccess { onTangemPayGroup { cardRow.assertDoesNotExist() } }
    }
}

fun BaseTestCase.assertTangemPayGroupNeverShown() {
    assertForWholeWindow(GROUP_ABSENCE_WINDOW_MILLIS) {
        var isShown = false
        onTangemPayGroup { isShown = isHeaderShown() }
        assertFalse("'Pay' group must not be displayed", isShown)
    }
}

fun BaseTestCase.leaveMainThroughDetailsAndReturn() {
    step("Click on 'More' button") { onMainScreenTopBar { moreButton.clickWithAssertion() } }
    step("Assert 'Details' screen is displayed") {
        awaitSuccess { onDetailsScreen { screenContainer.assertIsDisplayed() } }
    }
    step("Click on system 'Back' button") { device.uiDevice.pressBack() }
    step("Assert 'Details' screen is not displayed") {
        awaitSuccess { onDetailsScreen { screenContainer.assertDoesNotExist() } }
    }
}

private const val GROUP_ABSENCE_WINDOW_MILLIS = 5_000L