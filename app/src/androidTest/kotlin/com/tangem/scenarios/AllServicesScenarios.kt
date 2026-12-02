package com.tangem.scenarios

import com.tangem.common.BaseTestCase
import com.tangem.common.extensions.clickWithAssertion
import com.tangem.screens.allservices.onAllServicesScreen
import com.tangem.screens.onMainScreenTopBar
import io.qameta.allure.kotlin.Allure.step

fun BaseTestCase.openAllServicesScreen() {
    step("Click on 'All services' button") {
        awaitAssert { onMainScreenTopBar { allServicesButton.clickWithAssertion() } }
    }
    step("Assert 'All services' screen is displayed") {
        awaitAssert { onAllServicesScreen { screenContainer.assertIsDisplayed() } }
    }
}