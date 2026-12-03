package com.tangem.tests.tangempay

import com.tangem.common.BaseTestCase
import com.tangem.common.constants.TestConstants.TANGEM_PAY_ELIGIBILITY_SCENARIO
import com.tangem.common.constants.TestConstants.WAIT_UNTIL_TIMEOUT_LONG
import com.tangem.common.utils.getWireMockRequestCount
import com.tangem.common.utils.setWireMockScenarioState
import com.tangem.scenarios.*
import com.tangem.screens.tangempay.*
import dagger.hilt.android.testing.HiltAndroidTest
import io.qameta.allure.kotlin.AllureId
import io.qameta.allure.kotlin.junit4.DisplayName
import org.junit.Assert.assertTrue
import org.junit.Test

@HiltAndroidTest
class TangemPayCardClosureTest : BaseTestCase() {

    private val eligibilityState = "PaeraCustomer"

    private val cardIssueScenario = "tangem_pay_card_issue"
    private val cardIssueTwoCardsState = "TwoCards"

    private val closeScenario = "tangem_pay_card_close"
    private val closeTwoCardsState = "TwoCards"
    private val closeSecondCardFrozenState = "SecondCardFrozen"
    private val closeAfterState = "AfterCardClose"

    private val closeOrderScenario = "tangem_pay_close_card_order"
    private val closeOrderProcessingState = "Started"
    private val closeOrderCompletedState = "Completed"

    private val closeEndpointPattern = "/bff-v2/v1/customer/card/close"
    private val closeOrderEndpointPattern = "/bff-v2/v1/order/mock-close-order-001"

    private val firstCardDigits = "4242"
    private val secondCardDigits = "5252"
    private val secondCardName = "My Card 2"
    private val secondCardIndex = 1

    @AllureId("10104")
    @DisplayName("Tangem Pay: 'Close' is active for the only card and opens 'Close your only card?'")
    @Test
    fun closeOnlyCardOpensWarningSheetTest() {
        setupHooks(
            additionalBeforeSection = {
                setWireMockScenarioState(TANGEM_PAY_ELIGIBILITY_SCENARIO, eligibilityState)
            },
        ).run {
            step("Open Tangem Pay card page") { openTangemPayCardPage() }
            step("Open 'Actions' menu with an enabled 'Close' item") { openTangemPayCardActionsMenuWithClose() }
            step("Assert the last-card hint is not displayed under 'Close'") {
                onTangemPayCardPageScreen { closeCardMenuItemLastCardHint.assertDoesNotExist() }
            }
            step("Open the close card bottom sheet") { openTangemPayCloseCardSheet() }
            step("Assert the 'Close your only card?' bottom sheet content") { assertTangemPayCloseOnlyCardSheet() }
        }
    }

    @AllureId("10106")
    @DisplayName("Tangem Pay: 'Close' in 'Actions' opens the 'Close {name} ••{last4}?' bottom sheet")
    @Test
    fun closeCardOpensConfirmationSheetTest() {
        setupHooks(
            additionalBeforeSection = {
                setWireMockScenarioState(TANGEM_PAY_ELIGIBILITY_SCENARIO, eligibilityState)
                setWireMockScenarioState(cardIssueScenario, cardIssueTwoCardsState)
            },
        ).run {
            step("Open the card page of the card ending with '$secondCardDigits'") {
                openTangemPayCardPageAt(index = secondCardIndex, expectedLastDigits = secondCardDigits)
            }
            step("Open 'Actions' menu with an enabled 'Close' item") { openTangemPayCardActionsMenuWithClose() }
            step("Assert 'Freeze' and 'Replace' items are displayed in 'Actions' menu") {
                onTangemPayCardPageScreen {
                    freezeMenuItem.assertIsDisplayed()
                    replaceCardMenuItem.assertIsDisplayed()
                }
            }
            step("Open the close card bottom sheet") { openTangemPayCloseCardSheet() }
            step("Assert the close card bottom sheet content") {
                assertTangemPayCloseCardSheet(
                    cardName = secondCardName,
                    lastDigits = secondCardDigits,
                    isFrozen = false,
                )
            }
        }
    }

    @AllureId("10102")
    @DisplayName("Tangem Pay: closing an active card returns to the payment account and drops it from the account")
    @Test
    fun closeActiveCardTest() {
        setupHooks(
            additionalBeforeSection = {
                setWireMockScenarioState(TANGEM_PAY_ELIGIBILITY_SCENARIO, eligibilityState)
                setWireMockScenarioState(closeScenario, closeTwoCardsState)
                setWireMockScenarioState(closeOrderScenario, closeOrderProcessingState)
            },
        ).run {
            step("Open the card page of the card ending with '$secondCardDigits'") {
                openTangemPayCardPageAt(index = secondCardIndex, expectedLastDigits = secondCardDigits)
            }
            step("Open 'Actions' menu with an enabled 'Close' item") { openTangemPayCardActionsMenuWithClose() }
            step("Open the close card bottom sheet") { openTangemPayCloseCardSheet() }
            step("Assert the close card bottom sheet content") {
                assertTangemPayCloseCardSheet(
                    cardName = secondCardName,
                    lastDigits = secondCardDigits,
                    isFrozen = false,
                )
            }
            val closeRequestsBefore = getWireMockRequestCount("POST", closeEndpointPattern)
            val orderPollsBefore = getWireMockRequestCount("GET", closeOrderEndpointPattern)
            step("Click on 'Close card' button") { confirmTangemPayCardClose() }
            step("Assert the card closure was requested") {
                val closeRequestsAfter = getWireMockRequestCount("POST", closeEndpointPattern)
                assertTrue(
                    "Confirming the closure should POST $closeEndpointPattern",
                    closeRequestsAfter > closeRequestsBefore,
                )
            }
            step("Assert the close order is being polled") {
                awaitSuccess(timeoutMillis = WAIT_UNTIL_TIMEOUT_LONG) {
                    val polls = getWireMockRequestCount("GET", closeOrderEndpointPattern) - orderPollsBefore
                    if (polls <= 0) throw AssertionError("Closing the card should start polling its order")
                }
            }
            // The customer state goes first: the completed order refetches it immediately, and that response
            // is what drops the closed card.
            step("Switch WireMock scenario '$closeScenario' to '$closeAfterState'") {
                setWireMockScenarioState(closeScenario, closeAfterState)
            }
            step("Switch WireMock scenario '$closeOrderScenario' to '$closeOrderCompletedState'") {
                setWireMockScenarioState(closeOrderScenario, closeOrderCompletedState)
            }
            step("Assert the closed card is gone from the payment account") {
                assertTangemPayCardClosed(
                    closedCardName = secondCardName,
                    closedLastDigits = secondCardDigits,
                    remainingLastDigits = firstCardDigits,
                )
            }
        }
    }

    @AllureId("10103")
    @DisplayName("Tangem Pay: a frozen card is closed and dropped from the payment account")
    @Test
    fun closeFrozenCardTest() {
        setupHooks(
            additionalBeforeSection = {
                setWireMockScenarioState(TANGEM_PAY_ELIGIBILITY_SCENARIO, eligibilityState)
                setWireMockScenarioState(closeScenario, closeSecondCardFrozenState)
                setWireMockScenarioState(closeOrderScenario, closeOrderProcessingState)
            },
        ).run {
            step("Open the card page of the frozen card ending with '$secondCardDigits'") {
                openTangemPayCardPageAt(index = secondCardIndex, expectedLastDigits = secondCardDigits)
            }
            step("Open 'Actions' menu with an enabled 'Close' item") { openTangemPayCardActionsMenuWithClose() }
            step("Assert 'Unfreeze' item is displayed in 'Actions' menu") {
                onTangemPayCardPageScreen { unfreezeMenuItem.assertIsDisplayed() }
            }
            step("Open the close card bottom sheet") { openTangemPayCloseCardSheet() }
            step("Assert the close card bottom sheet content") {
                assertTangemPayCloseCardSheet(
                    cardName = secondCardName,
                    lastDigits = secondCardDigits,
                    isFrozen = true,
                )
            }
            val closeRequestsBefore = getWireMockRequestCount("POST", closeEndpointPattern)
            val orderPollsBefore = getWireMockRequestCount("GET", closeOrderEndpointPattern)
            step("Click on 'Close card' button") { confirmTangemPayCardClose() }
            step("Assert the card closure was requested") {
                val closeRequestsAfter = getWireMockRequestCount("POST", closeEndpointPattern)
                assertTrue(
                    "Confirming the closure should POST $closeEndpointPattern",
                    closeRequestsAfter > closeRequestsBefore,
                )
            }
            step("Assert the close order is being polled") {
                awaitSuccess(timeoutMillis = WAIT_UNTIL_TIMEOUT_LONG) {
                    val polls = getWireMockRequestCount("GET", closeOrderEndpointPattern) - orderPollsBefore
                    if (polls <= 0) throw AssertionError("Closing the card should start polling its order")
                }
            }
            step("Switch WireMock scenario '$closeScenario' to '$closeAfterState'") {
                setWireMockScenarioState(closeScenario, closeAfterState)
            }
            step("Switch WireMock scenario '$closeOrderScenario' to '$closeOrderCompletedState'") {
                setWireMockScenarioState(closeOrderScenario, closeOrderCompletedState)
            }
            step("Assert the closed card is gone from the payment account") {
                assertTangemPayCardClosed(
                    closedCardName = secondCardName,
                    closedLastDigits = secondCardDigits,
                    remainingLastDigits = firstCardDigits,
                )
            }
        }
    }
}