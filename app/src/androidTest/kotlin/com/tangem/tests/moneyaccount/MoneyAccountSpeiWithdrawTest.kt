package com.tangem.tests.moneyaccount

import com.tangem.common.BaseTestCase
import com.tangem.common.constants.MoneyAccountSpeiQuoteRecipient
import com.tangem.common.constants.TangemPayBankAccounts.JOHN
import com.tangem.common.constants.TangemPayBankRoutes
import com.tangem.common.constants.TangemPaySpeiRecipients.HANAKO
import com.tangem.common.constants.TangemPaySpeiRecipients.JUAN
import com.tangem.common.constants.TangemPaySpeiRecipients.MARIA
import com.tangem.common.constants.TangemPaySpeiRecipients.PANAM
import com.tangem.common.constants.TangemPaySpeiRecipients.SABURO
import com.tangem.common.utils.setWireMockScenarioState
import com.tangem.core.res.R as CoreResR
import com.tangem.scenarios.*
import com.tangem.screens.tangempay.TangemPayBankWithdrawField
import com.tangem.screens.tangempay.onTangemPayBankWithdrawAmountScreen
import com.tangem.screens.tangempay.onTangemPayBankWithdrawFormScreen
import com.tangem.screens.tangempay.onTangemPayBankWithdrawPreviewScreen
import dagger.hilt.android.testing.HiltAndroidTest
import io.github.kakaocup.kakao.common.utilities.getResourceString
import io.qameta.allure.kotlin.AllureId
import io.qameta.allure.kotlin.junit4.DisplayName
import org.junit.Assert.assertEquals
import org.junit.Test

@HiltAndroidTest
class MoneyAccountSpeiWithdrawTest : BaseTestCase() {

    private val optionsScenario = "tangem_pay_bank_offramp_options"
    private val optionsSpeiState = "Spei"
    private val bankAccountsScenario = "tangem_pay_bank_accounts"
    private val amount = "3"
    private val speiRoute = TangemPayBankRoutes.SPEI.copy(fee = "$1.01")
    private val speiPreviewRoute = speiRoute.copy(fee = "~$1.01")

    @AllureId("14591")
    @DisplayName("Money account: saved SPEI recipients are suggested by the CLABE prefix")
    @Test
    fun speiClabeSuggestionsByPrefixTest() {
        val bankAccountsSuggestionsState = "SpeiSuggestions"
        val clabePrefix = "082"

        setupHooks().run {
            step("Set WireMock scenarios for a Money account bank transfer") { setMoneyAccountBankWithdrawScenarios() }
            step("Set WireMock scenario '$optionsScenario' to '$optionsSpeiState'") {
                setWireMockScenarioState(optionsScenario, optionsSpeiState)
            }
            step("Set WireMock scenario '$bankAccountsScenario' to '$bankAccountsSuggestionsState'") {
                setWireMockScenarioState(bankAccountsScenario, bankAccountsSuggestionsState)
            }
            step("Open 'Money account' screen") { openMoneyAccount() }
            step("Open 'Send' hub") { openMoneyAccountSendHub() }
            step("Open SPEI recipient form for amount '$amount'") {
                openMoneyAccountSpeiRecipientForm(amount, speiRoute)
            }
            step("Enter '$clabePrefix' into 'CLABE' field") {
                enterTangemPayBankWithdrawField(TangemPayBankWithdrawField.Clabe, clabePrefix)
            }
            listOf(HANAKO, PANAM, SABURO).forEach { recipient ->
                step("Assert suggestion '${recipient.suggestion}' is displayed") {
                    flakySafely {
                        onTangemPayBankWithdrawFormScreen { clabeSuggestion(recipient.suggestion).assertIsDisplayed() }
                    }
                }
            }
            step("Assert suggestion '${MARIA.suggestion}' is not displayed") {
                onTangemPayBankWithdrawFormScreen { clabeSuggestion(MARIA.suggestion).assertDoesNotExist() }
            }
        }
    }

    @AllureId("14768")
    @DisplayName("Money account: a SPEI withdrawal below the rail minimum is blocked")
    @Test
    fun speiAmountBelowRailMinimumTest() {
        val belowMinimumAmount = "2.99"
        val belowMinimumWithFeeAboveAmount = "2.50"
        val minimumAmount = "3"
        val minimumError = getResourceString(CoreResR.string.tangempay_withdraw_bank_amount_error_min, "$3")

        setupHooks().run {
            step("Set WireMock scenarios for a Money account bank transfer") { setMoneyAccountBankWithdrawScenarios() }
            step("Set WireMock scenario '$optionsScenario' to '$optionsSpeiState'") {
                setWireMockScenarioState(optionsScenario, optionsSpeiState)
            }
            step("Open 'Money account' screen") { openMoneyAccount() }
            step("Open 'Send' hub") { openMoneyAccountSendHub() }
            step("Click on 'To personal account' button") { openTangemPayBankWithdrawToPersonalAccount() }
            step("Choose '${speiRoute.title}' route") { chooseTangemPayBankWithdrawRoute(speiRoute) }
            listOf(belowMinimumAmount, belowMinimumWithFeeAboveAmount).forEach { belowMinimum ->
                step("Enter amount '$belowMinimum'") { enterTangemPayBankWithdrawAmount(belowMinimum) }
                step("Assert '$minimumError' is displayed") {
                    flakySafely {
                        onTangemPayBankWithdrawAmountScreen { amountError(minimumError).assertIsDisplayed() }
                    }
                }
                step("Assert 'Continue' button is disabled") {
                    onTangemPayBankWithdrawAmountScreen { continueButton.assertIsNotEnabled() }
                }
            }
            step("Enter amount '$minimumAmount'") { enterTangemPayBankWithdrawAmount(minimumAmount) }
            step("Assert 'Continue' button is enabled") {
                flakySafely { onTangemPayBankWithdrawAmountScreen { continueButton.assertIsEnabled() } }
            }
            step("Assert '$minimumError' is not displayed") {
                onTangemPayBankWithdrawAmountScreen { amountError(minimumError).assertDoesNotExist() }
            }
        }
    }

    @AllureId("14771")
    @DisplayName("Money account: the SPEI CLABE is validated by length and check digit")
    @Test
    fun speiClabeValidationTest() {
        val shortClabe = "64618011040000000"
        val wrongCheckDigitClabe = "646180110400000008"
        val clabeError = getResourceString(CoreResR.string.tangempay_withdraw_bank_field_error_clabe)

        setupHooks().run {
            step("Set WireMock scenarios for a Money account bank transfer") { setMoneyAccountBankWithdrawScenarios() }
            step("Set WireMock scenario '$optionsScenario' to '$optionsSpeiState'") {
                setWireMockScenarioState(optionsScenario, optionsSpeiState)
            }
            step("Open 'Money account' screen") { openMoneyAccount() }
            step("Open 'Send' hub") { openMoneyAccountSendHub() }
            step("Open SPEI recipient form for amount '$amount'") {
                openMoneyAccountSpeiRecipientForm(amount, speiRoute)
            }
            listOf(shortClabe, wrongCheckDigitClabe).forEach { invalidClabe ->
                step("Assert '$clabeError' is displayed for CLABE '$invalidClabe'") {
                    assertTangemPayBankWithdrawFieldError(
                        field = TangemPayBankWithdrawField.Clabe,
                        value = invalidClabe,
                        blurField = TangemPayBankWithdrawField.FirstName,
                        error = clabeError,
                    )
                }
            }
            step("Enter '${JUAN.firstName}' into 'First name' field") {
                enterTangemPayBankWithdrawField(TangemPayBankWithdrawField.FirstName, JUAN.firstName)
            }
            step("Enter '${JUAN.lastName}' into 'Last name' field") {
                enterTangemPayBankWithdrawField(TangemPayBankWithdrawField.LastName, JUAN.lastName)
            }
            val quotesBefore = countMoneyAccountSpeiQuotes()
            step("Click on 'Continue' button") { clickTangemPayBankWithdrawFormContinue() }
            step("Assert '$clabeError' is still displayed under 'CLABE' field") {
                flakySafely {
                    onTangemPayBankWithdrawFormScreen {
                        fieldError(TangemPayBankWithdrawField.Clabe, clabeError).assertIsDisplayed()
                    }
                }
            }
            step("Assert 'Confirm transfer' screen is not displayed") {
                onTangemPayBankWithdrawPreviewScreen { title.assertDoesNotExist() }
            }
            step("Assert no SPEI quote is requested") {
                assertEquals(quotesBefore, countMoneyAccountSpeiQuotes())
            }
            step("Assert '$clabeError' is not displayed for CLABE '${JUAN.clabe}'") {
                assertTangemPayBankWithdrawFieldValid(
                    field = TangemPayBankWithdrawField.Clabe,
                    value = JUAN.clabe,
                    blurField = TangemPayBankWithdrawField.FirstName,
                    error = clabeError,
                )
            }
            step("Click on 'Continue' button") { clickTangemPayBankWithdrawFormContinue() }
            step("Assert 'Confirm transfer' screen is displayed") {
                flakySafely { onTangemPayBankWithdrawPreviewScreen { title.assertIsDisplayed() } }
            }
        }
    }

    @AllureId("14773")
    @DisplayName("Money account: SPEI is not offered to a saved US recipient")
    @Test
    fun speiNotOfferedToUsRecipientTest() {
        val bankAccountsTwoAccountsState = "TwoAccounts"
        val achRoute = TangemPayBankRoutes.ACH.copy(fee = "$1.51")

        setupHooks().run {
            step("Set WireMock scenarios for a Money account bank transfer") { setMoneyAccountBankWithdrawScenarios() }
            step("Set WireMock scenario '$optionsScenario' to '$optionsSpeiState'") {
                setWireMockScenarioState(optionsScenario, optionsSpeiState)
            }
            step("Set WireMock scenario '$bankAccountsScenario' to '$bankAccountsTwoAccountsState'") {
                setWireMockScenarioState(bankAccountsScenario, bankAccountsTwoAccountsState)
            }
            step("Open 'Money account' screen") { openMoneyAccount() }
            step("Open 'Send' hub") { openMoneyAccountSendHub() }
            step("Open recent recipient '${JOHN.shortName}'") { openTangemPayRecentRecipient(JOHN) }
            step("Assert '${achRoute.title}' route with fee '${achRoute.fee}' is displayed") {
                flakySafely { onTangemPayBankWithdrawAmountScreen { routeRow(achRoute).assertIsDisplayed() } }
            }
            step("Assert the route row does not open 'Choose transfer method' sheet") {
                onTangemPayBankWithdrawAmountScreen { routeSelector.assertHasNoClickAction() }
            }
            step("Assert '${speiRoute.title}' route is not displayed") {
                onTangemPayBankWithdrawAmountScreen { routeRowWithTitle(speiRoute.title).assertDoesNotExist() }
            }
        }
    }

    @AllureId("14775")
    @DisplayName("Money account: a new SPEI recipient is sent in the quote and saved")
    @Test
    fun speiNewRecipientQuoteBodyAndSavingTest() {
        val bankAccountsNewRecipientState = "SpeiNewRecipient"
        val savedClabePrefix = "646"
        val expectedRecipient = MoneyAccountSpeiQuoteRecipient(
            currency = "MXN",
            rail = "SPEI",
            isThirdParty = false,
            accountNumber = JUAN.clabe,
            firstName = JUAN.firstName,
            lastName = JUAN.lastName,
        )

        setupHooks().run {
            step("Set WireMock scenarios for a Money account bank transfer") { setMoneyAccountBankWithdrawScenarios() }
            step("Set WireMock scenario '$optionsScenario' to '$optionsSpeiState'") {
                setWireMockScenarioState(optionsScenario, optionsSpeiState)
            }
            step("Set WireMock scenario '$bankAccountsScenario' to '$bankAccountsNewRecipientState'") {
                setWireMockScenarioState(bankAccountsScenario, bankAccountsNewRecipientState)
            }
            step("Open 'Money account' screen") { openMoneyAccount() }
            step("Open 'Send' hub") { openMoneyAccountSendHub() }
            step("Open SPEI recipient form for amount '$amount'") {
                openMoneyAccountSpeiRecipientForm(amount, speiRoute)
            }
            step("Enter '${JUAN.clabe}' into 'CLABE' field") {
                enterTangemPayBankWithdrawField(TangemPayBankWithdrawField.Clabe, JUAN.clabe)
            }
            step("Enter '${JUAN.firstName}' into 'First name' field") {
                enterTangemPayBankWithdrawField(TangemPayBankWithdrawField.FirstName, JUAN.firstName)
            }
            step("Enter '${JUAN.lastName}' into 'Last name' field") {
                enterTangemPayBankWithdrawField(TangemPayBankWithdrawField.LastName, JUAN.lastName)
            }
            val recipientQuotesBefore = countMoneyAccountSpeiQuotes(expectedRecipient)
            val quotesBefore = countMoneyAccountSpeiQuotes()
            step("Click on 'Continue' button") { clickTangemPayBankWithdrawFormContinue() }
            step("Assert 'Confirm transfer' screen is displayed") {
                flakySafely { onTangemPayBankWithdrawPreviewScreen { title.assertIsDisplayed() } }
            }
            step("Assert the SPEI quote is requested for '${JUAN.fullName}' with CLABE '${JUAN.clabe}'") {
                assertMoneyAccountSpeiQuoteSent(expectedRecipient, recipientQuotesBefore)
            }
            step("Assert every new SPEI quote carries 'X-Idempotency-Key' header") {
                assertMoneyAccountSpeiQuotesCarryIdempotencyKey(quotesBefore)
            }
            step("Close 'Confirm transfer' screen") { closeMoneyAccountBankWithdrawPreview() }
            step("Open 'Send' hub") { openMoneyAccountSendHub() }
            step("Open SPEI recipient form for amount '$amount'") {
                openMoneyAccountSpeiRecipientForm(amount, speiRoute)
            }
            step("Enter '$savedClabePrefix' into 'CLABE' field") {
                enterTangemPayBankWithdrawField(TangemPayBankWithdrawField.Clabe, savedClabePrefix)
            }
            step("Assert suggestion '${JUAN.suggestion}' is displayed") {
                flakySafely {
                    onTangemPayBankWithdrawFormScreen { clabeSuggestion(JUAN.suggestion).assertIsDisplayed() }
                }
            }
        }
    }

    @AllureId("14794")
    @DisplayName("Money account: the SPEI transfer body carries only the quote id")
    @Test
    fun speiTransferBodyHasOnlyQuoteIdTest() {
        val bankAccountsRecipientState = "SpeiRecipient"
        val quoteId = "mock-spei-quote-001"
        val speiSendTotal = "$4.01"

        setupHooks().run {
            step("Set WireMock scenarios for a Money account bank transfer") { setMoneyAccountBankWithdrawScenarios() }
            step("Set WireMock scenario '$optionsScenario' to '$optionsSpeiState'") {
                setWireMockScenarioState(optionsScenario, optionsSpeiState)
            }
            step("Set WireMock scenario '$bankAccountsScenario' to '$bankAccountsRecipientState'") {
                setWireMockScenarioState(bankAccountsScenario, bankAccountsRecipientState)
            }
            val quotesBefore = countMoneyAccountSpeiQuotes()
            step("Open 'Money account' screen") { openMoneyAccount() }
            step("Open 'Send' hub") { openMoneyAccountSendHub() }
            step("Open recent recipient '${MARIA.shortName}'") { openTangemPayRecentRecipient(MARIA) }
            step("Enter amount '$amount'") { enterTangemPayBankWithdrawAmount(amount) }
            step("Click on 'Continue' button") { clickTangemPayBankWithdrawAmountContinue() }
            step("Assert '${speiRoute.title}' route with fee '${speiPreviewRoute.fee}' is displayed on 'Confirm'") {
                flakySafely { onTangemPayBankWithdrawPreviewScreen { routeRow(speiPreviewRoute).assertIsDisplayed() } }
            }
            step("Assert the SPEI quote is requested") { assertMoneyAccountSpeiQuoteRequested(quotesBefore) }
            val transfersBefore = countMoneyAccountSpeiTransfers()
            step("Click on 'Send $speiSendTotal' button") { clickMoneyAccountBankWithdrawSend(speiSendTotal) }
            step("Assert 'Sending $speiSendTotal' screen is displayed") {
                assertMoneyAccountBankWithdrawSendingScreen(speiSendTotal)
            }
            step("Assert one SPEI transfer is requested with only 'quote_id' = '$quoteId'") {
                assertMoneyAccountSpeiTransferSentOnceWithOnlyQuoteId(quoteId, transfersBefore)
            }
        }
    }
}