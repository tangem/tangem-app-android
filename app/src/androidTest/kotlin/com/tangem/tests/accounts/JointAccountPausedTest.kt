package com.tangem.tests.accounts

import com.tangem.common.BaseTestCase
import com.tangem.common.constants.TestConstants.SVS_SEED_PHRASE_12
import com.tangem.core.configtoggle.FeatureToggles
import com.tangem.core.res.R
import com.tangem.scenarios.openMainScreenWithJointAccount
import com.tangem.screens.onDialog
import com.tangem.screens.onMainScreen
import dagger.hilt.android.testing.HiltAndroidTest
import io.github.kakaocup.kakao.common.utilities.getResourceString
import io.qameta.allure.kotlin.AllureId
import io.qameta.allure.kotlin.junit4.DisplayName
import org.junit.Test

@HiltAndroidTest
class JointAccountPausedTest : BaseTestCase() {

    override val featureToggleOverrides = mapOf(
        FeatureToggles.TWI_1611_JOINT_ACCOUNT_ENABLED.rawName to true,
    )

    private val jointPausedState = "JointAccountPaused"
    private val jointAccountName = "Wallet 2 Joint"

    @AllureId("14853")
    @DisplayName("Joint account: mismatched Safe address pauses the account")
    @Test
    fun mismatchedSafeAddressPausesAccountTest() {
        val pausedText = getResourceString(R.string.joint_account_main_paused_for_safety)

        setupHooks().run {
            openMainScreenWithJointAccount(SVS_SEED_PHRASE_12, jointPausedState)
            step("Assert account '$jointAccountName' is shown as '$pausedText'") {
                awaitSuccess {
                    onMainScreen {
                        findAccountSectionByNameAndDescription(jointAccountName, pausedText).assertIsDisplayed()
                    }
                }
            }
        }
    }

    @AllureId("14854")
    @DisplayName("Joint account: paused account shows support alert")
    @Test
    fun pausedAccountShowsSupportAlertTest() {
        val pausedText = getResourceString(R.string.joint_account_main_paused_for_safety)
        val unavailableText = getResourceString(R.string.joint_account_main_unavailable)
        val alertTitle = getResourceString(R.string.joint_account_compromised_title)
        val alertMessage = getResourceString(R.string.joint_account_compromised_message)

        setupHooks().run {
            openMainScreenWithJointAccount(SVS_SEED_PHRASE_12, jointPausedState)
            step("Assert account '$jointAccountName' is shown as '$pausedText'") {
                awaitSuccess {
                    onMainScreen {
                        findAccountSectionByNameAndDescription(jointAccountName, pausedText).assertIsDisplayed()
                    }
                }
            }
            step("Assert account '$jointAccountName' is marked '$unavailableText'") {
                onMainScreen {
                    findAccountSectionByNameAndDescription(jointAccountName, unavailableText).assertIsDisplayed()
                }
            }
            step("Click on paused account '$jointAccountName'") {
                onMainScreen { findAccountSectionByName(jointAccountName).performClick() }
            }
            step("Assert alert title is '$alertTitle'") {
                onDialog { containerWithText(alertTitle).assertIsDisplayed() }
            }
            step("Assert alert message is displayed") {
                onDialog { containerWithText(alertMessage).assertIsDisplayed() }
            }
            step("Assert 'Contact support' button is displayed") {
                onDialog { contactSupportButton.assertIsDisplayed() }
            }
        }
    }
}