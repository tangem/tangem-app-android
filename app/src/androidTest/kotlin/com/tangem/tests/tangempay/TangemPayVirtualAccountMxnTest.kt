package com.tangem.tests.tangempay

import com.tangem.common.BaseTestCase
import com.tangem.common.constants.TestConstants.TANGEM_PAY_ELIGIBILITY_CHANNELS_SCENARIO
import com.tangem.common.constants.TestConstants.TANGEM_PAY_ELIGIBILITY_SCENARIO
import com.tangem.common.constants.TestConstants.WAIT_UNTIL_TIMEOUT_LONG
import com.tangem.common.extensions.getQuantityString
import com.tangem.common.utils.setWireMockScenarioState
import com.tangem.core.res.R as CoreResR
import com.tangem.scenarios.*
import com.tangem.screens.VirtualAccountRequisitesBottomSheetPageObject
import com.tangem.screens.onVirtualAccountRequisitesBottomSheet
import com.tangem.screens.tangempay.onTangemPayAddFundsSheet
import dagger.hilt.android.testing.HiltAndroidTest
import io.github.kakaocup.kakao.common.utilities.getResourceString
import io.qameta.allure.kotlin.AllureId
import io.qameta.allure.kotlin.junit4.DisplayName
import org.junit.Test

@HiltAndroidTest
class TangemPayVirtualAccountMxnTest : BaseTestCase() {

    private val eligibilityState = "PaeraCustomer"
    private val vaChannelsState = "VirtualAccount"
    private val moneyAccountScenario = "tangem_pay_money_account"
    private val moneyAccountActiveState = "AccountActive"
    private val customerScenario = "tangem_pay_money_account_customer"
    private val customerCardVirtualAccountState = "BankingBasicCardVirtualAccount"
    private val moneyAccountCredentialsScenario = "tangem_pay_money_account_bank_credentials"
    private val speiAndAchCredentialsState = "SpeiAndAch"
    private val bankCredentialsScenario = "tangem_pay_bank_credentials"
    private val bankCredentialsAmountLimitsState = "AmountLimits"

    private val railsQueryParam = "rails"
    private val expectedAccountNumber = "1234567890"
    private val minimumDepositText: String
        get() = getResourceString(CoreResR.string.tangempay_bank_transfer_details_minimum_deposit)
    private val minimumDeposit = "$5"
    private val usdTab = "USD"
    private val mxnTab = "MXN"

    @AllureId("14789")
    @DisplayName("Tangem Pay: the payment account bank details have no MXN tab and show the minimum deposit")
    @Test
    fun paymentAccountBankDetailsHaveNoMxnTabTest() {
        val threeAccountsLabel = getQuantityString(CoreResR.plurals.tangempay_main_group_subtitle, 3, 3)

        setupHooks().run {
            step("Set WireMock scenario '$TANGEM_PAY_ELIGIBILITY_SCENARIO' to '$eligibilityState'") {
                setWireMockScenarioState(TANGEM_PAY_ELIGIBILITY_SCENARIO, eligibilityState)
            }
            step("Set WireMock scenario '$TANGEM_PAY_ELIGIBILITY_CHANNELS_SCENARIO' to '$vaChannelsState'") {
                setWireMockScenarioState(TANGEM_PAY_ELIGIBILITY_CHANNELS_SCENARIO, vaChannelsState)
            }
            step("Set WireMock scenario '$moneyAccountScenario' to '$moneyAccountActiveState'") {
                setWireMockScenarioState(moneyAccountScenario, moneyAccountActiveState)
            }
            step("Set WireMock scenario '$customerScenario' to '$customerCardVirtualAccountState'") {
                setWireMockScenarioState(customerScenario, customerCardVirtualAccountState)
            }
            step("Set WireMock scenario '$moneyAccountCredentialsScenario' to '$speiAndAchCredentialsState'") {
                setWireMockScenarioState(moneyAccountCredentialsScenario, speiAndAchCredentialsState)
            }
            step("Set WireMock scenario '$bankCredentialsScenario' to '$bankCredentialsAmountLimitsState'") {
                setWireMockScenarioState(bankCredentialsScenario, bankCredentialsAmountLimitsState)
            }
            val credentialsRequestsBefore = countTangemPayBankCredentialsRequests()
            val railsBefore = findTangemPayBankCredentialsRails()
            step("Open 'Main' screen of the wallet with Tangem Pay") { openMainWithMoneyAccountWallet() }
            step("Expand 'Pay' group") { expandTangemPayGroup(threeAccountsLabel) }
            step("Click on Tangem Pay card row") { clickTangemPayTileUntilPaymentAccountOpens() }
            step("Open 'Add funds' sheet") { openTangemPayAddFunds() }
            step("Assert 'From a bank account' description mentions ACH only") {
                flakySafely { onTangemPayAddFundsSheet { bankTransferAvailableDescription.assertIsDisplayed() } }
            }
            step("Assert 'From a bank account' description does not mention SPEI") {
                onTangemPayAddFundsSheet { bankTransferAchAndSpeiDescription.assertDoesNotExist() }
            }
            step("Click on 'From a bank account' option") {
                onTangemPayAddFundsSheet { bankTransferOption.performClick() }
            }
            step("Assert account number '$expectedAccountNumber' is displayed") {
                onVirtualAccountRequisitesBottomSheet {
                    flakySafely(WAIT_UNTIL_TIMEOUT_LONG) { accountNumber.assertTextEquals(expectedAccountNumber) }
                }
            }
            step("Assert '$usdTab' and '$mxnTab' tabs are not displayed") {
                onVirtualAccountRequisitesBottomSheet {
                    tab(usdTab).assertDoesNotExist()
                    tab(mxnTab).assertDoesNotExist()
                }
            }
            step("Assert 'CLABE' is not displayed") {
                onVirtualAccountRequisitesBottomSheet {
                    requisiteValue(VirtualAccountRequisitesBottomSheetPageObject.CLABE).assertDoesNotExist()
                }
            }
            step("Assert 'Limitations' block shows 'Minimum deposit' '$minimumDeposit'") {
                onVirtualAccountRequisitesBottomSheet {
                    limitationsTitle.performScrollTo()
                    limitationsTitle.assertIsDisplayed()
                    minimumDepositValue.performScrollTo()
                    minimumDepositTitle.assertTextEquals(minimumDepositText)
                    minimumDepositValue.assertTextEquals(minimumDeposit)
                }
            }
            step("Assert bank credentials are requested without '$railsQueryParam' query parameter") {
                assertTangemPayBankCredentialsRequestedWithoutRails(credentialsRequestsBefore, railsBefore)
            }
        }
    }
}