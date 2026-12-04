package com.tangem.tests.moneyaccount

import com.tangem.common.BaseTestCase
import com.tangem.common.constants.MoneyAccountBankOfframpRoute
import com.tangem.common.constants.TangemPayBankAccounts.DUNDER
import com.tangem.common.constants.TangemPayBankAccounts.EMILY
import com.tangem.common.constants.TangemPayBankRoutes
import com.tangem.core.res.R as CoreResR
import com.tangem.scenarios.*
import com.tangem.screens.tangempay.onTangemPayBankWithdrawAmountScreen
import dagger.hilt.android.testing.HiltAndroidTest
import io.github.kakaocup.kakao.common.utilities.getResourceString
import io.qameta.allure.kotlin.AllureId
import io.qameta.allure.kotlin.junit4.DisplayName
import org.junit.Test

@HiltAndroidTest
class MoneyAccountBankWithdrawRouteBodyTest : BaseTestCase() {

    private val moneyAccountProductInstanceId = "mock-money-account-product-id"
    private val amount = "1"
    private val achRoute = TangemPayBankRoutes.ACH.copy(fee = "$1.51")
    private val wireRoute = TangemPayBankRoutes.WIRE.copy(fee = "$15.01")
    private val achSendTotal = "$2.51"
    private val wireSendTotal = "$16.01"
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

    @AllureId("14005")
    @DisplayName("Money account: the bank-offramp route to the user's own personal checking account by ACH")
    @Test
    fun ownPersonalCheckingAchRouteBodyTest() {
        val expectedRoute = MoneyAccountBankOfframpRoute(
            productInstanceId = moneyAccountProductInstanceId,
            rail = achRoute.rail,
            bankAccountType = checking,
            beneficiaryType = individual,
            isThirdParty = false,
            accountNumber = EMILY.accountNumber,
            routingNumber = EMILY.routingNumber,
        )

        setupHooks().run {
            step("Set WireMock scenarios for a Money account bank transfer") { setMoneyAccountBankWithdrawScenarios() }
            step("Open 'Money account' screen") { openMoneyAccount() }
            step("Open 'Send' hub") { openMoneyAccountSendHub() }
            step("Click on 'To personal account' button") { openTangemPayBankWithdrawToPersonalAccount() }
            step("Enter amount '$amount'") { enterTangemPayBankWithdrawAmount(amount) }
            step("Assert '${achRoute.title}' route with fee '${achRoute.fee}' is displayed") {
                flakySafely { onTangemPayBankWithdrawAmountScreen { routeRow(achRoute).assertIsDisplayed() } }
            }
            step("Click on 'Continue' button") { clickTangemPayBankWithdrawAmountContinue() }
            step("Fill in '$ownAccount' '$checkingAccount' recipient '${EMILY.fullName}'") {
                fillTangemPayNewBankRecipient(ownAccount, checkingAccount, EMILY)
            }
            val routesBefore = countMoneyAccountBankWithdrawRoutes(expectedRoute)
            step("Click on 'Send $achSendTotal' button") { clickMoneyAccountBankWithdrawSend(achSendTotal) }
            step("Assert the route is created with $expectedRoute") {
                assertMoneyAccountBankWithdrawRouteSent(expectedRoute, routesBefore)
            }
        }
    }

    @AllureId("14006")
    @DisplayName("Money account: the bank-offramp route to the user's own personal checking account by wire")
    @Test
    fun ownPersonalCheckingWireRouteBodyTest() {
        val expectedRoute = MoneyAccountBankOfframpRoute(
            productInstanceId = moneyAccountProductInstanceId,
            rail = wireRoute.rail,
            bankAccountType = checking,
            beneficiaryType = individual,
            isThirdParty = false,
            accountNumber = EMILY.accountNumber,
            routingNumber = EMILY.routingNumber,
        )

        setupHooks().run {
            step("Set WireMock scenarios for a Money account bank transfer") { setMoneyAccountBankWithdrawScenarios() }
            step("Open 'Money account' screen") { openMoneyAccount() }
            step("Open 'Send' hub") { openMoneyAccountSendHub() }
            step("Click on 'To personal account' button") { openTangemPayBankWithdrawToPersonalAccount() }
            step("Enter amount '$amount'") { enterTangemPayBankWithdrawAmount(amount) }
            step("Choose '${wireRoute.title}' route") { chooseTangemPayBankWithdrawRoute(wireRoute) }
            step("Click on 'Continue' button") { clickTangemPayBankWithdrawAmountContinue() }
            step("Fill in '$ownAccount' '$checkingAccount' recipient '${EMILY.fullName}'") {
                fillTangemPayNewBankRecipient(ownAccount, checkingAccount, EMILY)
            }
            val routesBefore = countMoneyAccountBankWithdrawRoutes(expectedRoute)
            step("Click on 'Send $wireSendTotal' button") { clickMoneyAccountBankWithdrawSend(wireSendTotal) }
            step("Assert the route is created with $expectedRoute") {
                assertMoneyAccountBankWithdrawRouteSent(expectedRoute, routesBefore)
            }
        }
    }

    @AllureId("14007")
    @DisplayName("Money account: the bank-offramp route to the user's own personal savings account by ACH")
    @Test
    fun ownPersonalSavingsAchRouteBodyTest() {
        val expectedRoute = MoneyAccountBankOfframpRoute(
            productInstanceId = moneyAccountProductInstanceId,
            rail = achRoute.rail,
            bankAccountType = savings,
            beneficiaryType = individual,
            isThirdParty = false,
            accountNumber = EMILY.accountNumber,
            routingNumber = EMILY.routingNumber,
        )

        setupHooks().run {
            step("Set WireMock scenarios for a Money account bank transfer") { setMoneyAccountBankWithdrawScenarios() }
            step("Open 'Money account' screen") { openMoneyAccount() }
            step("Open 'Send' hub") { openMoneyAccountSendHub() }
            step("Click on 'To personal account' button") { openTangemPayBankWithdrawToPersonalAccount() }
            step("Enter amount '$amount'") { enterTangemPayBankWithdrawAmount(amount) }
            step("Assert '${achRoute.title}' route with fee '${achRoute.fee}' is displayed") {
                flakySafely { onTangemPayBankWithdrawAmountScreen { routeRow(achRoute).assertIsDisplayed() } }
            }
            step("Click on 'Continue' button") { clickTangemPayBankWithdrawAmountContinue() }
            step("Fill in '$ownAccount' '$savingAccount' recipient '${EMILY.fullName}'") {
                fillTangemPayNewBankRecipient(ownAccount, savingAccount, EMILY)
            }
            val routesBefore = countMoneyAccountBankWithdrawRoutes(expectedRoute)
            step("Click on 'Send $achSendTotal' button") { clickMoneyAccountBankWithdrawSend(achSendTotal) }
            step("Assert the route is created with $expectedRoute") {
                assertMoneyAccountBankWithdrawRouteSent(expectedRoute, routesBefore)
            }
        }
    }

    @AllureId("14008")
    @DisplayName("Money account: the bank-offramp route to the user's own personal savings account by wire")
    @Test
    fun ownPersonalSavingsWireRouteBodyTest() {
        val expectedRoute = MoneyAccountBankOfframpRoute(
            productInstanceId = moneyAccountProductInstanceId,
            rail = wireRoute.rail,
            bankAccountType = savings,
            beneficiaryType = individual,
            isThirdParty = false,
            accountNumber = EMILY.accountNumber,
            routingNumber = EMILY.routingNumber,
        )

        setupHooks().run {
            step("Set WireMock scenarios for a Money account bank transfer") { setMoneyAccountBankWithdrawScenarios() }
            step("Open 'Money account' screen") { openMoneyAccount() }
            step("Open 'Send' hub") { openMoneyAccountSendHub() }
            step("Click on 'To personal account' button") { openTangemPayBankWithdrawToPersonalAccount() }
            step("Enter amount '$amount'") { enterTangemPayBankWithdrawAmount(amount) }
            step("Choose '${wireRoute.title}' route") { chooseTangemPayBankWithdrawRoute(wireRoute) }
            step("Click on 'Continue' button") { clickTangemPayBankWithdrawAmountContinue() }
            step("Fill in '$ownAccount' '$savingAccount' recipient '${EMILY.fullName}'") {
                fillTangemPayNewBankRecipient(ownAccount, savingAccount, EMILY)
            }
            val routesBefore = countMoneyAccountBankWithdrawRoutes(expectedRoute)
            step("Click on 'Send $wireSendTotal' button") { clickMoneyAccountBankWithdrawSend(wireSendTotal) }
            step("Assert the route is created with $expectedRoute") {
                assertMoneyAccountBankWithdrawRouteSent(expectedRoute, routesBefore)
            }
        }
    }

    @AllureId("14009")
    @DisplayName("Money account: the bank-offramp route to a third party's personal checking account by ACH")
    @Test
    fun thirdPartyPersonalCheckingAchRouteBodyTest() {
        val expectedRoute = MoneyAccountBankOfframpRoute(
            productInstanceId = moneyAccountProductInstanceId,
            rail = achRoute.rail,
            bankAccountType = checking,
            beneficiaryType = individual,
            isThirdParty = true,
            accountNumber = EMILY.accountNumber,
            routingNumber = EMILY.routingNumber,
        )

        setupHooks().run {
            step("Set WireMock scenarios for a Money account bank transfer") { setMoneyAccountBankWithdrawScenarios() }
            step("Open 'Money account' screen") { openMoneyAccount() }
            step("Open 'Send' hub") { openMoneyAccountSendHub() }
            step("Click on 'To personal account' button") { openTangemPayBankWithdrawToPersonalAccount() }
            step("Enter amount '$amount'") { enterTangemPayBankWithdrawAmount(amount) }
            step("Assert '${achRoute.title}' route with fee '${achRoute.fee}' is displayed") {
                flakySafely { onTangemPayBankWithdrawAmountScreen { routeRow(achRoute).assertIsDisplayed() } }
            }
            step("Click on 'Continue' button") { clickTangemPayBankWithdrawAmountContinue() }
            step("Fill in '$thirdPartyAccount' '$checkingAccount' recipient '${EMILY.fullName}'") {
                fillTangemPayNewBankRecipient(thirdPartyAccount, checkingAccount, EMILY)
            }
            val routesBefore = countMoneyAccountBankWithdrawRoutes(expectedRoute)
            step("Click on 'Send $achSendTotal' button") { clickMoneyAccountBankWithdrawSend(achSendTotal) }
            step("Assert the route is created with $expectedRoute") {
                assertMoneyAccountBankWithdrawRouteSent(expectedRoute, routesBefore)
            }
        }
    }

    @AllureId("14010")
    @DisplayName("Money account: the bank-offramp route to a third party's personal checking account by wire")
    @Test
    fun thirdPartyPersonalCheckingWireRouteBodyTest() {
        val expectedRoute = MoneyAccountBankOfframpRoute(
            productInstanceId = moneyAccountProductInstanceId,
            rail = wireRoute.rail,
            bankAccountType = checking,
            beneficiaryType = individual,
            isThirdParty = true,
            accountNumber = EMILY.accountNumber,
            routingNumber = EMILY.routingNumber,
        )

        setupHooks().run {
            step("Set WireMock scenarios for a Money account bank transfer") { setMoneyAccountBankWithdrawScenarios() }
            step("Open 'Money account' screen") { openMoneyAccount() }
            step("Open 'Send' hub") { openMoneyAccountSendHub() }
            step("Click on 'To personal account' button") { openTangemPayBankWithdrawToPersonalAccount() }
            step("Enter amount '$amount'") { enterTangemPayBankWithdrawAmount(amount) }
            step("Choose '${wireRoute.title}' route") { chooseTangemPayBankWithdrawRoute(wireRoute) }
            step("Click on 'Continue' button") { clickTangemPayBankWithdrawAmountContinue() }
            step("Fill in '$thirdPartyAccount' '$checkingAccount' recipient '${EMILY.fullName}'") {
                fillTangemPayNewBankRecipient(thirdPartyAccount, checkingAccount, EMILY)
            }
            val routesBefore = countMoneyAccountBankWithdrawRoutes(expectedRoute)
            step("Click on 'Send $wireSendTotal' button") { clickMoneyAccountBankWithdrawSend(wireSendTotal) }
            step("Assert the route is created with $expectedRoute") {
                assertMoneyAccountBankWithdrawRouteSent(expectedRoute, routesBefore)
            }
        }
    }

    @AllureId("14011")
    @DisplayName("Money account: the bank-offramp route to a third party's personal savings account by ACH")
    @Test
    fun thirdPartyPersonalSavingsAchRouteBodyTest() {
        val expectedRoute = MoneyAccountBankOfframpRoute(
            productInstanceId = moneyAccountProductInstanceId,
            rail = achRoute.rail,
            bankAccountType = savings,
            beneficiaryType = individual,
            isThirdParty = true,
            accountNumber = EMILY.accountNumber,
            routingNumber = EMILY.routingNumber,
        )

        setupHooks().run {
            step("Set WireMock scenarios for a Money account bank transfer") { setMoneyAccountBankWithdrawScenarios() }
            step("Open 'Money account' screen") { openMoneyAccount() }
            step("Open 'Send' hub") { openMoneyAccountSendHub() }
            step("Click on 'To personal account' button") { openTangemPayBankWithdrawToPersonalAccount() }
            step("Enter amount '$amount'") { enterTangemPayBankWithdrawAmount(amount) }
            step("Assert '${achRoute.title}' route with fee '${achRoute.fee}' is displayed") {
                flakySafely { onTangemPayBankWithdrawAmountScreen { routeRow(achRoute).assertIsDisplayed() } }
            }
            step("Click on 'Continue' button") { clickTangemPayBankWithdrawAmountContinue() }
            step("Fill in '$thirdPartyAccount' '$savingAccount' recipient '${EMILY.fullName}'") {
                fillTangemPayNewBankRecipient(thirdPartyAccount, savingAccount, EMILY)
            }
            val routesBefore = countMoneyAccountBankWithdrawRoutes(expectedRoute)
            step("Click on 'Send $achSendTotal' button") { clickMoneyAccountBankWithdrawSend(achSendTotal) }
            step("Assert the route is created with $expectedRoute") {
                assertMoneyAccountBankWithdrawRouteSent(expectedRoute, routesBefore)
            }
        }
    }

    @AllureId("14012")
    @DisplayName("Money account: the bank-offramp route to a third party's personal savings account by wire")
    @Test
    fun thirdPartyPersonalSavingsWireRouteBodyTest() {
        val expectedRoute = MoneyAccountBankOfframpRoute(
            productInstanceId = moneyAccountProductInstanceId,
            rail = wireRoute.rail,
            bankAccountType = savings,
            beneficiaryType = individual,
            isThirdParty = true,
            accountNumber = EMILY.accountNumber,
            routingNumber = EMILY.routingNumber,
        )

        setupHooks().run {
            step("Set WireMock scenarios for a Money account bank transfer") { setMoneyAccountBankWithdrawScenarios() }
            step("Open 'Money account' screen") { openMoneyAccount() }
            step("Open 'Send' hub") { openMoneyAccountSendHub() }
            step("Click on 'To personal account' button") { openTangemPayBankWithdrawToPersonalAccount() }
            step("Enter amount '$amount'") { enterTangemPayBankWithdrawAmount(amount) }
            step("Choose '${wireRoute.title}' route") { chooseTangemPayBankWithdrawRoute(wireRoute) }
            step("Click on 'Continue' button") { clickTangemPayBankWithdrawAmountContinue() }
            step("Fill in '$thirdPartyAccount' '$savingAccount' recipient '${EMILY.fullName}'") {
                fillTangemPayNewBankRecipient(thirdPartyAccount, savingAccount, EMILY)
            }
            val routesBefore = countMoneyAccountBankWithdrawRoutes(expectedRoute)
            step("Click on 'Send $wireSendTotal' button") { clickMoneyAccountBankWithdrawSend(wireSendTotal) }
            step("Assert the route is created with $expectedRoute") {
                assertMoneyAccountBankWithdrawRouteSent(expectedRoute, routesBefore)
            }
        }
    }

    @AllureId("14013")
    @DisplayName("Money account: the bank-offramp route to a business checking account by ACH")
    @Test
    fun businessCheckingAchRouteBodyTest() {
        val expectedRoute = MoneyAccountBankOfframpRoute(
            productInstanceId = moneyAccountProductInstanceId,
            rail = achRoute.rail,
            bankAccountType = checking,
            beneficiaryType = business,
            isThirdParty = true,
            accountNumber = DUNDER.accountNumber,
            routingNumber = DUNDER.routingNumber,
        )

        setupHooks().run {
            step("Set WireMock scenarios for a Money account bank transfer") { setMoneyAccountBankWithdrawScenarios() }
            step("Open 'Money account' screen") { openMoneyAccount() }
            step("Open 'Send' hub") { openMoneyAccountSendHub() }
            step("Click on 'To business account' button") { openTangemPayBankWithdrawToBusinessAccount() }
            step("Enter amount '$amount'") { enterTangemPayBankWithdrawAmount(amount) }
            step("Assert '${achRoute.title}' route with fee '${achRoute.fee}' is displayed") {
                flakySafely { onTangemPayBankWithdrawAmountScreen { routeRow(achRoute).assertIsDisplayed() } }
            }
            step("Click on 'Continue' button") { clickTangemPayBankWithdrawAmountContinue() }
            step("Fill in '$checkingAccount' business recipient '${DUNDER.fullName}'") {
                fillTangemPayNewBankRecipient(transferType = null, accountType = checkingAccount, recipient = DUNDER)
            }
            val routesBefore = countMoneyAccountBankWithdrawRoutes(expectedRoute)
            step("Click on 'Send $achSendTotal' button") { clickMoneyAccountBankWithdrawSend(achSendTotal) }
            step("Assert the route is created with $expectedRoute") {
                assertMoneyAccountBankWithdrawRouteSent(expectedRoute, routesBefore)
            }
        }
    }

    @AllureId("14014")
    @DisplayName("Money account: the bank-offramp route to a business checking account by wire")
    @Test
    fun businessCheckingWireRouteBodyTest() {
        val expectedRoute = MoneyAccountBankOfframpRoute(
            productInstanceId = moneyAccountProductInstanceId,
            rail = wireRoute.rail,
            bankAccountType = checking,
            beneficiaryType = business,
            isThirdParty = true,
            accountNumber = DUNDER.accountNumber,
            routingNumber = DUNDER.routingNumber,
        )

        setupHooks().run {
            step("Set WireMock scenarios for a Money account bank transfer") { setMoneyAccountBankWithdrawScenarios() }
            step("Open 'Money account' screen") { openMoneyAccount() }
            step("Open 'Send' hub") { openMoneyAccountSendHub() }
            step("Click on 'To business account' button") { openTangemPayBankWithdrawToBusinessAccount() }
            step("Enter amount '$amount'") { enterTangemPayBankWithdrawAmount(amount) }
            step("Choose '${wireRoute.title}' route") { chooseTangemPayBankWithdrawRoute(wireRoute) }
            step("Click on 'Continue' button") { clickTangemPayBankWithdrawAmountContinue() }
            step("Fill in '$checkingAccount' business recipient '${DUNDER.fullName}'") {
                fillTangemPayNewBankRecipient(transferType = null, accountType = checkingAccount, recipient = DUNDER)
            }
            val routesBefore = countMoneyAccountBankWithdrawRoutes(expectedRoute)
            step("Click on 'Send $wireSendTotal' button") { clickMoneyAccountBankWithdrawSend(wireSendTotal) }
            step("Assert the route is created with $expectedRoute") {
                assertMoneyAccountBankWithdrawRouteSent(expectedRoute, routesBefore)
            }
        }
    }

    @AllureId("14015")
    @DisplayName("Money account: the bank-offramp route to a business savings account by ACH")
    @Test
    fun businessSavingsAchRouteBodyTest() {
        val expectedRoute = MoneyAccountBankOfframpRoute(
            productInstanceId = moneyAccountProductInstanceId,
            rail = achRoute.rail,
            bankAccountType = savings,
            beneficiaryType = business,
            isThirdParty = true,
            accountNumber = DUNDER.accountNumber,
            routingNumber = DUNDER.routingNumber,
        )

        setupHooks().run {
            step("Set WireMock scenarios for a Money account bank transfer") { setMoneyAccountBankWithdrawScenarios() }
            step("Open 'Money account' screen") { openMoneyAccount() }
            step("Open 'Send' hub") { openMoneyAccountSendHub() }
            step("Click on 'To business account' button") { openTangemPayBankWithdrawToBusinessAccount() }
            step("Enter amount '$amount'") { enterTangemPayBankWithdrawAmount(amount) }
            step("Assert '${achRoute.title}' route with fee '${achRoute.fee}' is displayed") {
                flakySafely { onTangemPayBankWithdrawAmountScreen { routeRow(achRoute).assertIsDisplayed() } }
            }
            step("Click on 'Continue' button") { clickTangemPayBankWithdrawAmountContinue() }
            step("Fill in '$savingAccount' business recipient '${DUNDER.fullName}'") {
                fillTangemPayNewBankRecipient(transferType = null, accountType = savingAccount, recipient = DUNDER)
            }
            val routesBefore = countMoneyAccountBankWithdrawRoutes(expectedRoute)
            step("Click on 'Send $achSendTotal' button") { clickMoneyAccountBankWithdrawSend(achSendTotal) }
            step("Assert the route is created with $expectedRoute") {
                assertMoneyAccountBankWithdrawRouteSent(expectedRoute, routesBefore)
            }
        }
    }

    @AllureId("14016")
    @DisplayName("Money account: the bank-offramp route to a business savings account by wire")
    @Test
    fun businessSavingsWireRouteBodyTest() {
        val expectedRoute = MoneyAccountBankOfframpRoute(
            productInstanceId = moneyAccountProductInstanceId,
            rail = wireRoute.rail,
            bankAccountType = savings,
            beneficiaryType = business,
            isThirdParty = true,
            accountNumber = DUNDER.accountNumber,
            routingNumber = DUNDER.routingNumber,
        )

        setupHooks().run {
            step("Set WireMock scenarios for a Money account bank transfer") { setMoneyAccountBankWithdrawScenarios() }
            step("Open 'Money account' screen") { openMoneyAccount() }
            step("Open 'Send' hub") { openMoneyAccountSendHub() }
            step("Click on 'To business account' button") { openTangemPayBankWithdrawToBusinessAccount() }
            step("Enter amount '$amount'") { enterTangemPayBankWithdrawAmount(amount) }
            step("Choose '${wireRoute.title}' route") { chooseTangemPayBankWithdrawRoute(wireRoute) }
            step("Click on 'Continue' button") { clickTangemPayBankWithdrawAmountContinue() }
            step("Fill in '$savingAccount' business recipient '${DUNDER.fullName}'") {
                fillTangemPayNewBankRecipient(transferType = null, accountType = savingAccount, recipient = DUNDER)
            }
            val routesBefore = countMoneyAccountBankWithdrawRoutes(expectedRoute)
            step("Click on 'Send $wireSendTotal' button") { clickMoneyAccountBankWithdrawSend(wireSendTotal) }
            step("Assert the route is created with $expectedRoute") {
                assertMoneyAccountBankWithdrawRouteSent(expectedRoute, routesBefore)
            }
        }
    }
}