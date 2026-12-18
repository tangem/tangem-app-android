package com.tangem.tests.actionButtons

import com.tangem.common.BaseTestCase
import com.tangem.common.constants.TestConstants.QUOTES_API_SCENARIO
import com.tangem.common.constants.TestConstants.USER_TOKENS_API_SCENARIO
import com.tangem.common.constants.TestConstants.WAIT_UNTIL_TIMEOUT
import com.tangem.common.constants.TestConstants.WAIT_UNTIL_TIMEOUT_LONG
import com.tangem.common.extensions.clickWithAssertion
import com.tangem.common.extensions.extractText
import com.tangem.common.utils.setWireMockScenarioState
import com.tangem.core.res.R
import com.tangem.scenarios.openTokenDetailsFromTokenList
import com.tangem.scenarios.checkQrCodeBottomSheetScenario
import com.tangem.scenarios.goToQrCodeBottomSheet
import com.tangem.scenarios.openMainScreen
import com.tangem.scenarios.openSendFromTokenDetails
import com.tangem.scenarios.openSwapFromZeroBalanceToken
import com.tangem.scenarios.pullToRefreshTokenDetails
import com.tangem.scenarios.synchronizeAddresses
import com.tangem.screens.onAddFundsBottomSheet
import com.tangem.screens.onDialog
import com.tangem.screens.onMainScreen
import com.tangem.screens.onOperationIsUnavailableDialog
import com.tangem.screens.onSendScreen
import com.tangem.screens.onSwapStoriesScreen
import com.tangem.screens.onSwapTokenScreen
import com.tangem.screens.onTokenDetailsScreen
import com.tangem.screens.onTransferBottomSheet
import com.tangem.screens.onTxHistoryScreen
import dagger.hilt.android.testing.HiltAndroidTest
import io.github.kakaocup.kakao.common.utilities.getResourceString
import io.qameta.allure.kotlin.AllureId
import io.qameta.allure.kotlin.junit4.DisplayName
import org.junit.Ignore
import org.junit.Test
import com.tangem.screens.onOperationIsUnavailableDialog

@HiltAndroidTest
class TokenDetailsScreenActionButtonsTest : BaseTestCase() {

    @AllureId("594")
    @DisplayName("Action buttons (token details screen): validate UI")
    @Test
    @Ignore("[REDACTED_JIRA]")
    fun actionButtonsValidateUiTest() {
        val tokenTitle = "Bitcoin"

        setupHooks().run {
            step("Open 'Main Screen'") {
                openMainScreen()
            }
            step("Synchronize addresses") {
                synchronizeAddresses()
            }
            step("Click on token with name: '$tokenTitle'") {
                waitForIdle()
                onMainScreen { tokenWithTitleAndAddress(tokenTitle).performClick() }
            }
            step("Assert 'Add funds' button is displayed") {
                onTokenDetailsScreen { addFundsButton.assertIsDisplayed() }
            }
            step("Assert 'Swap' button is displayed") {
                onTokenDetailsScreen { swapButton.assertIsDisplayed() }
            }
            step("Assert 'Transfer' button is displayed") {
                onTokenDetailsScreen { transferButton.assertIsDisplayed() }
            }
            step("Click on 'Add funds' button") {
                onTokenDetailsScreen { addFundsButton.clickWithAssertion() }
            }
            step("Assert 'Buy' button in bottom sheet is displayed") {
                onAddFundsBottomSheet { buyButton.assertIsDisplayed() }
            }
            step("Assert 'Swap' button in bottom sheet is displayed") {
                onAddFundsBottomSheet { swapButton.assertIsDisplayed() }
            }
            step("Assert 'Receive' button in bottom sheet is displayed") {
                onAddFundsBottomSheet { receiveButton.assertIsDisplayed() }
            }
            step("Click on 'Close' button in bottom sheet") {
                onAddFundsBottomSheet { closeButton.clickWithAssertion() }
            }
            step("Click on 'Transfer' button") {
                onTokenDetailsScreen { transferButton.clickWithAssertion() }
            }
            step("Assert 'Send' button in bottom sheet is displayed") {
                onTransferBottomSheet { sendButton.assertIsDisplayed() }
            }
            step("Assert 'Swap' button in bottom sheet is displayed") {
                onTransferBottomSheet { swapButton.assertIsDisplayed() }
            }
            step("Assert 'Sell' button in bottom sheet is displayed") {
                onTransferBottomSheet { sellButton.assertIsDisplayed() }
            }
        }
    }

    @AllureId("593")
    @DisplayName("Action buttons (token details screen): check buttons state")
    @Test
    fun checkActionButtonsStateTest() {
        val tokenTitle = "Bitcoin"

        setupHooks().run {
            step("Open 'Main Screen'") {
                openMainScreen()
            }
            step("Synchronize addresses") {
                synchronizeAddresses()
            }
            step("Click on token with name: '$tokenTitle'") {
                waitForIdle()
                onMainScreen { tokenWithTitleAndAddress(tokenTitle).performClick() }
            }
            step("Assert 'Add funds' button is enabled") {
                onTokenDetailsScreen { addFundsButton.assertIsEnabled() }
            }
            step("Assert 'Swap' button is disabled") {
                onTokenDetailsScreen { swapButton.assertIsNotEnabled() }
            }
            step("Assert 'Transfer' button is enabled") {
                onTokenDetailsScreen { transferButton.assertIsEnabled() }
            }
            step("Click on 'Add funds' button") {
                onTokenDetailsScreen { addFundsButton.clickWithAssertion() }
            }
            step("Assert 'Get $tokenTitle' bottom-sheet is displayed") {
                onAddFundsBottomSheet { titleWithTokenName(tokenTitle).assertIsDisplayed() }
            }
            step("Assert 'Buy' button in bottom sheet is enabled") {
                onAddFundsBottomSheet { buyButton.assertIsEnabled() }
            }
            step("Assert 'Swap' button in bottom sheet is not enabled") {
                onAddFundsBottomSheet { swapButton.assertIsNotEnabled() }
            }
            step("Assert 'Receive' button in bottom sheet is enabled") {
                onAddFundsBottomSheet { receiveButton.assertIsEnabled() }
            }
            step("Click on 'Close' button in bottom sheet") {
                onAddFundsBottomSheet { closeButton.clickWithAssertion() }
            }
            step("Click on 'Transfer' button") {
                onTokenDetailsScreen { transferButton.clickWithAssertion() }
            }
            step("Assert 'Send' button in bottom sheet is enabled") {
                onTransferBottomSheet { sendButton.assertIsEnabled() }
            }
            step("Assert 'Swap' button in bottom sheet is disabled") {
                onTransferBottomSheet { swapButton.assertIsNotEnabled() }
            }
            step("Assert 'Sell' button in bottom sheet is disabled") {
                onTransferBottomSheet { sellButton.assertIsNotEnabled() }
            }
        }
    }

    @AllureId("4459")
    @DisplayName("Action buttons (token details screen): check 'Swap' button (success)")
    @Test
    fun checkSwapButtonSuccessTest() {
        val tokenTitle = "Ethereum"
        val tokenSymbol = "ETH"

        setupHooks().run {
            step("Open 'Main Screen'") {
                openMainScreen()
            }
            step("Synchronize addresses") {
                synchronizeAddresses()
            }
            step("Click on token with name: '$tokenTitle'") {
                waitForIdle()
                onMainScreen { tokenWithTitleAndAddress(tokenTitle).performClick() }
            }
            step("Click on 'Swap' button") {
                onTokenDetailsScreen { swapButton.performClick() }
            }
            step("Close 'Stories' screen") {
                onSwapStoriesScreen { closeButton.clickWithAssertion() }
            }
            step("Assert 'Swap' screen title is displayed") {
                onSwapTokenScreen { title.assertIsDisplayed() }
            }
            step("Assert token symbol: '$tokenSymbol' is displayed") {
                onSwapTokenScreen { swapTokenSymbol(tokenSymbol).assertIsDisplayed() }
            }
        }
    }

    @AllureId("4461")
    @DisplayName("Action buttons (token details screen): 'Swap' shows an unavailability alert on Express error")
    @Test
    fun swapUnavailableOnExpressErrorTest() {
        val tokenTitle = "Polygon"
        val assetsScenarioName = "express_api_assets"
        val assetsErrorState = "Error"

        setupHooks().run {
            step("Set WireMock scenario: '$assetsScenarioName' to state: '$assetsErrorState'") {
                setWireMockScenarioState(scenarioName = assetsScenarioName, state = assetsErrorState)
            }
            step("Open 'Main Screen'") {
                openMainScreen()
            }
            step("Synchronize addresses") {
                synchronizeAddresses()
            }
            step("Assert token '$tokenTitle' is displayed") {
                onMainScreen { tokenWithTitleAndAddress(tokenTitle).assertIsDisplayed() }
            }
            step("Click on token with name: '$tokenTitle'") {
                openTokenDetailsFromTokenList(tokenTitle)
            }
            step("Assert 'Swap' button is enabled") {
                onTokenDetailsScreen {
                    flakySafely(WAIT_UNTIL_TIMEOUT) { swapButton.assertIsEnabled() }
                }
            }
            step("Click on 'Swap' button") {
                onTokenDetailsScreen { swapButton.performClick() }
            }
            step("Assert swap unavailability alert is displayed") {
                onOperationIsUnavailableDialog {
                    flakySafely(WAIT_UNTIL_TIMEOUT) { text.assertIsDisplayed() }
                }
            }
            step("Assert 'Swap' screen is not displayed") {
                onSwapTokenScreen { title.assertDoesNotExist() }
            }
            step("Click on 'OK' button") {
                onOperationIsUnavailableDialog { okButton.clickWithAssertion() }
            }
            step("Assert swap unavailability alert is not displayed") {
                onOperationIsUnavailableDialog { text.assertDoesNotExist() }
            }
            step("Assert 'Token details' screen is displayed") {
                onTokenDetailsScreen { screenContainer.assertIsDisplayed() }
            }
        }
    }

    @AllureId("9455")
    @DisplayName("Action buttons (token details screen): 'Swap' for a zero-balance token pre-fills the most funded token as source")
    @Test
    fun checkSwapForZeroBalanceTokenTest() {
        val emptyTokenTitle = "Polygon"
        val emptyTokenSymbol = "POL"
        val mostFundedTokenSymbol = "ETH"
        val mainAccountName = getResourceString(R.string.account_main_account_title)
        val polygonBalanceScenarioName = "polygon_coin_balance"
        val zeroBalanceState = "ZeroBalance"
        val pairsToScenarioName = "polygon_pos_to_pairs"
        val pairsToScenarioState = "SwapTokensSwitch"

        setupHooks().run {
            step("Set WireMock scenario: '$polygonBalanceScenarioName' to state: '$zeroBalanceState'") {
                setWireMockScenarioState(polygonBalanceScenarioName, zeroBalanceState)
            }
            step("Set WireMock scenario: '$pairsToScenarioName' to state: '$pairsToScenarioState'") {
                setWireMockScenarioState(pairsToScenarioName, pairsToScenarioState)
            }
            step("Open 'Main Screen'") {
                openMainScreen()
            }
            step("Synchronize addresses") {
                synchronizeAddresses()
            }
            step("Open 'Swap' from the zero-balance '$emptyTokenTitle' token") {
                openSwapFromZeroBalanceToken(tokenName = emptyTokenTitle, accountName = mainAccountName)
            }
            step("Assert '$mostFundedTokenSymbol' is pre-filled as the source token") {
                onSwapTokenScreen {
                    flakySafely(WAIT_UNTIL_TIMEOUT) { swapTokenSymbol(mostFundedTokenSymbol).assertIsDisplayed() }
                }
            }
            step("Assert '$emptyTokenSymbol' is set as the receive token") {
                onSwapTokenScreen {
                    flakySafely(WAIT_UNTIL_TIMEOUT) { receiveTokenSymbol(emptyTokenSymbol).assertIsDisplayed() }
                }
            }
        }
    }

    @AllureId("3590")
    @DisplayName("Action buttons (token details screen): validate UI")
    @Test
    fun checkReceiveButtonTest() {
        val tokenTitle = "Bitcoin"

        setupHooks().run {
            step("Open 'Main Screen'") {
                openMainScreen()
            }
            step("Synchronize addresses") {
                synchronizeAddresses()
            }
            step("Click on token with name: '$tokenTitle'") {
                waitForIdle()
                onMainScreen { tokenWithTitleAndAddress(tokenTitle).performClick() }
            }
            step("Click on 'Add funds' button") {
                onTokenDetailsScreen { addFundsButton.clickWithAssertion() }
            }
            step("Click on 'Receive' button in bottom sheet") {
                onAddFundsBottomSheet { receiveButton.clickWithAssertion() }
            }
            step("Go to QR code bottom sheet") {
                flakySafely(WAIT_UNTIL_TIMEOUT) {
                    goToQrCodeBottomSheet()
                }
            }
            step("Check QR code bottom sheet") {
                checkQrCodeBottomSheetScenario()
            }
        }
    }

    @AllureId("591")
    @DisplayName("Action buttons (token details screen): send available for funded token, unavailable for empty token")
    @Test
    fun checkSendAvailabilityForFundedAndEmptyTokenTest() {
        val emptyTokenTitle = "Polygon"
        val fundedTokenTitle = "Ethereum"
        val polygonBalanceScenarioName = "polygon_coin_balance"
        val polygonBalanceScenarioState = "ZeroBalance"

        setupHooks().run {
            step("Set WireMock scenario: '$polygonBalanceScenarioName' to state: '$polygonBalanceScenarioState'") {
                setWireMockScenarioState(polygonBalanceScenarioName, polygonBalanceScenarioState)
            }
            step("Open 'Main Screen'") {
                openMainScreen()
            }
            step("Synchronize addresses") {
                synchronizeAddresses()
            }
            step("Click on token with name: '$emptyTokenTitle'") {
                waitForIdle()
                openTokenDetailsFromTokenList(emptyTokenTitle)
            }
            step("Assert 'Token details' screen is displayed") {
                onTokenDetailsScreen { screenContainer.assertIsDisplayed() }
            }
            step("Assert 'Transfer' button is not displayed for the empty token") {
                onTokenDetailsScreen { transferButton.assertIsNotDisplayed() }
            }
            step("Go back to 'Main Screen'") {
                device.uiDevice.pressBack()
            }
            step("Assert 'Main Screen' is displayed") {
                onMainScreen { screenContainer.assertIsDisplayed() }
            }
            step("Click on token with name: '$fundedTokenTitle'") {
                openTokenDetailsFromTokenList(fundedTokenTitle)
            }
            step("Assert 'Transfer' button is displayed for the funded token") {
                onTokenDetailsScreen { transferButton.assertIsDisplayed() }
            }
            step("Open the send flow from token details") {
                openSendFromTokenDetails()
            }
            step("Assert 'Send' screen is displayed") {
                onSendScreen { amountInputTextField.assertIsDisplayed() }
            }
        }
    }

    @AllureId("4465")
    @DisplayName("Action buttons (token details screen): 'Send' blocked while a transaction is active, works after completion")
    @Test
    fun sendBlockedWhileTransactionActiveTest() {
        val tokenName = "Dogecoin"
        val txHistoryScenarioName = "dogecoin_tx_history"
        // Answers both address requests: `?details=txs` (the history screen) and the query-less one (the
        // balance the wallet manager reads), so the transaction is both visible in the history and blocking
        // 'Send' — which is what the test case expects. Plain "UnconfirmedOutgoing" only answers the former,
        // and must stay that way: test 10209 pairs it with a zero balance.
        val activeTxState = "UnconfirmedOutgoingWithBalance"
        // "Empty" answers `?details=txs` only, so the query-less request falls through to dogecoin_balance and
        // reports no pending transaction. Not "Started"/"OutgoingTransaction": their responses carry an
        // unconfirmed transaction as well, so neither can mean "the transaction is done".
        val completedTxState = "Empty"
        val sendingTitle = getResourceString(R.string.common_sending)
        val pendingSendMessagePrefix =
            getResourceString(R.string.token_button_unavailability_reason_pending_transaction_send).substringBefore("%")

        setupHooks().run {
            step("Set WireMock scenario: '$USER_TOKENS_API_SCENARIO' to state: '$tokenName'") {
                setWireMockScenarioState(scenarioName = USER_TOKENS_API_SCENARIO, state = tokenName)
            }
            step("Set WireMock scenario: '$QUOTES_API_SCENARIO' to state: '$tokenName'") {
                setWireMockScenarioState(scenarioName = QUOTES_API_SCENARIO, state = tokenName)
            }
            // The active transaction is a precondition of the test case, so it is pinned by the mock instead of
            // being produced by an actual send: a sent transaction only lives in the wallet manager's memory and
            // any balance refresh reconciles it away, which made this test race ([REDACTED_TASK_KEY]).
            step("Set WireMock scenario: '$txHistoryScenarioName' to state: '$activeTxState'") {
                setWireMockScenarioState(scenarioName = txHistoryScenarioName, state = activeTxState)
            }
            step("Open 'Main Screen'") {
                openMainScreen()
            }
            step("Synchronize addresses") {
                synchronizeAddresses()
            }
            step("Click on token with name: '$tokenName'") {
                openTokenDetailsFromTokenList(tokenName)
            }
            step("Assert 'Token details' screen is displayed") {
                onTokenDetailsScreen { screenContainer.assertIsDisplayed() }
            }
            step("Assert active outgoing '$sendingTitle' transaction block is displayed") {
                flakySafely(WAIT_UNTIL_TIMEOUT_LONG) {
                    onTxHistoryScreen { transactionItem(sendingTitle).assertIsDisplayed() }
                }
            }
            step("Open the transfer bottom sheet") {
                onTokenDetailsScreen { transferButton.clickWithAssertion() }
            }
            step("Assert 'Send' button is not enabled while the transaction is active") {
                flakySafely(WAIT_UNTIL_TIMEOUT_LONG) {
                    onTransferBottomSheet { sendButton.assertIsNotEnabled() }
                }
            }
            step("Click on 'Send' button") {
                onTransferBottomSheet { sendButton.performClick() }
            }
            step("Assert pending-transaction notification dialog is displayed") {
                onDialog { containerWithText(pendingSendMessagePrefix).assertIsDisplayed() }
            }
            step("Assert 'Send' screen is not opened") {
                onSendScreen { amountInputTextField.assertDoesNotExist() }
            }
            // Tapping the 'Send' row dismisses the transfer bottom sheet (onActionDispatched) before the dialog shows.
            step("Close the notification dialog") {
                onDialog { okButton.clickWithAssertion() }
            }
            // The balance shown while the transaction is active (0.1 DOGE) differs from the completed one
            // (5.8 DOGE), so its change is a direct signal that the *balance* was re-read — unlike the
            // transaction history, which `onRefreshSwipe` loads in a parallel coroutine and which therefore
            // can update while the balance fetch is still running.
            var balanceWhileActive = ""
            step("Read the balance while the transaction is active") {
                onTokenDetailsScreen { balanceWhileActive = fiatBalance.extractText() }
            }
            step("Set WireMock scenario: '$txHistoryScenarioName' to state: '$completedTxState'") {
                setWireMockScenarioState(scenarioName = txHistoryScenarioName, state = completedTxState)
            }
            // Retried because the gesture reaches the refresh container only sometimes: a swipe that misses
            // issues no request at all (verified in the WireMock journal). Only pull-to-refresh re-reads the
            // balance — `forceUpdate = true` — while app start serves it from the cache.
            step("Pull to refresh until the balance is re-read") {
                flakySafely(WAIT_UNTIL_TIMEOUT_LONG, intervalMs = 2_000) {
                    pullToRefreshTokenDetails()
                    onTokenDetailsScreen {
                        val current = fiatBalance.extractText()
                        // AssertionError on purpose: flakySafely only retries its allowed exception types, so
                        // a require()/error() here would fail the test on the very first missed swipe.
                        if (current == balanceWhileActive) {
                            throw AssertionError("Balance is still '$current' — the refresh has not landed yet")
                        }
                    }
                }
            }
            step("Open the transfer bottom sheet again") {
                onTokenDetailsScreen { transferButton.clickWithAssertion() }
            }
            step("Assert 'Send' button is enabled after the transaction is completed") {
                flakySafely(WAIT_UNTIL_TIMEOUT_LONG) {
                    onTransferBottomSheet { sendButton.assertIsEnabled() }
                }
            }
            step("Click on 'Send' button") {
                onTransferBottomSheet { sendButton.performClick() }
            }
            step("Assert 'Send' screen is displayed") {
                flakySafely(WAIT_UNTIL_TIMEOUT_LONG) {
                    onSendScreen { amountInputTextField.assertIsDisplayed() }
                }
            }
        }
    }

    @AllureId("10209")
    @DisplayName("Action buttons (token details screen): 'Send' unavailable for a zero-balance token with an active transaction")
    @Test
    fun sendUnavailableForZeroBalanceWithActiveTransactionTest() {
        val tokenName = "Dogecoin"
        val zeroBalanceState = "ZeroBalance"
        val activeTxHistoryState = "UnconfirmedOutgoing"
        val balanceScenarioName = "dogecoin_balance"
        val txHistoryScenarioName = "dogecoin_tx_history"
        val sendingTitle = getResourceString(R.string.common_sending)

        setupHooks().run {
            step("Set WireMock scenario: '$USER_TOKENS_API_SCENARIO' to state: '$tokenName'") {
                setWireMockScenarioState(scenarioName = USER_TOKENS_API_SCENARIO, state = tokenName)
            }
            step("Set WireMock scenario: '$QUOTES_API_SCENARIO' to state: '$tokenName'") {
                setWireMockScenarioState(scenarioName = QUOTES_API_SCENARIO, state = tokenName)
            }
            step("Set WireMock scenario: '$balanceScenarioName' to state: '$zeroBalanceState'") {
                setWireMockScenarioState(scenarioName = balanceScenarioName, state = zeroBalanceState)
            }
            step("Set WireMock scenario: '$txHistoryScenarioName' to state: '$activeTxHistoryState'") {
                setWireMockScenarioState(scenarioName = txHistoryScenarioName, state = activeTxHistoryState)
            }
            step("Open 'Main Screen'") {
                openMainScreen()
            }
            step("Synchronize addresses") {
                synchronizeAddresses()
            }
            step("Click on token with name: '$tokenName'") {
                openTokenDetailsFromTokenList(tokenName)
            }
            step("Assert 'Token details' screen is displayed") {
                onTokenDetailsScreen { screenContainer.assertIsDisplayed() }
            }
            step("Assert active outgoing '$sendingTitle' transaction block is displayed") {
                flakySafely(WAIT_UNTIL_TIMEOUT_LONG) {
                    onTxHistoryScreen { transactionItem(sendingTitle).assertIsDisplayed() }
                }
            }
            step("Assert 'Transfer' button is not displayed for the zero-balance token") {
                onTokenDetailsScreen { transferButton.assertIsNotDisplayed() }
            }
        }
    }
}