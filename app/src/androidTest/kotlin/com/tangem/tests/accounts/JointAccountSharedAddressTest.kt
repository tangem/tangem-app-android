package com.tangem.tests.accounts

import com.tangem.common.BaseTestCase
import com.tangem.common.constants.TestConstants.SECOND_SVS_SEED_PHRASE_12
import com.tangem.common.constants.TestConstants.SVS_SEED_PHRASE_12
import com.tangem.common.constants.TestConstants.USER_TOKENS_API_SCENARIO
import com.tangem.common.utils.setWireMockScenarioState
import com.tangem.core.configtoggle.FeatureToggles
import com.tangem.scenarios.assertDisplayedAddressEqualsIgnoringCase
import com.tangem.scenarios.expandAccountAndOpenToken
import com.tangem.scenarios.goToQrCodeBottomSheet
import com.tangem.scenarios.openMainScreenWithExistingHotWallet
import com.tangem.scenarios.openReceiveViaAddFunds
import com.tangem.scenarios.pullToRefreshMainScreen
import com.tangem.scenarios.synchronizeAddresses
import com.tangem.scenarios.waitForAddressesGenerated
import com.tangem.screens.onMainScreen
import dagger.hilt.android.testing.HiltAndroidTest
import io.qameta.allure.kotlin.AllureId
import io.qameta.allure.kotlin.junit4.DisplayName
import org.junit.Test

@HiltAndroidTest
class JointAccountSharedAddressTest : BaseTestCase() {

    override val featureToggleOverrides = mapOf(
        FeatureToggles.TWI_1611_JOINT_ACCOUNT_ENABLED.rawName to true,
    )

    private val jointActiveState = "JointAccountActive"
    private val jointAccountName = "Wallet 2 Joint"
    private val jointAccountMembers = "2 members"
    private val jointAccountToken = "Ethereum"
    private val safeAddress = "0x53FaFa1CFD0E5Bb97ddf05C554E463075A1878eD"

    @AllureId("14855")
    @DisplayName("Joint account: active joint account shows a single Safe address")
    @Test
    fun activeJointAccountShowsSingleSafeAddressTest() {
        assertMemberSeesSafeAddress(SVS_SEED_PHRASE_12)
    }

    @AllureId("14928")
    @DisplayName("Joint account: second member wallet shows the same Safe address")
    @Test
    fun secondMemberWalletShowsSameSafeAddressTest() {
        assertMemberSeesSafeAddress(SECOND_SVS_SEED_PHRASE_12)
    }

    private fun assertMemberSeesSafeAddress(seedPhrase: String) {
        setupHooks().run {
            step("Set WireMock scenario '$USER_TOKENS_API_SCENARIO' to '$jointActiveState'") {
                setWireMockScenarioState(USER_TOKENS_API_SCENARIO, jointActiveState)
            }
            step("Open 'Main' screen with existing hot wallet") {
                openMainScreenWithExistingHotWallet(seedPhrase)
            }
            step("Generate missing addresses") {
                synchronizeAddresses(assertBalance = false)
                waitForAddressesGenerated()
            }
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
            step("Open 'Receive' via 'Add funds'") {
                openReceiveViaAddFunds()
            }
            step("Go to QR code bottom sheet") {
                goToQrCodeBottomSheet()
            }
            step("Assert displayed address equals Safe address '$safeAddress'") {
                assertDisplayedAddressEqualsIgnoringCase(safeAddress)
            }
        }
    }
}