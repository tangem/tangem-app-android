package com.tangem.tests.tangempay

import com.tangem.common.BaseTestCase
import com.tangem.common.constants.TestConstants.WAIT_UNTIL_TIMEOUT
import com.tangem.common.constants.TestConstants.WAIT_UNTIL_TIMEOUT_LONG
import com.tangem.common.extensions.clickWithAssertion
import com.tangem.common.utils.setWireMockScenarioState
import com.tangem.core.res.R as CoreResR
import com.tangem.scenarios.*
import com.tangem.screens.tangempay.*
import dagger.hilt.android.testing.HiltAndroidTest
import io.github.kakaocup.kakao.common.utilities.getResourceString
import io.qameta.allure.kotlin.AllureId
import io.qameta.allure.kotlin.junit4.DisplayName
import org.junit.Assert.assertEquals
import org.junit.Test

@HiltAndroidTest
class TangemPayMoneyAccountOnboardingTest : BaseTestCase() {

    private val onboardingScenario = "tangem_pay_money_account_onboarding"

    private val planSelectNeededState = "PlanSelectNeeded"
    private val planOnboardingAwaitingDepositState = "OnboardingAwaitingDeposit"
    private val transitionsOnboardingState = "Onboarding"
    private val ordersAwaitingDepositState = "AwaitingDeposit"
    private val orderAwaitingDepositState = "AwaitingDeposit"

    private val basicPlan = "Basic"
    private val plusPlan = "Plus"
    private val plusFee = "$29.99"
    private val basicPlanId = "mock-tariff-plan-basic"

    private val actionRequired = getResourceString(CoreResR.string.tangempay_action_required_title)
    private val activatingStatus = getResourceString(CoreResR.string.money_account_main_status_activating)
    private val cardsTitle = getResourceString(CoreResR.string.tangempay_main_name)
    private val usdAccountName = getResourceString(CoreResR.string.money_account_main_name)
    private val availableBadge = getResourceString(CoreResR.string.tangempay_verified_badge_available)
    private val laterBadge = getResourceString(CoreResR.string.common_later)
    private val notAvailableSubtitle = getResourceString(CoreResR.string.tangempay_verified_product_not_available)
    private val usdAccountSubtitle = getResourceString(CoreResR.string.tangempay_verified_money_account_subtitle)
    private val visaCardSubtitle = getResourceString(CoreResR.string.tangempay_verified_payment_account_subtitle)
    private val bothProductsDescriptionText = getResourceString(CoreResR.string.tangempay_verified_description_all)
    private val visaCardOnlyDescription =
        getResourceString(CoreResR.string.tangempay_verified_description_payment_account)
    private val usdAccountOnlyDescription =
        getResourceString(CoreResR.string.tangempay_verified_description_money_account)
    private val choosePlanButtonText = getResourceString(CoreResR.string.tangempay_verified_choose_plan)
    private val openUsdAccountButtonText = getResourceString(CoreResR.string.tangempay_verified_open_money_account)
    private val closeButtonText = getResourceString(CoreResR.string.common_close)
    private val cancelPlusButtonText =
        getResourceString(CoreResR.string.tangempay_card_details_awaiting_deposit_cancel_button, plusPlan, basicPlan)
    private val awaitingPlanFeeNotification =
        getResourceString(CoreResR.string.tangempay_current_plan_awaiting_deposit_notification, plusPlan)

    @AllureId("13592")
    @DisplayName("Tangem Pay onboarding: after Basic is selected customer/summary is polled")
    @Test
    fun basicPlanOnboardingPollsCustomerSummaryTest() {
        val bothAvailableState = "BothAvailable"

        setupHooks().run {
            step("Set the onboarding tariff plan scenarios in WireMock") {
                setTangemPayTariffPlanScenarios(plan = planSelectNeededState, transitions = transitionsOnboardingState)
            }
            step("Set WireMock scenario '$onboardingScenario' to '$bothAvailableState'") {
                setWireMockScenarioState(onboardingScenario, bothAvailableState)
            }
            step("Open Main screen with the Tangem Pay tile") { openMainScreenWithTangemPayTile() }
            step("Open plan selection from onboarding") { openTangemPaySelectPlanFromOnboarding() }
            step("Assert '$basicPlan' plan name is displayed") {
                flakySafely(WAIT_UNTIL_TIMEOUT) { onTangemPaySelectPlanScreen { title.assertTextEquals(basicPlan) } }
            }
            step("Click on 'Select' button") {
                onTangemPaySelectPlanScreen { selectButton.clickWithAssertion() }
            }
            step("Assert 'Tangem Pay is activating' screen is displayed") {
                flakySafely(WAIT_UNTIL_TIMEOUT) { onTangemPayOnboardingSuccessScreen { title.assertIsDisplayed() } }
            }
            val summaryRequestsBefore = getTangemPaySummaryRequestCount()
            step("Assert customer/summary is polled every 10 seconds") {
                assertTangemPaySummaryPolled(requestsBefore = summaryRequestsBefore, times = 2)
            }
            step("Assert 'Tangem Pay is activating' screen is displayed") {
                onTangemPayOnboardingSuccessScreen { title.assertIsDisplayed() }
            }
        }
    }

    @AllureId("13593")
    @DisplayName("Tangem Pay onboarding: customer/summary polling goes on after Plus is awaiting deposit")
    @Test
    fun plusPlanAwaitingDepositKeepsPollingCustomerSummaryTest() {
        val bothAvailableState = "BothAvailable"
        val plusAwaitingDepositState = "PlusAwaitingDeposit"

        setupHooks().run {
            step("Set the onboarding tariff plan scenarios in WireMock") {
                setTangemPayTariffPlanScenarios(plan = planSelectNeededState, transitions = transitionsOnboardingState)
            }
            step("Set WireMock scenario '$onboardingScenario' to '$bothAvailableState'") {
                setWireMockScenarioState(onboardingScenario, bothAvailableState)
            }
            step("Open Main screen with the Tangem Pay tile") { openMainScreenWithTangemPayTile() }
            step("Open plan selection from onboarding") { openTangemPaySelectPlanFromOnboarding() }
            step("Swipe to the '$plusPlan' plan") {
                onTangemPaySelectPlanScreen { scrollToPlanAt(index = 1) }
            }
            step("Assert '$plusPlan' plan name is displayed") {
                flakySafely(WAIT_UNTIL_TIMEOUT) { onTangemPaySelectPlanScreen { title.assertTextEquals(plusPlan) } }
            }
            step("Put the plan fee order in 'awaiting deposit' in WireMock") {
                stageTangemPayPlanFeeAwaitingDeposit(plan = planOnboardingAwaitingDepositState)
            }
            step("Set WireMock scenario '$onboardingScenario' to '$plusAwaitingDepositState'") {
                setWireMockScenarioState(onboardingScenario, plusAwaitingDepositState)
            }
            step("Click on 'Select' button") {
                onTangemPaySelectPlanScreen { selectButton.clickWithAssertion() }
            }
            step("Assert 'Tangem Pay is activating' screen is displayed") {
                flakySafely(WAIT_UNTIL_TIMEOUT) { onTangemPayOnboardingSuccessScreen { title.assertIsDisplayed() } }
            }
            val summaryRequestsBefore = getTangemPaySummaryRequestCount()
            step("Assert customer/summary is still polled every 10 seconds") {
                assertTangemPaySummaryPolled(requestsBefore = summaryRequestsBefore, times = 2)
            }
            closeTangemPayOnboardingSuccessToPaymentAccount()
            step("Assert 'Top-up your account' banner is displayed") {
                flakySafely(WAIT_UNTIL_TIMEOUT_LONG) {
                    onTangemPayMainScreen { awaitingDepositBannerTitle(plusFee).assertIsDisplayed() }
                }
            }
        }
    }

    @AllureId("13642")
    @DisplayName("Tangem Pay onboarding: after Basic the Pay group shows the Cards and USD account rows activating")
    @Test
    fun basicPlanShowsCardsAndUsdAccountActivatingTest() {
        val bothAvailableState = "BothAvailable"

        setupHooks().run {
            step("Set the onboarding tariff plan scenarios in WireMock") {
                setTangemPayTariffPlanScenarios(plan = planSelectNeededState, transitions = transitionsOnboardingState)
            }
            step("Set WireMock scenario '$onboardingScenario' to '$bothAvailableState'") {
                setWireMockScenarioState(onboardingScenario, bothAvailableState)
            }
            step("Open Main screen with the Tangem Pay tile") { openMainScreenWithTangemPayTile() }
            step("Open plan selection from onboarding") { openTangemPaySelectPlanFromOnboarding() }
            step("Assert '$basicPlan' plan name is displayed") {
                flakySafely(WAIT_UNTIL_TIMEOUT) { onTangemPaySelectPlanScreen { title.assertTextEquals(basicPlan) } }
            }
            step("Hold the '$basicPlan' card issuing in WireMock") { stageTangemPayOnboardingBasicCardIssuing() }
            step("Click on 'Select' button") {
                onTangemPaySelectPlanScreen { selectButton.clickWithAssertion() }
            }
            step("Assert 'Tangem Pay is activating' screen is displayed") {
                flakySafely(WAIT_UNTIL_TIMEOUT) { onTangemPayOnboardingSuccessScreen { title.assertIsDisplayed() } }
            }
            step("Click on 'Close' button") { onTangemPayOnboardingSuccessScreen { closeButton.performClick() } }
            step("Assert '$cardsTitle' row with '$activatingStatus' is displayed") {
                flakySafely(WAIT_UNTIL_TIMEOUT_LONG) {
                    onTangemPayMainScreen { tileWithTitleAndSubtitle(cardsTitle, activatingStatus).assertIsDisplayed() }
                }
            }
            step("Assert '$usdAccountName' row is displayed") { waitForMoneyAccountRowWithText(usdAccountName) }
            step("Assert '$usdAccountName' row shows '$activatingStatus'") {
                waitForMoneyAccountRowWithText(activatingStatus)
            }
        }
    }

    @AllureId("13645")
    @DisplayName("Tangem Pay onboarding: cancelling Plus returns to verification and orders both products")
    @Test
    fun cancelPlusReturnsToVerificationAndOrdersBothProductsTest() {
        val plusAwaitingDepositState = "PlusAwaitingDeposit"
        var cancelsBefore = 0
        var eligibilityChecksBefore = 0
        var ordersBefore = 0

        setupHooks().run {
            step("Set the 'awaiting plan fee deposit' tariff plan scenarios in WireMock") {
                setTangemPayTariffPlanScenarios(
                    plan = planOnboardingAwaitingDepositState,
                    transitions = transitionsOnboardingState,
                    orders = ordersAwaitingDepositState,
                    order = orderAwaitingDepositState,
                )
            }
            step("Set WireMock scenario '$onboardingScenario' to '$plusAwaitingDepositState'") {
                setWireMockScenarioState(onboardingScenario, plusAwaitingDepositState)
            }
            step("Open Main screen with the Tangem Pay tile") { openMainScreenWithTangemPayTile() }
            step("Click on Tangem Pay tile") { clickTangemPayTileUntilPaymentAccountOpens() }
            step("Assert 'Top-up your account' banner is displayed") {
                flakySafely(WAIT_UNTIL_TIMEOUT_LONG) {
                    onTangemPayMainScreen { awaitingDepositBannerTitle(plusFee).assertIsDisplayed() }
                }
            }
            step("Open 'Current plan' screen") { openTangemPayCurrentPlan() }
            step("Assert the awaiting-payment notification is displayed") {
                flakySafely(WAIT_UNTIL_TIMEOUT) {
                    onTangemPayCurrentPlanScreen { notificationText(awaitingPlanFeeNotification).assertIsDisplayed() }
                }
            }
            step("Assert '$cancelPlusButtonText' button is displayed") {
                onTangemPayCurrentPlanScreen { notificationButtonWithText(cancelPlusButtonText).assertIsDisplayed() }
            }
            step("Count the order cancellation requests sent so far") {
                cancelsBefore = getTangemPayCancelPlanOrderRequestCount()
            }
            step("Count the eligibility check requests sent so far") {
                eligibilityChecksBefore = getTangemPayEligibilityCheckRequestCount()
            }
            step("Stage the cancelled plan order in WireMock") { settleTangemPayCancelledOnboardingPlanOrder() }
            step("Click on '$cancelPlusButtonText' button") {
                onTangemPayCurrentPlanScreen { notificationButton.clickWithAssertion() }
            }
            step("Assert the order cancellation request was sent once") {
                assertTangemPayTariffRequestSentOnce(
                    name = "order cancellation",
                    countBefore = cancelsBefore,
                    count = ::getTangemPayCancelPlanOrderRequestCount,
                )
            }
            step("Assert 'You're verified' screen is displayed") {
                flakySafely(WAIT_UNTIL_TIMEOUT_LONG) { onTangemPayVerifiedScreen { title.assertIsDisplayed() } }
            }
            step("Assert '$bothProductsDescriptionText' description is displayed") {
                flakySafely(WAIT_UNTIL_TIMEOUT) {
                    onTangemPayVerifiedScreen { description(bothProductsDescriptionText).assertIsDisplayed() }
                }
            }
            step("Assert no eligibility check request is sent after cancelling Plus") {
                assertEquals(eligibilityChecksBefore, getTangemPayEligibilityCheckRequestCount())
            }
            step("Open plan selection from 'You're verified'") { openTangemPaySelectPlanFromVerified() }
            step("Assert '$basicPlan' plan name is displayed") {
                flakySafely(WAIT_UNTIL_TIMEOUT) { onTangemPaySelectPlanScreen { title.assertTextEquals(basicPlan) } }
            }
            step("Count the order requests sent so far") { ordersBefore = getTangemPayPlanOrderRequestCount() }
            step("Click on 'Select' button") {
                onTangemPaySelectPlanScreen { selectButton.clickWithAssertion() }
            }
            step("Assert the onboarding order opens the '$basicPlan' card and the '$usdAccountName'") {
                assertTangemPayOnboardingOrderSent(ordersBefore, planId = basicPlanId, withUsdAccount = true)
            }
        }
    }

    @AllureId("13646")
    @DisplayName("Tangem Pay onboarding: a Plus deposit timeout shows 'Action required' and opens verification")
    @Test
    fun plusDepositTimeoutShowsActionRequiredAndOpensVerifiedTest() {
        val depositTimeoutState = "DepositTimeout"
        var ordersBefore = 0

        setupHooks().run {
            step("Set the onboarding tariff plan scenarios in WireMock") {
                setTangemPayTariffPlanScenarios(plan = planSelectNeededState, transitions = transitionsOnboardingState)
            }
            step("Set WireMock scenario '$onboardingScenario' to '$depositTimeoutState'") {
                setWireMockScenarioState(onboardingScenario, depositTimeoutState)
            }
            step("Count the order requests sent so far") { ordersBefore = getTangemPayPlanOrderRequestCount() }
            step("Open Main screen with the Tangem Pay tile") { openMainScreenWithTangemPayTile() }
            step("Assert Tangem Pay tile with '$actionRequired' is displayed") {
                flakySafely(WAIT_UNTIL_TIMEOUT_LONG) {
                    onTangemPayMainScreen { tileWithSubtitle(actionRequired).assertIsDisplayed() }
                }
            }
            step("Assert '$usdAccountName' row is not displayed") { assertMoneyAccountRowNeverShown() }
            step("Click on Tangem Pay tile") { onTangemPayMainScreen { clickMainScreenTileViaOnClickAction() } }
            step("Assert 'You're verified' screen is displayed") {
                flakySafely(WAIT_UNTIL_TIMEOUT) { onTangemPayVerifiedScreen { title.assertIsDisplayed() } }
            }
            step("Assert '$choosePlanButtonText' button is displayed") {
                flakySafely(WAIT_UNTIL_TIMEOUT) {
                    onTangemPayVerifiedScreen { primaryButton(choosePlanButtonText).assertIsDisplayed() }
                }
            }
            step("Assert no order request was sent") { assertTangemPayOrderNotSent(ordersBefore) }
        }
    }

    @AllureId("13671")
    @DisplayName("Tangem Pay onboarding: 'You're verified' offers both the Visa card and the USD account")
    @Test
    fun verifiedOffersVisaCardAndUsdAccountTest() {
        val bothAvailableState = "BothAvailable"

        setupHooks().run {
            step("Set the onboarding tariff plan scenarios in WireMock") {
                setTangemPayTariffPlanScenarios(plan = planSelectNeededState, transitions = transitionsOnboardingState)
            }
            step("Set WireMock scenario '$onboardingScenario' to '$bothAvailableState'") {
                setWireMockScenarioState(onboardingScenario, bothAvailableState)
            }
            step("Open 'You're verified' from the Tangem Pay tile") { openTangemPayVerifiedFromActionRequiredTile() }
            step("Assert 'You're verified' success icon is displayed") {
                onTangemPayVerifiedScreen { successIcon.assertIsDisplayed() }
            }
            step("Assert '$bothProductsDescriptionText' description is displayed") {
                flakySafely(WAIT_UNTIL_TIMEOUT) {
                    onTangemPayVerifiedScreen { description(bothProductsDescriptionText).assertIsDisplayed() }
                }
            }
            step("Assert '$usdAccountName' row reads '$usdAccountSubtitle' and '$availableBadge'") {
                onTangemPayVerifiedScreen { moneyAccountRow(usdAccountSubtitle, availableBadge).assertIsDisplayed() }
            }
            step("Assert 'Visa card' row reads '$visaCardSubtitle' and '$availableBadge'") {
                onTangemPayVerifiedScreen { paymentAccountRow(visaCardSubtitle, availableBadge).assertIsDisplayed() }
            }
            step("Assert '$choosePlanButtonText' button is displayed") {
                onTangemPayVerifiedScreen { primaryButton(choosePlanButtonText).assertIsDisplayed() }
            }
        }
    }

    @AllureId("13672")
    @DisplayName("Tangem Pay onboarding: 'You're verified' offers only the Visa card")
    @Test
    fun verifiedOffersOnlyVisaCardTest() {
        val cardOnlyState = "CardOnly"

        setupHooks().run {
            step("Set the onboarding tariff plan scenarios in WireMock") {
                setTangemPayTariffPlanScenarios(plan = planSelectNeededState, transitions = transitionsOnboardingState)
            }
            step("Set WireMock scenario '$onboardingScenario' to '$cardOnlyState'") {
                setWireMockScenarioState(onboardingScenario, cardOnlyState)
            }
            step("Open 'You're verified' from the Tangem Pay tile") { openTangemPayVerifiedFromActionRequiredTile() }
            step("Assert 'You're verified' success icon is displayed") {
                onTangemPayVerifiedScreen { successIcon.assertIsDisplayed() }
            }
            step("Assert '$visaCardOnlyDescription' description is displayed") {
                flakySafely(WAIT_UNTIL_TIMEOUT) {
                    onTangemPayVerifiedScreen { description(visaCardOnlyDescription).assertIsDisplayed() }
                }
            }
            step("Assert '$usdAccountName' row reads '$notAvailableSubtitle' and '$laterBadge'") {
                onTangemPayVerifiedScreen { moneyAccountRow(notAvailableSubtitle, laterBadge).assertIsDisplayed() }
            }
            step("Assert 'Visa card' row reads '$visaCardSubtitle' and '$availableBadge'") {
                onTangemPayVerifiedScreen { paymentAccountRow(visaCardSubtitle, availableBadge).assertIsDisplayed() }
            }
            step("Assert '$choosePlanButtonText' button is displayed") {
                onTangemPayVerifiedScreen { primaryButton(choosePlanButtonText).assertIsDisplayed() }
            }
        }
    }

    @AllureId("13673")
    @DisplayName("Tangem Pay onboarding: 'You're verified' offers only the USD account without a plan choice")
    @Test
    fun verifiedOffersOnlyUsdAccountTest() {
        val accountOnlyState = "AccountOnly"

        setupHooks().run {
            step("Set the onboarding tariff plan scenarios in WireMock") {
                setTangemPayTariffPlanScenarios(plan = planSelectNeededState, transitions = transitionsOnboardingState)
            }
            step("Set WireMock scenario '$onboardingScenario' to '$accountOnlyState'") {
                setWireMockScenarioState(onboardingScenario, accountOnlyState)
            }
            step("Open 'You're verified' from the Tangem Pay tile") { openTangemPayVerifiedFromActionRequiredTile() }
            step("Assert 'You're verified' success icon is displayed") {
                onTangemPayVerifiedScreen { successIcon.assertIsDisplayed() }
            }
            step("Assert '$usdAccountOnlyDescription' description is displayed") {
                flakySafely(WAIT_UNTIL_TIMEOUT) {
                    onTangemPayVerifiedScreen { description(usdAccountOnlyDescription).assertIsDisplayed() }
                }
            }
            step("Assert '$usdAccountName' row reads '$usdAccountSubtitle' and '$availableBadge'") {
                onTangemPayVerifiedScreen { moneyAccountRow(usdAccountSubtitle, availableBadge).assertIsDisplayed() }
            }
            step("Assert 'Visa card' row reads '$notAvailableSubtitle' and '$laterBadge'") {
                onTangemPayVerifiedScreen { paymentAccountRow(notAvailableSubtitle, laterBadge).assertIsDisplayed() }
            }
            step("Assert '$openUsdAccountButtonText' button is displayed") {
                onTangemPayVerifiedScreen { primaryButton(openUsdAccountButtonText).assertIsDisplayed() }
            }
            step("Assert '$choosePlanButtonText' button is not displayed") {
                onTangemPayVerifiedScreen { primaryButton(choosePlanButtonText).assertDoesNotExist() }
            }
        }
    }

    @AllureId("13687")
    @DisplayName("Tangem Pay onboarding: with both products available the order opens the card and the USD account")
    @Test
    fun bothProductsAvailableOrderOpensCardAndUsdAccountTest() {
        val bothAvailableState = "BothAvailable"
        var ordersBefore = 0

        setupHooks().run {
            step("Set the onboarding tariff plan scenarios in WireMock") {
                setTangemPayTariffPlanScenarios(plan = planSelectNeededState, transitions = transitionsOnboardingState)
            }
            step("Set WireMock scenario '$onboardingScenario' to '$bothAvailableState'") {
                setWireMockScenarioState(onboardingScenario, bothAvailableState)
            }
            step("Open 'You're verified' from the Tangem Pay tile") { openTangemPayVerifiedFromActionRequiredTile() }
            step("Assert '$bothProductsDescriptionText' description is displayed") {
                flakySafely(WAIT_UNTIL_TIMEOUT) {
                    onTangemPayVerifiedScreen { description(bothProductsDescriptionText).assertIsDisplayed() }
                }
            }
            step("Assert '$usdAccountName' row reads '$usdAccountSubtitle' and '$availableBadge'") {
                onTangemPayVerifiedScreen { moneyAccountRow(usdAccountSubtitle, availableBadge).assertIsDisplayed() }
            }
            step("Assert 'Visa card' row reads '$visaCardSubtitle' and '$availableBadge'") {
                onTangemPayVerifiedScreen { paymentAccountRow(visaCardSubtitle, availableBadge).assertIsDisplayed() }
            }
            step("Open plan selection from 'You're verified'") { openTangemPaySelectPlanFromVerified() }
            step("Assert '$basicPlan' plan name is displayed") {
                flakySafely(WAIT_UNTIL_TIMEOUT) { onTangemPaySelectPlanScreen { title.assertTextEquals(basicPlan) } }
            }
            step("Count the order requests sent so far") { ordersBefore = getTangemPayPlanOrderRequestCount() }
            step("Click on 'Select' button") {
                onTangemPaySelectPlanScreen { selectButton.clickWithAssertion() }
            }
            step("Assert the onboarding order opens the '$basicPlan' card and the '$usdAccountName'") {
                assertTangemPayOnboardingOrderSent(ordersBefore, planId = basicPlanId, withUsdAccount = true)
            }
        }
    }

    @AllureId("13688")
    @DisplayName("Tangem Pay onboarding: with only the card available the order opens the card alone")
    @Test
    fun onlyCardAvailableOrderOpensCardTest() {
        val cardOnlyState = "CardOnly"
        var ordersBefore = 0

        setupHooks().run {
            step("Set the onboarding tariff plan scenarios in WireMock") {
                setTangemPayTariffPlanScenarios(plan = planSelectNeededState, transitions = transitionsOnboardingState)
            }
            step("Set WireMock scenario '$onboardingScenario' to '$cardOnlyState'") {
                setWireMockScenarioState(onboardingScenario, cardOnlyState)
            }
            step("Open 'You're verified' from the Tangem Pay tile") { openTangemPayVerifiedFromActionRequiredTile() }
            step("Assert '$usdAccountName' row reads '$notAvailableSubtitle' and '$laterBadge'") {
                flakySafely(WAIT_UNTIL_TIMEOUT) {
                    onTangemPayVerifiedScreen { moneyAccountRow(notAvailableSubtitle, laterBadge).assertIsDisplayed() }
                }
            }
            step("Assert 'Visa card' row reads '$availableBadge'") {
                onTangemPayVerifiedScreen { paymentAccountRow(visaCardSubtitle, availableBadge).assertIsDisplayed() }
            }
            step("Open plan selection from 'You're verified'") { openTangemPaySelectPlanFromVerified() }
            step("Assert '$basicPlan' plan name is displayed") {
                flakySafely(WAIT_UNTIL_TIMEOUT) { onTangemPaySelectPlanScreen { title.assertTextEquals(basicPlan) } }
            }
            step("Count the order requests sent so far") { ordersBefore = getTangemPayPlanOrderRequestCount() }
            step("Click on 'Select' button") {
                onTangemPaySelectPlanScreen { selectButton.clickWithAssertion() }
            }
            step("Assert the onboarding order opens the '$basicPlan' card without the '$usdAccountName'") {
                assertTangemPayOnboardingOrderSent(ordersBefore, planId = basicPlanId, withUsdAccount = false)
            }
        }
    }

    @AllureId("13689")
    @DisplayName("Tangem Pay onboarding: with only the USD account available the order opens the account alone")
    @Test
    fun onlyUsdAccountAvailableOrderOpensAccountTest() {
        val accountOnlyState = "AccountOnly"
        var ordersBefore = 0

        setupHooks().run {
            step("Set the onboarding tariff plan scenarios in WireMock") {
                setTangemPayTariffPlanScenarios(plan = planSelectNeededState, transitions = transitionsOnboardingState)
            }
            step("Set WireMock scenario '$onboardingScenario' to '$accountOnlyState'") {
                setWireMockScenarioState(onboardingScenario, accountOnlyState)
            }
            step("Open 'You're verified' from the Tangem Pay tile") { openTangemPayVerifiedFromActionRequiredTile() }
            step("Assert 'Visa card' row reads '$notAvailableSubtitle' and '$laterBadge'") {
                flakySafely(WAIT_UNTIL_TIMEOUT) {
                    onTangemPayVerifiedScreen { paymentAccountRow(notAvailableSubtitle, laterBadge).assertIsDisplayed() }
                }
            }
            step("Assert '$usdAccountName' row reads '$availableBadge'") {
                onTangemPayVerifiedScreen { moneyAccountRow(usdAccountSubtitle, availableBadge).assertIsDisplayed() }
            }
            step("Count the order requests sent so far") { ordersBefore = getTangemPayPlanOrderRequestCount() }
            step("Click on '$openUsdAccountButtonText' button") {
                onTangemPayVerifiedScreen { primaryButton(openUsdAccountButtonText).performClick() }
            }
            step("Assert the onboarding order opens the '$usdAccountName' without a plan") {
                assertTangemPayOnboardingOrderSent(ordersBefore, planId = null, withUsdAccount = true)
            }
        }
    }

    @AllureId("13690")
    @DisplayName("Tangem Pay onboarding: with no product available nothing is ordered and 'Close' returns to Main")
    @Test
    fun noProductAvailableOffersOnlyCloseTest() {
        val noneAvailableState = "NoneAvailable"
        var ordersBefore = 0

        setupHooks().run {
            step("Set the onboarding tariff plan scenarios in WireMock") {
                setTangemPayTariffPlanScenarios(plan = planSelectNeededState, transitions = transitionsOnboardingState)
            }
            step("Set WireMock scenario '$onboardingScenario' to '$noneAvailableState'") {
                setWireMockScenarioState(onboardingScenario, noneAvailableState)
            }
            step("Count the order requests sent so far") { ordersBefore = getTangemPayPlanOrderRequestCount() }
            step("Open 'You're verified' from the Tangem Pay tile") { openTangemPayVerifiedFromActionRequiredTile() }
            step("Assert '$usdAccountName' row reads '$notAvailableSubtitle' and '$laterBadge'") {
                flakySafely(WAIT_UNTIL_TIMEOUT) {
                    onTangemPayVerifiedScreen { moneyAccountRow(notAvailableSubtitle, laterBadge).assertIsDisplayed() }
                }
            }
            step("Assert 'Visa card' row reads '$notAvailableSubtitle' and '$laterBadge'") {
                onTangemPayVerifiedScreen { paymentAccountRow(notAvailableSubtitle, laterBadge).assertIsDisplayed() }
            }
            step("Assert '$closeButtonText' button is displayed") {
                onTangemPayVerifiedScreen { primaryButton(closeButtonText).assertIsDisplayed() }
            }
            step("Assert no order request was sent") { assertTangemPayOrderNotSent(ordersBefore) }
            step("Click on '$closeButtonText' button") {
                onTangemPayVerifiedScreen { primaryButton(closeButtonText).performClick() }
            }
            step("Assert Tangem Pay tile with '$actionRequired' is displayed") {
                flakySafely(WAIT_UNTIL_TIMEOUT) {
                    onTangemPayMainScreen { tileWithSubtitle(actionRequired).assertIsDisplayed() }
                }
            }
            step("Assert no order request was sent") { assertTangemPayOrderNotSent(ordersBefore) }
        }
    }

    @AllureId("13795")
    @DisplayName("Tangem Pay onboarding: while Plus awaits the deposit the account shows a placeholder card")
    @Test
    fun plusAwaitingDepositShowsPlaceholderCardTest() {
        val plusAwaitingDepositState = "PlusAwaitingDeposit"

        setupHooks().run {
            step("Set the 'awaiting plan fee deposit' tariff plan scenarios in WireMock") {
                setTangemPayTariffPlanScenarios(
                    plan = planOnboardingAwaitingDepositState,
                    transitions = transitionsOnboardingState,
                    orders = ordersAwaitingDepositState,
                    order = orderAwaitingDepositState,
                )
            }
            step("Set WireMock scenario '$onboardingScenario' to '$plusAwaitingDepositState'") {
                setWireMockScenarioState(onboardingScenario, plusAwaitingDepositState)
            }
            step("Open Main screen with the Tangem Pay tile") { openMainScreenWithTangemPayTile() }
            step("Click on Tangem Pay tile") { clickTangemPayTileUntilPaymentAccountOpens() }
            step("Assert placeholder card without last digits is displayed") {
                flakySafely(WAIT_UNTIL_TIMEOUT) { onTangemPayMainScreen { cardAwaitingActivationTile.assertIsDisplayed() } }
            }
            step("Assert placeholder card shows the issuing icon") {
                onTangemPayMainScreen { cardInProgressIcon.assertIsDisplayed() }
            }
            step("Assert placeholder card is disabled") {
                onTangemPayMainScreen { cardButton.assertIsNotEnabled() }
            }
            step("Click on placeholder card") { onTangemPayMainScreen { cardButton.performClick() } }
            step("Assert card details screen is not displayed") {
                onTangemPayCardPageScreen { moreButton.assertDoesNotExist() }
            }
            step("Assert 'Payment account' balance is displayed") {
                onTangemPayMainScreen { balance.assertIsDisplayed() }
            }
        }
    }

    @AllureId("13796")
    @DisplayName("Tangem Pay onboarding: while Plus awaits the deposit 'Add card' is disabled")
    @Test
    fun plusAwaitingDepositDisablesAddCardTest() {
        val plusAwaitingDepositState = "PlusAwaitingDeposit"

        setupHooks().run {
            step("Set the 'awaiting plan fee deposit' tariff plan scenarios in WireMock") {
                setTangemPayTariffPlanScenarios(
                    plan = planOnboardingAwaitingDepositState,
                    transitions = transitionsOnboardingState,
                    orders = ordersAwaitingDepositState,
                    order = orderAwaitingDepositState,
                )
            }
            step("Set WireMock scenario '$onboardingScenario' to '$plusAwaitingDepositState'") {
                setWireMockScenarioState(onboardingScenario, plusAwaitingDepositState)
            }
            step("Open Main screen with the Tangem Pay tile") { openMainScreenWithTangemPayTile() }
            step("Click on Tangem Pay tile") { clickTangemPayTileUntilPaymentAccountOpens() }
            step("Assert 'Add card' button is disabled") {
                flakySafely(WAIT_UNTIL_TIMEOUT) { onTangemPayMainScreen { addCardButton.assertIsNotEnabled() } }
            }
            step("Click on 'Add card' button") { onTangemPayMainScreen { addCardButton.performClick() } }
            step("Assert 'Issue card' sheet is not displayed") {
                onTangemPayIssueCardSheet { title.assertDoesNotExist() }
            }
            step("Assert 'Select plan' screen is not displayed") {
                onTangemPaySelectPlanScreen { screen.assertDoesNotExist() }
            }
            step("Assert 'Payment account' balance is displayed") {
                onTangemPayMainScreen { balance.assertIsDisplayed() }
            }
        }
    }
}