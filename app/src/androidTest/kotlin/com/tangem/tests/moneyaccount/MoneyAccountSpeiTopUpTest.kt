package com.tangem.tests.moneyaccount

import com.tangem.common.BaseTestCase
import com.tangem.common.constants.TestConstants.TANGEM_PAY_ELIGIBILITY_SCENARIO
import com.tangem.common.utils.assertTextSharedViaChooser
import com.tangem.common.utils.setWireMockScenarioState
import com.tangem.common.utils.stubShareChooserIntent
import com.tangem.core.res.R as CoreResR
import com.tangem.scenarios.*
import com.tangem.screens.VirtualAccountRequisitesBottomSheetPageObject
import com.tangem.screens.moneyaccount.onMoneyAccountAddFundsSheet
import com.tangem.screens.onVirtualAccountRequisitesBottomSheet
import dagger.hilt.android.testing.HiltAndroidTest
import io.github.kakaocup.kakao.common.utilities.getResourceString
import io.qameta.allure.kotlin.AllureId
import io.qameta.allure.kotlin.junit4.DisplayName
import org.junit.Test

@HiltAndroidTest
class MoneyAccountSpeiTopUpTest : BaseTestCase() {

    private val eligibilityState = "PaeraCustomer"
    private val moneyAccountScenario = "tangem_pay_money_account"
    private val moneyAccountActiveState = "AccountActive"
    private val bankCredentialsScenario = "tangem_pay_money_account_bank_credentials"
    private val bankCredentialsSpeiOnlyState = "SpeiOnly"

    private val clabe = "646180157012345678"
    private val speiFeeType = "SPEI"
    private val speiFee = "$2"
    private val exchangeRateFeeType = "EXCHANGE_RATE"
    private val exchangeRate = "1 USD ≈ 17.25 MXN"
    private val minimumDepositText: String
        get() = getResourceString(CoreResR.string.tangempay_bank_transfer_details_minimum_deposit)
    private val minimumDeposit = "$10"
    private val usdTab = "USD"
    private val mxnTab = "MXN"

    @AllureId("14792")
    @DisplayName("Money account: with SPEI as the only rail the MXN details open directly, without tabs")
    @Test
    fun speiOnlyRailOpensMxnDetailsWithoutTabsTest() {
        val exchangeRateTitle = getResourceString(CoreResR.string.tangempay_bank_transfer_details_exchange_rate)
        val sharedText = "${VirtualAccountRequisitesBottomSheetPageObject.CLABE}: $clabe"

        setupHooks().run {
            step("Set WireMock scenario '$TANGEM_PAY_ELIGIBILITY_SCENARIO' to '$eligibilityState'") {
                setWireMockScenarioState(TANGEM_PAY_ELIGIBILITY_SCENARIO, eligibilityState)
            }
            step("Set WireMock scenario '$moneyAccountScenario' to '$moneyAccountActiveState'") {
                setWireMockScenarioState(moneyAccountScenario, moneyAccountActiveState)
            }
            step("Set WireMock scenario '$bankCredentialsScenario' to '$bankCredentialsSpeiOnlyState'") {
                setWireMockScenarioState(bankCredentialsScenario, bankCredentialsSpeiOnlyState)
            }
            step("Open 'Money account' screen") { openMoneyAccount() }
            step("Open 'Add funds' sheet") { openMoneyAccountAddFunds() }
            step("Assert 'From a bank account' description mentions SPEI") {
                flakySafely { onMoneyAccountAddFundsSheet { bankTransferAchAndSpeiDescription.assertIsDisplayed() } }
            }
            step("Stub the system share chooser") { stubShareChooserIntent() }
            step("Open MXN 'Account details' screen") { openMoneyAccountMxnBankDetails(clabe) }
            step("Assert '$usdTab' and '$mxnTab' tabs are not displayed") {
                onVirtualAccountRequisitesBottomSheet {
                    tab(usdTab).assertDoesNotExist()
                    tab(mxnTab).assertDoesNotExist()
                }
            }
            step("Assert '$speiFeeType' fee equals '$speiFee'") {
                onVirtualAccountRequisitesBottomSheet {
                    feeValue(speiFeeType).performScrollTo()
                    feeTitle(speiFeeType).assertTextEquals(speiFeeType)
                    feeValue(speiFeeType).assertTextEquals(speiFee)
                }
            }
            step("Assert '$exchangeRateTitle' equals '$exchangeRate'") {
                onVirtualAccountRequisitesBottomSheet {
                    feeValue(exchangeRateFeeType).performScrollTo()
                    feeTitle(exchangeRateFeeType).assertTextEquals(exchangeRateTitle)
                    feeValue(exchangeRateFeeType).assertTextEquals(exchangeRate)
                }
            }
            step("Assert 'Minimum deposit' equals '$minimumDeposit'") {
                onVirtualAccountRequisitesBottomSheet {
                    minimumDepositValue.performScrollTo()
                    minimumDepositTitle.assertTextEquals(minimumDepositText)
                    minimumDepositValue.assertTextEquals(minimumDeposit)
                }
            }
            step("Assert ACH account number and routing number are not displayed") {
                onVirtualAccountRequisitesBottomSheet {
                    accountNumber.assertDoesNotExist()
                    routingNumber.assertDoesNotExist()
                }
            }
            step("Assert SWIFT warning is not displayed") {
                onVirtualAccountRequisitesBottomSheet { swiftWarning.assertDoesNotExist() }
            }
            step("Click on 'Share' button") {
                onVirtualAccountRequisitesBottomSheet { shareButton.performClick() }
            }
            step("Assert the shared text is '$sharedText'") {
                flakySafely { assertTextSharedViaChooser(sharedText, times = 1) }
            }
        }
    }
}