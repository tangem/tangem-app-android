package com.tangem.tests.accounts

import androidx.compose.ui.test.longClick
import com.tangem.common.BaseTestCase
import com.tangem.common.constants.TestConstants.ETHEREUM_RECIPIENT_ADDRESS
import com.tangem.common.constants.TestConstants.HOLD_DURATION_MS
import com.tangem.common.constants.TestConstants.SVS_SEED_PHRASE_12
import com.tangem.common.extensions.clickWhenEnabled
import com.tangem.core.configtoggle.FeatureToggles
import com.tangem.core.res.R
import com.tangem.scenarios.expandAccountAndOpenToken
import com.tangem.scenarios.openMainScreenWithJointAccount
import com.tangem.scenarios.openSendFromTokenDetails
import com.tangem.scenarios.pullToRefreshMainScreen
import com.tangem.screens.onDialog
import com.tangem.screens.onMainScreen
import com.tangem.screens.onSendAddressScreen
import com.tangem.screens.onSendConfirmScreen
import com.tangem.screens.onSendScreen
import dagger.hilt.android.testing.HiltAndroidTest
import io.github.kakaocup.kakao.common.utilities.getResourceString
import io.qameta.allure.kotlin.AllureId
import io.qameta.allure.kotlin.junit4.DisplayName
import org.junit.Test

@HiltAndroidTest
class JointAccountSendTest : BaseTestCase() {

    override val featureToggleOverrides = mapOf(
        FeatureToggles.TWI_1611_JOINT_ACCOUNT_ENABLED.rawName to true,
    )

    private val jointSendBlockedState = "JointAccountSendBlocked"
    private val jointAccountName = "Wallet 2 Joint"
    private val jointAccountMembers = "2 members"
    private val jointAccountToken = "Ethereum"
    private val sendAmount = "0.1"

    @AllureId("14856")
    @DisplayName("Joint account: send blocked when on-chain composition differs")
    @Test
    fun sendBlockedWhenOnChainCompositionDiffersTest() {
        val blockedTitle = getResourceString(R.string.joint_account_send_blocked_title)
        val blockedSubtitle = getResourceString(R.string.joint_account_send_blocked_subtitle)

        setupHooks().run {
            openMainScreenWithJointAccount(SVS_SEED_PHRASE_12, jointSendBlockedState)
            step("Pull to refresh 'Main' screen") {
                pullToRefreshMainScreen()
            }
            step("Assert account '$jointAccountName' is verified with '$jointAccountMembers'") {
                awaitSuccess {
                    onMainScreen {
                        findAccountSectionByNameAndDescription(jointAccountName, jointAccountMembers).assertIsDisplayed()
                    }
                }
            }
            step("Open token '$jointAccountToken' in account '$jointAccountName'") {
                expandAccountAndOpenToken(jointAccountName, jointAccountToken)
            }
            step("Open 'Send' screen") {
                openSendFromTokenDetails()
            }
            step("Assert 'Send' screen is displayed") {
                awaitSuccess { onSendScreen { amountInputTextField.assertIsDisplayed() } }
            }
            step("Type '$sendAmount' in input text field") {
                onSendScreen {
                    amountInputTextField.performClick()
                    amountInputTextField.performTextReplacement(sendAmount)
                }
            }
            step("Click on 'Next' button") {
                onSendScreen { nextButton.clickWhenEnabled() }
            }
            step("Type recipient address") {
                onSendAddressScreen { addressTextField.performTextReplacement(ETHEREUM_RECIPIENT_ADDRESS) }
            }
            step("Click on 'Next' button") {
                awaitSuccess { onSendAddressScreen { addressesShimmer.assertIsNotDisplayed() } }
                onSendAddressScreen { nextButton.clickWhenEnabled() }
            }
            step("Assert 'Create request' button is displayed") {
                awaitSuccess { onSendConfirmScreen { createRequestButton.assertIsDisplayed() } }
            }
            step("Long click on 'Create request' button") {
                onSendConfirmScreen {
                    waitForIdle()
                    createRequestButton.assertIsEnabled()
                    createRequestButton.performTouchInput { longClick(durationMillis = HOLD_DURATION_MS) }
                }
            }
            step("Assert alert title is '$blockedTitle'") {
                awaitSuccess { onDialog { title.assertTextContains(blockedTitle) } }
            }
            step("Assert alert message is '$blockedSubtitle'") {
                onDialog { containerWithText(blockedSubtitle).assertIsDisplayed() }
            }
        }
    }
}