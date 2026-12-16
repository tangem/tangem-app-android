package com.tangem.tests.tangempay

import com.tangem.common.BaseTestCase
import com.tangem.common.constants.TestConstants.TANGEM_PAY_ACCESS_CODE
import com.tangem.common.constants.TestConstants.TANGEM_PAY_ELIGIBILITY_SCENARIO
import com.tangem.common.constants.TestConstants.WAIT_UNTIL_TIMEOUT
import com.tangem.common.constants.TestConstants.WAIT_UNTIL_TIMEOUT_LONG
import com.tangem.common.extensions.getQuantityString
import com.tangem.common.utils.setWireMockScenarioState
import com.tangem.core.res.R as CoreResR
import com.tangem.scenarios.MONEY_ACCOUNT_ADDRESS_HEX
import com.tangem.scenarios.countMoneyAccountBankingOrders
import com.tangem.scenarios.disableMoneyAccountKeyDerivationWithAccessCode
import com.tangem.scenarios.enableMoneyAccountKeyDerivationWithAccessCode
import com.tangem.scenarios.enterHotWalletUnlockAccessCode
import com.tangem.scenarios.expandTangemPayGroup
import com.tangem.scenarios.findLatestMoneyAccountBankingOrder
import com.tangem.scenarios.openMainWithMoneyAccountWallet
import com.tangem.scenarios.waitForHotWalletUnlockDialog
import com.tangem.screens.moneyaccount.onMoneyAccountActivationSheet
import com.tangem.screens.tangempay.onTangemPayGroup
import com.tangem.screens.tangempay.onTangemPayOnboardingSuccessScreen
import dagger.hilt.android.testing.HiltAndroidTest
import io.github.kakaocup.kakao.common.utilities.getResourceString
import io.qameta.allure.kotlin.AllureId
import io.qameta.allure.kotlin.junit4.DisplayName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@HiltAndroidTest
class TangemPayGroupMoneyAccountActivationTest : BaseTestCase() {

    private val eligibilityState = "PaeraCustomer"
    private val moneyAccountScenario = "tangem_pay_money_account"
    private val accountNotStartedState = "AccountNotStarted"
    private val accountIssuingState = "AccountIssuing"

    private val moneyAccountName = getResourceString(CoreResR.string.money_account_main_name)
    private val threeAccountsLabel = getQuantityString(CoreResR.plurals.tangempay_main_group_subtitle, 3, 3)

    @AllureId("14112")
    @DisplayName("Pay group: Details on a not-started USD account opens the consent dialog")
    @Test
    fun detailsOpensConsentDialogTest() {
        setupHooks().run {
            step("Set WireMock scenario '$TANGEM_PAY_ELIGIBILITY_SCENARIO' to '$eligibilityState'") {
                setWireMockScenarioState(TANGEM_PAY_ELIGIBILITY_SCENARIO, eligibilityState)
            }
            step("Set WireMock scenario '$moneyAccountScenario' to '$accountNotStartedState'") {
                setWireMockScenarioState(moneyAccountScenario, accountNotStartedState)
            }
            step("Open 'Main' screen of the wallet with Tangem Pay") { openMainWithMoneyAccountWallet() }
            step("Expand 'Pay' group") { expandTangemPayGroup(threeAccountsLabel) }
            step("Click on 'Details' button") { onTangemPayGroup { moneyAccountDetailsButton.performClick() } }
            step("Assert consent dialog title '$moneyAccountName' is displayed") {
                flakySafely(WAIT_UNTIL_TIMEOUT) {
                    onMoneyAccountActivationSheet { titleNextToDescription.assertIsDisplayed() }
                }
            }
            step("Assert consent dialog description is displayed") {
                onMoneyAccountActivationSheet { description.assertIsDisplayed() }
            }
            step("Assert 'Activate' button is displayed") {
                onMoneyAccountActivationSheet { activateButton.assertIsDisplayed() }
            }
            step("Assert 'Later' button is displayed") {
                onMoneyAccountActivationSheet { laterButton.assertIsDisplayed() }
            }
            step("Assert the terms notice is displayed") {
                onMoneyAccountActivationSheet { termsNotice.assertIsDisplayed() }
            }
        }
    }

    @AllureId("14113")
    @DisplayName("Pay group: Activate with the access code opens 'Creating your USD account'")
    @Test
    fun activateOpensCreatingUsdAccountScreenTest() {
        setupHooks(
            additionalBeforeSection = { enableMoneyAccountKeyDerivationWithAccessCode() },
            additionalAfterSection = { disableMoneyAccountKeyDerivationWithAccessCode() },
        ).run {
            step("Set WireMock scenario '$TANGEM_PAY_ELIGIBILITY_SCENARIO' to '$eligibilityState'") {
                setWireMockScenarioState(TANGEM_PAY_ELIGIBILITY_SCENARIO, eligibilityState)
            }
            step("Set WireMock scenario '$moneyAccountScenario' to '$accountNotStartedState'") {
                setWireMockScenarioState(moneyAccountScenario, accountNotStartedState)
            }
            step("Open 'Main' screen of the wallet with Tangem Pay") {
                openMainWithMoneyAccountWallet(accessCode = TANGEM_PAY_ACCESS_CODE)
            }
            step("Expand 'Pay' group") { expandTangemPayGroup(threeAccountsLabel) }
            step("Click on 'Details' button") { onTangemPayGroup { moneyAccountDetailsButton.performClick() } }
            step("Assert 'Activate' button is displayed") {
                flakySafely(WAIT_UNTIL_TIMEOUT) { onMoneyAccountActivationSheet { activateButton.assertIsDisplayed() } }
            }
            step("Set WireMock scenario '$moneyAccountScenario' to '$accountIssuingState'") {
                setWireMockScenarioState(moneyAccountScenario, accountIssuingState)
            }
            step("Click on 'Activate' button") { onMoneyAccountActivationSheet { activateButton.performClick() } }
            step("Confirm with the access code") { enterHotWalletUnlockAccessCode(TANGEM_PAY_ACCESS_CODE) }
            step("Assert 'Creating your USD account' title is displayed") {
                flakySafely(WAIT_UNTIL_TIMEOUT_LONG) {
                    onTangemPayOnboardingSuccessScreen { moneyAccountTitle.assertIsDisplayed() }
                }
            }
            step("Assert 'We're getting your account ready' description is displayed") {
                onTangemPayOnboardingSuccessScreen { moneyAccountDescription.assertIsDisplayed() }
            }
            step("Click on 'Close' button") { onTangemPayOnboardingSuccessScreen { closeButton.performClick() } }
            step("Assert '$moneyAccountName' row is displayed on 'Main' screen") {
                flakySafely(WAIT_UNTIL_TIMEOUT) {
                    onTangemPayGroup { moneyAccountRowWithText(moneyAccountName).assertIsDisplayed() }
                }
            }
        }
    }

    @AllureId("14126")
    @DisplayName("Pay group: Later keeps the USD account row with Details on Main")
    @Test
    fun laterKeepsUsdAccountRowWithDetailsTest() {
        setupHooks().run {
            step("Set WireMock scenario '$TANGEM_PAY_ELIGIBILITY_SCENARIO' to '$eligibilityState'") {
                setWireMockScenarioState(TANGEM_PAY_ELIGIBILITY_SCENARIO, eligibilityState)
            }
            step("Set WireMock scenario '$moneyAccountScenario' to '$accountNotStartedState'") {
                setWireMockScenarioState(moneyAccountScenario, accountNotStartedState)
            }
            step("Open 'Main' screen of the wallet with Tangem Pay") { openMainWithMoneyAccountWallet() }
            step("Expand 'Pay' group") { expandTangemPayGroup(threeAccountsLabel) }
            step("Click on 'Details' button") { onTangemPayGroup { moneyAccountDetailsButton.performClick() } }
            step("Assert 'Later' button is displayed") {
                flakySafely(WAIT_UNTIL_TIMEOUT) { onMoneyAccountActivationSheet { laterButton.assertIsDisplayed() } }
            }
            step("Click on 'Later' button") { onMoneyAccountActivationSheet { laterButton.performClick() } }
            step("Assert consent dialog is not displayed") {
                flakySafely(WAIT_UNTIL_TIMEOUT) { onMoneyAccountActivationSheet { description.assertDoesNotExist() } }
            }
            step("Assert '$moneyAccountName' row with 'Details' button is displayed") {
                onTangemPayGroup {
                    moneyAccountRowWithText(moneyAccountName).assertIsDisplayed()
                    moneyAccountDetailsButton.assertIsDisplayed()
                }
            }
        }
    }

    @AllureId("14127")
    @DisplayName("Pay group: Activate asks for the access code and sends the USD account order")
    @Test
    fun activateAsksForAccessCodeAndSendsBankingAccountOrderTest() {
        val expectedOrderType = "ACCOUNT_ISSUE_BANKING_RAIN"
        val expectedSpecificationName = "SP_000012"
        val expectedDepositAddress = "0x$MONEY_ACCOUNT_ADDRESS_HEX"
        val signaturePattern = Regex("^(0x)?[0-9a-fA-F]{130}$")
        var ordersBefore = 0

        setupHooks(
            additionalBeforeSection = { enableMoneyAccountKeyDerivationWithAccessCode() },
            additionalAfterSection = { disableMoneyAccountKeyDerivationWithAccessCode() },
        ).run {
            step("Set WireMock scenario '$TANGEM_PAY_ELIGIBILITY_SCENARIO' to '$eligibilityState'") {
                setWireMockScenarioState(TANGEM_PAY_ELIGIBILITY_SCENARIO, eligibilityState)
            }
            step("Set WireMock scenario '$moneyAccountScenario' to '$accountNotStartedState'") {
                setWireMockScenarioState(moneyAccountScenario, accountNotStartedState)
            }
            step("Open 'Main' screen of the wallet with Tangem Pay") {
                openMainWithMoneyAccountWallet(accessCode = TANGEM_PAY_ACCESS_CODE)
            }
            step("Expand 'Pay' group") { expandTangemPayGroup(threeAccountsLabel) }
            step("Click on 'Details' button") { onTangemPayGroup { moneyAccountDetailsButton.performClick() } }
            step("Assert 'Activate' button is displayed") {
                flakySafely(WAIT_UNTIL_TIMEOUT) { onMoneyAccountActivationSheet { activateButton.assertIsDisplayed() } }
            }
            step("Set WireMock scenario '$moneyAccountScenario' to '$accountIssuingState'") {
                setWireMockScenarioState(moneyAccountScenario, accountIssuingState)
            }
            step("Count USD account orders sent so far") { ordersBefore = countMoneyAccountBankingOrders() }
            step("Click on 'Activate' button") { onMoneyAccountActivationSheet { activateButton.performClick() } }
            step("Assert access code dialog is displayed") { waitForHotWalletUnlockDialog() }
            step("Assert no USD account order is sent before the access code") {
                assertEquals(ordersBefore, countMoneyAccountBankingOrders())
            }
            step("Confirm with the access code") { enterHotWalletUnlockAccessCode(TANGEM_PAY_ACCESS_CODE) }
            step("Assert one USD account order is sent") {
                flakySafely(WAIT_UNTIL_TIMEOUT_LONG) {
                    assertEquals(ordersBefore + 1, countMoneyAccountBankingOrders())
                }
            }
            step("Assert the order's 'X-Idempotency-Key', type, specification, address and signature") {
                val order = findLatestMoneyAccountBankingOrder()
                assertTrue("'X-Idempotency-Key' must not be empty", order.idempotencyKey.isNotBlank())
                assertEquals(expectedOrderType, order.type)
                assertEquals(expectedSpecificationName, order.specificationName)
                assertEquals(expectedDepositAddress, order.depositAddress.lowercase())
                assertTrue("Unexpected signature '${order.signature}'", signaturePattern.matches(order.signature))
            }
        }
    }
}