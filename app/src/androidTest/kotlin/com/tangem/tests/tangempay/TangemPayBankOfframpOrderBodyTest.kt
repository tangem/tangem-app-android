package com.tangem.tests.tangempay

import com.tangem.common.BaseTestCase
import com.tangem.common.constants.TangemPayBankAccounts.DUNDER
import com.tangem.common.constants.TangemPayBankAccounts.EMILY
import com.tangem.common.constants.TangemPayBankAccounts.JANE
import com.tangem.common.constants.TangemPayBankAccounts.MICHAEL
import com.tangem.common.constants.TangemPayBankOfframpOrder
import com.tangem.common.constants.TangemPayBankRoutes.ACH
import com.tangem.common.constants.TangemPayBankRoutes.WIRE
import com.tangem.core.res.R as CoreResR
import com.tangem.scenarios.*
import dagger.hilt.android.testing.HiltAndroidTest
import io.github.kakaocup.kakao.common.utilities.getResourceString
import io.qameta.allure.kotlin.AllureId
import io.qameta.allure.kotlin.junit4.DisplayName
import org.junit.Test

@HiltAndroidTest
class TangemPayBankOfframpOrderBodyTest : BaseTestCase() {

    private val amount = "5"
    private val amountInCents = 500L
    private val polygonChainId = 137
    private val checking = "CHECKING"
    private val savings = "SAVINGS"
    private val individual = "INDIVIDUAL"
    private val business = "BUSINESS"

    private val ownAccount: String
        get() = getResourceString(CoreResR.string.tangempay_withdraw_bank_transfer_type_own)
    private val thirdPartyAccount: String
        get() = getResourceString(CoreResR.string.tangempay_withdraw_bank_transfer_type_third_party)
    private val checkingAccount: String
        get() = getResourceString(CoreResR.string.tangempay_withdraw_bank_account_type_checking)
    private val savingAccount: String
        get() = getResourceString(CoreResR.string.tangempay_withdraw_bank_account_type_saving)

    @AllureId("14000")
    @DisplayName("Tangem Pay: the bank withdrawal order to the user's own personal savings account by wire")
    @Test
    fun ownPersonalSavingsWireOrderBodyTest() {
        val expectedOrder = TangemPayBankOfframpOrder(
            amountInCents = amountInCents,
            chainId = polygonChainId,
            rail = WIRE.rail,
            bankAccountType = savings,
            beneficiaryType = individual,
            isThirdParty = false,
            accountNumber = MICHAEL.accountNumber,
            bankName = MICHAEL.bankName,
        )

        setupHooks().run {
            step("Set WireMock scenarios for a Tangem Pay bank transfer") { setTangemPayBankOfframpTransferScenarios() }
            step("Open Tangem Pay 'Withdraw' hub") { openTangemPayWithdrawHub() }
            step("Click on 'To personal account' button") { openTangemPayBankWithdrawToPersonalAccount() }
            step("Enter amount '$amount'") { enterTangemPayBankWithdrawAmount(amount) }
            step("Choose '${WIRE.title}' route") { chooseTangemPayBankWithdrawRoute(WIRE) }
            step("Click on 'Continue' button") { clickTangemPayBankWithdrawAmountContinue() }
            step("Fill in '$ownAccount' '$savingAccount' recipient '${MICHAEL.fullName}'") {
                fillTangemPayNewBankRecipient(ownAccount, savingAccount, MICHAEL)
            }
            val ordersBefore = countTangemPayBankOfframpOrders(expectedOrder)
            step("Click on 'Send' button") { clickTangemPayBankWithdrawSend() }
            step("Assert the order is created with $expectedOrder") {
                assertTangemPayBankOfframpOrderSent(expectedOrder, ordersBefore)
            }
        }
    }

    @AllureId("14001")
    @DisplayName("Tangem Pay: the bank withdrawal order to a third party's personal checking account by wire")
    @Test
    fun thirdPartyPersonalCheckingWireOrderBodyTest() {
        val expectedOrder = TangemPayBankOfframpOrder(
            amountInCents = amountInCents,
            chainId = polygonChainId,
            rail = WIRE.rail,
            bankAccountType = checking,
            beneficiaryType = individual,
            isThirdParty = true,
            accountNumber = JANE.accountNumber,
            bankName = JANE.bankName,
        )

        setupHooks().run {
            step("Set WireMock scenarios for a Tangem Pay bank transfer") { setTangemPayBankOfframpTransferScenarios() }
            step("Open Tangem Pay 'Withdraw' hub") { openTangemPayWithdrawHub() }
            step("Click on 'To personal account' button") { openTangemPayBankWithdrawToPersonalAccount() }
            step("Enter amount '$amount'") { enterTangemPayBankWithdrawAmount(amount) }
            step("Choose '${WIRE.title}' route") { chooseTangemPayBankWithdrawRoute(WIRE) }
            step("Click on 'Continue' button") { clickTangemPayBankWithdrawAmountContinue() }
            step("Fill in '$thirdPartyAccount' '$checkingAccount' recipient '${JANE.fullName}'") {
                fillTangemPayNewBankRecipient(thirdPartyAccount, checkingAccount, JANE)
            }
            val ordersBefore = countTangemPayBankOfframpOrders(expectedOrder)
            step("Click on 'Send' button") { clickTangemPayBankWithdrawSend() }
            step("Assert the order is created with $expectedOrder") {
                assertTangemPayBankOfframpOrderSent(expectedOrder, ordersBefore)
            }
        }
    }

    @AllureId("14002")
    @DisplayName("Tangem Pay: the bank withdrawal order to a third party's personal savings account by ACH")
    @Test
    fun thirdPartyPersonalSavingsAchOrderBodyTest() {
        val expectedOrder = TangemPayBankOfframpOrder(
            amountInCents = amountInCents,
            chainId = polygonChainId,
            rail = ACH.rail,
            bankAccountType = savings,
            beneficiaryType = individual,
            isThirdParty = true,
            accountNumber = EMILY.accountNumber,
            bankName = EMILY.bankName,
        )

        setupHooks().run {
            step("Set WireMock scenarios for a Tangem Pay bank transfer") { setTangemPayBankOfframpTransferScenarios() }
            step("Open Tangem Pay 'Withdraw' hub") { openTangemPayWithdrawHub() }
            step("Click on 'To personal account' button") { openTangemPayBankWithdrawToPersonalAccount() }
            step("Enter amount '$amount'") { enterTangemPayBankWithdrawAmount(amount) }
            step("Assert the default source and route") { assertTangemPayBankWithdrawDefaults() }
            step("Click on 'Continue' button") { clickTangemPayBankWithdrawAmountContinue() }
            step("Fill in '$thirdPartyAccount' '$savingAccount' recipient '${EMILY.fullName}'") {
                fillTangemPayNewBankRecipient(thirdPartyAccount, savingAccount, EMILY)
            }
            val ordersBefore = countTangemPayBankOfframpOrders(expectedOrder)
            step("Click on 'Send' button") { clickTangemPayBankWithdrawSend() }
            step("Assert the order is created with $expectedOrder") {
                assertTangemPayBankOfframpOrderSent(expectedOrder, ordersBefore)
            }
        }
    }

    @AllureId("14003")
    @DisplayName("Tangem Pay: the bank withdrawal order to a business checking account by ACH")
    @Test
    fun businessCheckingAchOrderBodyTest() {
        val expectedOrder = TangemPayBankOfframpOrder(
            amountInCents = amountInCents,
            chainId = polygonChainId,
            rail = ACH.rail,
            bankAccountType = checking,
            beneficiaryType = business,
            isThirdParty = true,
            accountNumber = DUNDER.accountNumber,
            bankName = DUNDER.bankName,
        )

        setupHooks().run {
            step("Set WireMock scenarios for a Tangem Pay bank transfer") { setTangemPayBankOfframpTransferScenarios() }
            step("Open Tangem Pay 'Withdraw' hub") { openTangemPayWithdrawHub() }
            step("Click on 'To business account' button") { openTangemPayBankWithdrawToBusinessAccount() }
            step("Enter amount '$amount'") { enterTangemPayBankWithdrawAmount(amount) }
            step("Assert the default source and route") { assertTangemPayBankWithdrawDefaults() }
            step("Click on 'Continue' button") { clickTangemPayBankWithdrawAmountContinue() }
            step("Fill in '$checkingAccount' business recipient '${DUNDER.fullName}'") {
                fillTangemPayNewBankRecipient(transferType = null, accountType = checkingAccount, recipient = DUNDER)
            }
            val ordersBefore = countTangemPayBankOfframpOrders(expectedOrder)
            step("Click on 'Send' button") { clickTangemPayBankWithdrawSend() }
            step("Assert the order is created with $expectedOrder") {
                assertTangemPayBankOfframpOrderSent(expectedOrder, ordersBefore)
            }
        }
    }

    @AllureId("14004")
    @DisplayName("Tangem Pay: the bank withdrawal order to a business savings account by wire")
    @Test
    fun businessSavingsWireOrderBodyTest() {
        val expectedOrder = TangemPayBankOfframpOrder(
            amountInCents = amountInCents,
            chainId = polygonChainId,
            rail = WIRE.rail,
            bankAccountType = savings,
            beneficiaryType = business,
            isThirdParty = true,
            accountNumber = DUNDER.accountNumber,
            bankName = DUNDER.bankName,
        )

        setupHooks().run {
            step("Set WireMock scenarios for a Tangem Pay bank transfer") { setTangemPayBankOfframpTransferScenarios() }
            step("Open Tangem Pay 'Withdraw' hub") { openTangemPayWithdrawHub() }
            step("Click on 'To business account' button") { openTangemPayBankWithdrawToBusinessAccount() }
            step("Enter amount '$amount'") { enterTangemPayBankWithdrawAmount(amount) }
            step("Choose '${WIRE.title}' route") { chooseTangemPayBankWithdrawRoute(WIRE) }
            step("Click on 'Continue' button") { clickTangemPayBankWithdrawAmountContinue() }
            step("Fill in '$savingAccount' business recipient '${DUNDER.fullName}'") {
                fillTangemPayNewBankRecipient(transferType = null, accountType = savingAccount, recipient = DUNDER)
            }
            val ordersBefore = countTangemPayBankOfframpOrders(expectedOrder)
            step("Click on 'Send' button") { clickTangemPayBankWithdrawSend() }
            step("Assert the order is created with $expectedOrder") {
                assertTangemPayBankOfframpOrderSent(expectedOrder, ordersBefore)
            }
        }
    }
}