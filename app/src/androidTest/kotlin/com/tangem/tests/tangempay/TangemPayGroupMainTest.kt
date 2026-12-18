package com.tangem.tests.tangempay

import com.tangem.common.BaseTestCase
import com.tangem.common.constants.TestConstants.TANGEM_PAY_ELIGIBILITY_SCENARIO
import com.tangem.common.constants.TestConstants.WAIT_UNTIL_TIMEOUT
import com.tangem.common.constants.TestConstants.WAIT_UNTIL_TIMEOUT_LONG
import com.tangem.common.extensions.getQuantityString
import com.tangem.common.utils.setWireMockScenarioState
import com.tangem.core.res.R as CoreResR
import com.tangem.scenarios.SINGLE_CARD_TILE_SUBTITLE
import com.tangem.scenarios.assertMoneyAccountRowNeverShown
import com.tangem.scenarios.assertTangemPayGroupNeverShown
import com.tangem.scenarios.collapseTangemPayGroup
import com.tangem.scenarios.expandTangemPayGroup
import com.tangem.scenarios.leaveMainThroughDetailsAndReturn
import com.tangem.scenarios.openMainWithMoneyAccountWallet
import com.tangem.scenarios.waitForTangemPayGroupHeader
import com.tangem.screens.tangempay.onTangemPayGroup
import dagger.hilt.android.testing.HiltAndroidTest
import io.github.kakaocup.kakao.common.utilities.getResourceString
import io.qameta.allure.kotlin.AllureId
import io.qameta.allure.kotlin.junit4.DisplayName
import org.junit.Test

@HiltAndroidTest
class TangemPayGroupMainTest : BaseTestCase() {

    private val eligibilityState = "PaeraCustomer"
    private val moneyAccountScenario = "tangem_pay_money_account"
    private val accountActiveState = "AccountActive"
    private val accountActiveTwoCardsState = "AccountActiveTwoCards"
    private val accountNotStartedState = "AccountNotStarted"
    private val accountUnavailableState = "AccountUnavailable"
    private val accountOnlyNoCardState = "AccountOnlyNoCard"

    private val cardsTitle = getResourceString(CoreResR.string.tangempay_main_name)
    private val moneyAccountName = getResourceString(CoreResR.string.money_account_main_name)
    private val eurAccountName = getResourceString(CoreResR.string.money_account_eur_main_name)
    private val achSubtitle = getResourceString(CoreResR.string.money_account_main_status_active_v2)
    private val yieldModeDisabledSubtitle =
        getResourceString(CoreResR.string.money_account_main_status_yield_mode_disabled)
    private val threeAccountsLabel = getQuantityString(CoreResR.plurals.tangempay_main_group_subtitle, 3, 3)
    private val cardAndEurAccountsLabel = getQuantityString(CoreResR.plurals.tangempay_main_group_subtitle, 2, 2)
    private val twoCardsSubtitle = getQuantityString(CoreResR.plurals.tangempay_cards_count, 2, 2)
    private val cardBalance = "$10.00"
    private val moneyAccountBalance = "$25.00"
    private val groupBalance = "$35.00"
    private val currency = "USD"

    @AllureId("14105")
    @DisplayName("Pay group: the expanded group shows the Cards and USD account rows")
    @Test
    fun expandedGroupShowsCardAndUsdAccountRowsTest() {
        setupHooks().run {
            step("Set WireMock scenario '$TANGEM_PAY_ELIGIBILITY_SCENARIO' to '$eligibilityState'") {
                setWireMockScenarioState(TANGEM_PAY_ELIGIBILITY_SCENARIO, eligibilityState)
            }
            step("Set WireMock scenario '$moneyAccountScenario' to '$accountActiveState'") {
                setWireMockScenarioState(moneyAccountScenario, accountActiveState)
            }
            step("Open 'Main' screen of the wallet with Tangem Pay") { openMainWithMoneyAccountWallet() }
            step("Expand 'Pay' group") { expandTangemPayGroup(threeAccountsLabel) }
            step("Assert card row shows '$cardsTitle', '$SINGLE_CARD_TILE_SUBTITLE' and '$cardBalance'") {
                flakySafely(WAIT_UNTIL_TIMEOUT) {
                    onTangemPayGroup {
                        cardRowWithText(cardsTitle).assertIsDisplayed()
                        cardRowWithText(SINGLE_CARD_TILE_SUBTITLE).assertIsDisplayed()
                        cardRowWithText(cardBalance).assertIsDisplayed()
                    }
                }
            }
            step("Scroll to '$moneyAccountName' row") { onTangemPayGroup { scrollToMoneyAccountRow() } }
            step("Assert '$moneyAccountName' row shows '$yieldModeDisabledSubtitle' and '$moneyAccountBalance'") {
                flakySafely(WAIT_UNTIL_TIMEOUT) {
                    onTangemPayGroup {
                        moneyAccountRowWithText(moneyAccountName).assertIsDisplayed()
                        moneyAccountRowWithText(yieldModeDisabledSubtitle).assertIsDisplayed()
                        moneyAccountRowWithText(moneyAccountBalance).assertIsDisplayed()
                    }
                }
            }
        }
    }

    @AllureId("14107")
    @DisplayName("Pay group: with one card the card row reads Cards and the last four digits")
    @Test
    fun oneCardRowShowsCardsTitleAndLastDigitsTest() {
        setupHooks().run {
            step("Set WireMock scenario '$TANGEM_PAY_ELIGIBILITY_SCENARIO' to '$eligibilityState'") {
                setWireMockScenarioState(TANGEM_PAY_ELIGIBILITY_SCENARIO, eligibilityState)
            }
            step("Set WireMock scenario '$moneyAccountScenario' to '$accountActiveState'") {
                setWireMockScenarioState(moneyAccountScenario, accountActiveState)
            }
            step("Open 'Main' screen of the wallet with Tangem Pay") { openMainWithMoneyAccountWallet() }
            step("Expand 'Pay' group") { expandTangemPayGroup(threeAccountsLabel) }
            step("Assert card row title is '$cardsTitle'") {
                flakySafely(WAIT_UNTIL_TIMEOUT) { onTangemPayGroup { cardRowWithText(cardsTitle).assertIsDisplayed() } }
            }
            step("Assert card row subtitle is '$SINGLE_CARD_TILE_SUBTITLE'") {
                onTangemPayGroup { cardRowWithText(SINGLE_CARD_TILE_SUBTITLE).assertIsDisplayed() }
            }
        }
    }

    @AllureId("14108")
    @DisplayName("Pay group: with two cards and a USD account the card row reads 2 cards")
    @Test
    fun twoCardsWithUsdAccountRowShowsTwoCardsTest() {
        setupHooks().run {
            step("Set WireMock scenario '$TANGEM_PAY_ELIGIBILITY_SCENARIO' to '$eligibilityState'") {
                setWireMockScenarioState(TANGEM_PAY_ELIGIBILITY_SCENARIO, eligibilityState)
            }
            step("Set WireMock scenario '$moneyAccountScenario' to '$accountActiveTwoCardsState'") {
                setWireMockScenarioState(moneyAccountScenario, accountActiveTwoCardsState)
            }
            step("Open 'Main' screen of the wallet with Tangem Pay") { openMainWithMoneyAccountWallet() }
            step("Expand 'Pay' group") { expandTangemPayGroup(threeAccountsLabel) }
            step("Assert card row subtitle is '$twoCardsSubtitle'") {
                flakySafely(WAIT_UNTIL_TIMEOUT) {
                    onTangemPayGroup { cardRowWithText(twoCardsSubtitle).assertIsDisplayed() }
                }
            }
            step("Scroll to '$moneyAccountName' row") { onTangemPayGroup { scrollToMoneyAccountRow() } }
            step("Assert '$moneyAccountName' row shows '$moneyAccountBalance'") {
                onTangemPayGroup { moneyAccountRowWithText(moneyAccountBalance).assertIsDisplayed() }
            }
        }
    }

    @AllureId("14109")
    @DisplayName("Pay group: the collapsed group shows Pay, 3 accounts and the sum of the balances in USD")
    @Test
    fun collapsedGroupShowsTitleAccountsCountAndTotalTest() {
        setupHooks().run {
            step("Set WireMock scenario '$TANGEM_PAY_ELIGIBILITY_SCENARIO' to '$eligibilityState'") {
                setWireMockScenarioState(TANGEM_PAY_ELIGIBILITY_SCENARIO, eligibilityState)
            }
            step("Set WireMock scenario '$moneyAccountScenario' to '$accountActiveState'") {
                setWireMockScenarioState(moneyAccountScenario, accountActiveState)
            }
            step("Open 'Main' screen of the wallet with Tangem Pay") { openMainWithMoneyAccountWallet() }
            step("Expand 'Pay' group") { expandTangemPayGroup(threeAccountsLabel) }
            step("Assert card row amount is '$cardBalance'") {
                flakySafely(WAIT_UNTIL_TIMEOUT) {
                    onTangemPayGroup { cardRowWithText(cardBalance).assertIsDisplayed() }
                }
            }
            step("Scroll to '$moneyAccountName' row") { onTangemPayGroup { scrollToMoneyAccountRow() } }
            step("Assert '$moneyAccountName' row amount is '$moneyAccountBalance'") {
                flakySafely(WAIT_UNTIL_TIMEOUT) {
                    onTangemPayGroup { moneyAccountRowWithText(moneyAccountBalance).assertIsDisplayed() }
                }
            }
            step("Collapse 'Pay' group") { collapseTangemPayGroup() }
            step("Assert 'Pay' group header shows '$threeAccountsLabel', '$groupBalance' and '$currency'") {
                onTangemPayGroup {
                    headerWithText(threeAccountsLabel).assertIsDisplayed()
                    headerWithText(groupBalance).assertIsDisplayed()
                    headerWithText(currency).assertIsDisplayed()
                }
            }
            step("Assert card row and '$moneyAccountName' row are not displayed") {
                onTangemPayGroup {
                    cardRow.assertDoesNotExist()
                    moneyAccountRow.assertDoesNotExist()
                }
            }
        }
    }

    @AllureId("14110")
    @DisplayName("Pay group: a not-started USD account row shows ACH and Details without an amount")
    @Test
    fun notStartedUsdAccountRowShowsDetailsWithoutAmountTest() {
        setupHooks().run {
            step("Set WireMock scenario '$TANGEM_PAY_ELIGIBILITY_SCENARIO' to '$eligibilityState'") {
                setWireMockScenarioState(TANGEM_PAY_ELIGIBILITY_SCENARIO, eligibilityState)
            }
            step("Set WireMock scenario '$moneyAccountScenario' to '$accountNotStartedState'") {
                setWireMockScenarioState(moneyAccountScenario, accountNotStartedState)
            }
            step("Open 'Main' screen of the wallet with Tangem Pay") { openMainWithMoneyAccountWallet() }
            step("Expand 'Pay' group") { expandTangemPayGroup(threeAccountsLabel) }
            step("Scroll to '$moneyAccountName' row") { onTangemPayGroup { scrollToMoneyAccountRow() } }
            step("Assert '$moneyAccountName' row shows '$achSubtitle'") {
                flakySafely(WAIT_UNTIL_TIMEOUT) {
                    onTangemPayGroup {
                        moneyAccountRowWithText(moneyAccountName).assertIsDisplayed()
                        moneyAccountRowWithText(achSubtitle).assertIsDisplayed()
                    }
                }
            }
            step("Assert 'Details' button is displayed in '$moneyAccountName' row") {
                onTangemPayGroup { moneyAccountDetailsButton.assertIsDisplayed() }
            }
            step("Assert '$moneyAccountName' row shows no amount") {
                onTangemPayGroup { moneyAccountRowWithText(text = "$", substring = true).assertDoesNotExist() }
            }
        }
    }

    @AllureId("14111")
    @DisplayName("Pay group: USD is shown under the card amount and under the USD account amount")
    @Test
    fun expandedGroupShowsCurrencyUnderAmountsTest() {
        setupHooks().run {
            step("Set WireMock scenario '$TANGEM_PAY_ELIGIBILITY_SCENARIO' to '$eligibilityState'") {
                setWireMockScenarioState(TANGEM_PAY_ELIGIBILITY_SCENARIO, eligibilityState)
            }
            step("Set WireMock scenario '$moneyAccountScenario' to '$accountActiveState'") {
                setWireMockScenarioState(moneyAccountScenario, accountActiveState)
            }
            step("Open 'Main' screen of the wallet with Tangem Pay") { openMainWithMoneyAccountWallet() }
            step("Expand 'Pay' group") { expandTangemPayGroup(threeAccountsLabel) }
            step("Assert card row shows '$cardBalance' with '$currency'") {
                flakySafely(WAIT_UNTIL_TIMEOUT) {
                    onTangemPayGroup {
                        cardRowWithText(cardBalance).assertIsDisplayed()
                        cardRowWithText(currency).assertIsDisplayed()
                    }
                }
            }
            step("Assert '$moneyAccountName' row shows '$moneyAccountBalance' with '$currency'") {
                flakySafely(WAIT_UNTIL_TIMEOUT) {
                    onTangemPayGroup {
                        scrollToMoneyAccountRow()
                        moneyAccountRowWithText(moneyAccountBalance).assertIsDisplayed()
                        moneyAccountRowWithText(currency).assertIsDisplayed()
                    }
                }
            }
        }
    }

    @AllureId("14116")
    @DisplayName("Pay group: with the card only the card row is grouped with the EUR account row")
    @Test
    fun cardOnlyGroupsCardRowWithEurAccountRowTest() {
        setupHooks().run {
            step("Set WireMock scenario '$TANGEM_PAY_ELIGIBILITY_SCENARIO' to '$eligibilityState'") {
                setWireMockScenarioState(TANGEM_PAY_ELIGIBILITY_SCENARIO, eligibilityState)
            }
            step("Set WireMock scenario '$moneyAccountScenario' to '$accountUnavailableState'") {
                setWireMockScenarioState(moneyAccountScenario, accountUnavailableState)
            }
            step("Open 'Main' screen of the wallet with Tangem Pay") { openMainWithMoneyAccountWallet() }
            step("Expand 'Pay' group") { expandTangemPayGroup(cardAndEurAccountsLabel) }
            step("Assert card row shows '$cardsTitle' and '$SINGLE_CARD_TILE_SUBTITLE'") {
                flakySafely(WAIT_UNTIL_TIMEOUT_LONG) {
                    onTangemPayGroup {
                        cardRowWithText(cardsTitle).assertIsDisplayed()
                        cardRowWithText(SINGLE_CARD_TILE_SUBTITLE).assertIsDisplayed()
                    }
                }
            }
            step("Assert '$eurAccountName' row is displayed") {
                flakySafely(WAIT_UNTIL_TIMEOUT) { onTangemPayGroup { eurAccountRow.assertIsDisplayed() } }
            }
            step("Assert '$moneyAccountName' row is not displayed") { assertMoneyAccountRowNeverShown() }
        }
    }

    @AllureId("14117")
    @DisplayName("Pay group: with the USD account only there is no group and the account is a separate row")
    @Test
    fun usdAccountOnlyShowsUsdAccountRowWithoutGroupTest() {
        setupHooks().run {
            step("Set WireMock scenario '$TANGEM_PAY_ELIGIBILITY_SCENARIO' to '$eligibilityState'") {
                setWireMockScenarioState(TANGEM_PAY_ELIGIBILITY_SCENARIO, eligibilityState)
            }
            step("Set WireMock scenario '$moneyAccountScenario' to '$accountOnlyNoCardState'") {
                setWireMockScenarioState(moneyAccountScenario, accountOnlyNoCardState)
            }
            step("Open 'Main' screen of the wallet with Tangem Pay") { openMainWithMoneyAccountWallet() }
            step("Assert '$moneyAccountName' row shows '$yieldModeDisabledSubtitle' and '$moneyAccountBalance'") {
                flakySafely(WAIT_UNTIL_TIMEOUT_LONG) {
                    onTangemPayGroup {
                        scrollToMoneyAccountRow()
                        moneyAccountRowWithText(yieldModeDisabledSubtitle).assertIsDisplayed()
                        moneyAccountRowWithText(moneyAccountBalance).assertIsDisplayed()
                    }
                }
            }
            step("Assert 'Pay' group is not displayed") { assertTangemPayGroupNeverShown() }
            step("Assert card row is not displayed") { onTangemPayGroup { cardRow.assertDoesNotExist() } }
        }
    }

    @AllureId("14118")
    @DisplayName("Pay group: the collapsed group stays collapsed after leaving Main and coming back")
    @Test
    fun collapsedGroupStaysCollapsedAfterLeavingMainTest() {
        setupHooks().run {
            step("Set WireMock scenario '$TANGEM_PAY_ELIGIBILITY_SCENARIO' to '$eligibilityState'") {
                setWireMockScenarioState(TANGEM_PAY_ELIGIBILITY_SCENARIO, eligibilityState)
            }
            step("Set WireMock scenario '$moneyAccountScenario' to '$accountActiveState'") {
                setWireMockScenarioState(moneyAccountScenario, accountActiveState)
            }
            step("Open 'Main' screen of the wallet with Tangem Pay") { openMainWithMoneyAccountWallet() }
            step("Expand 'Pay' group") { expandTangemPayGroup(threeAccountsLabel) }
            step("Collapse 'Pay' group") { collapseTangemPayGroup() }
            step("Leave 'Main' screen through 'Details' and return") { leaveMainThroughDetailsAndReturn() }
            step("Assert 'Pay' group header with '$threeAccountsLabel' is displayed") {
                waitForTangemPayGroupHeader(threeAccountsLabel)
            }
            step("Assert card row and '$moneyAccountName' row are not displayed") {
                onTangemPayGroup {
                    cardRow.assertDoesNotExist()
                    moneyAccountRow.assertDoesNotExist()
                }
            }
        }
    }

    @AllureId("14122")
    @DisplayName("Pay group: with two cards and no USD account the card row reads 2 cards")
    @Test
    fun twoCardsWithoutUsdAccountRowShowsTwoCardsTest() {
        val cardIssueScenario = "tangem_pay_card_issue"
        val twoCardsState = "TwoCards"

        setupHooks().run {
            step("Set WireMock scenario '$TANGEM_PAY_ELIGIBILITY_SCENARIO' to '$eligibilityState'") {
                setWireMockScenarioState(TANGEM_PAY_ELIGIBILITY_SCENARIO, eligibilityState)
            }
            step("Set WireMock scenario '$moneyAccountScenario' to '$accountUnavailableState'") {
                setWireMockScenarioState(moneyAccountScenario, accountUnavailableState)
            }
            step("Set WireMock scenario '$cardIssueScenario' to '$twoCardsState'") {
                setWireMockScenarioState(cardIssueScenario, twoCardsState)
            }
            step("Open 'Main' screen of the wallet with Tangem Pay") { openMainWithMoneyAccountWallet() }
            step("Expand 'Pay' group") { expandTangemPayGroup(cardAndEurAccountsLabel) }
            step("Assert card row subtitle is '$twoCardsSubtitle'") {
                flakySafely(WAIT_UNTIL_TIMEOUT_LONG) {
                    onTangemPayGroup { cardRowWithText(twoCardsSubtitle).assertIsDisplayed() }
                }
            }
        }
    }

    @AllureId("14125")
    @DisplayName("Pay group: the collapsed group with not-started USD and EUR accounts reads 3 accounts")
    @Test
    fun collapsedGroupWithNotStartedUsdAccountShowsThreeAccountsTest() {
        setupHooks().run {
            step("Set WireMock scenario '$TANGEM_PAY_ELIGIBILITY_SCENARIO' to '$eligibilityState'") {
                setWireMockScenarioState(TANGEM_PAY_ELIGIBILITY_SCENARIO, eligibilityState)
            }
            step("Set WireMock scenario '$moneyAccountScenario' to '$accountNotStartedState'") {
                setWireMockScenarioState(moneyAccountScenario, accountNotStartedState)
            }
            step("Open 'Main' screen of the wallet with Tangem Pay") { openMainWithMoneyAccountWallet() }
            step("Assert collapsed 'Pay' group header reads '$threeAccountsLabel'") {
                waitForTangemPayGroupHeader(threeAccountsLabel)
            }
            step("Assert card row and '$moneyAccountName' row are not displayed") {
                onTangemPayGroup {
                    cardRow.assertDoesNotExist()
                    moneyAccountRow.assertDoesNotExist()
                }
            }
        }
    }
}