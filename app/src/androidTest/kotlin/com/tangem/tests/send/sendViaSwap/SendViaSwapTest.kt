package com.tangem.tests.send.sendViaSwap

import com.tangem.common.BaseTestCase
import com.tangem.common.constants.TestConstants.ETHEREUM_RECIPIENT_ADDRESS
import com.tangem.common.constants.TestConstants.POLYGON_RECIPIENT_ADDRESS
import com.tangem.common.constants.TestConstants.QUOTES_API_SCENARIO
import com.tangem.common.constants.TestConstants.SOLANA_RECIPIENT_ADDRESS
import com.tangem.common.constants.TestConstants.USER_TOKENS_API_SCENARIO
import com.tangem.common.constants.TestConstants.SVS_SEED_PHRASE_12
import com.tangem.common.constants.TestConstants.XRP_ACTIVATED_RECIPIENT_ADDRESS
import com.tangem.common.constants.TestConstants.WAIT_UNTIL_TIMEOUT
import com.tangem.common.constants.TestConstants.WAIT_UNTIL_TIMEOUT_LONG
import com.tangem.common.extensions.extractText
import com.tangem.common.extensions.clickWithAssertion
import com.tangem.common.utils.getWireMockRequestCountByQueryParam
import com.tangem.common.utils.setWireMockScenarioState
import com.tangem.core.res.R
import com.tangem.domain.models.scan.ProductType
import com.tangem.scenarios.*
import com.tangem.screens.*
import com.tangem.tap.domain.sdk.mocks.content.Wallet2WithDerivationsMockContent
import dagger.hilt.android.testing.HiltAndroidTest
import io.github.kakaocup.kakao.common.utilities.getResourceString
import io.qameta.allure.kotlin.AllureId
import io.qameta.allure.kotlin.junit4.DisplayName
import org.junit.Assert.assertTrue
import org.junit.Test

@HiltAndroidTest
class SendViaSwapTest : BaseTestCase() {

    @AllureId("3970")
    @DisplayName("Send via Swap: check unsupported token error")
    @Test
    fun unsupportedTokenErrorTest() {
        val tokenName = "Bitcoin"
        val stellar = "Stellar"
        val bitcoinBalanceScenarioName = "bitcoin_utxo"
        val bitcoinBalanceScenarioState = "Balance"
        val assetsScenarioName = "express_api_assets"
        val assetsScenarioState = "BitcoinExchangeEnabled"
        val userTokensScenarioState = "Wallet2"
        val warningTitle = getResourceString(R.string.express_swap_not_supported_title, stellar)
        val warningMessage = getResourceString(R.string.express_swap_not_supported_text)

        setupHooks().run {

            step("Set WireMock scenario: '$bitcoinBalanceScenarioName' to state: '$bitcoinBalanceScenarioState'") {
                setWireMockScenarioState(scenarioName = bitcoinBalanceScenarioName, state = bitcoinBalanceScenarioState)
            }
            step("Set WireMock scenario: '$assetsScenarioName' to state: '$assetsScenarioState'") {
                setWireMockScenarioState(scenarioName = assetsScenarioName, state = assetsScenarioState)
            }
            step("Set WireMock scenario: '$USER_TOKENS_API_SCENARIO' to state: '$userTokensScenarioState'") {
                setWireMockScenarioState(scenarioName = USER_TOKENS_API_SCENARIO, state = userTokensScenarioState)
            }
            step("Open 'Send' screen") {
                openSendScreen(tokenName, mockContent = Wallet2WithDerivationsMockContent)
            }
            step("Click on 'Swap to another token button'") {
                onSendScreen { swapToAnotherTokenButton.performClick() }
            }
            step("Click on token: '$stellar'") {
                onSendViaSwapScreen { tokenItem(stellar).performClick() }
            }
            step("Assert warning bottom sheet icon is displayed") {
                flakySafely(WAIT_UNTIL_TIMEOUT) { onWarningBottomSheet { icon.assertIsDisplayed() } }
            }
            step("Assert warning bottom sheet title is displayed") {
                flakySafely(WAIT_UNTIL_TIMEOUT) { onWarningBottomSheet { title(warningTitle).assertIsDisplayed() } }
            }
            step("Assert warning bottom sheet message is displayed") {
                flakySafely(WAIT_UNTIL_TIMEOUT) { onWarningBottomSheet { message(warningMessage).assertIsDisplayed() } }
            }
            step("Click on 'Ok, Got it!' button") {
                onWarningBottomSheet { okGotItButton.performClick() }
            }
        }
    }

    @AllureId("3968")
    @DisplayName("Send via Swap: flow with token search and data changes")
    @Test
    fun sendViaSwapFlowWithTokenSearchAndDataChangesTest() {
        val tokenName = "Bitcoin"
        val swapTokenName = "Ethereum"
        val notAddedTokenName = "XRP"
        val notAddedTokenNetwork = "XRP Ledger"
        val main = "MAIN"
        val firstInputAmount = "0.001"
        val secondInputAmount = "0.002"
        val bestRateProviderName = "SimpleSwap"
        val regularProviderName = "ChangeHero"
        val cexType = "CEX"
        val fastSelectorItem = getResourceString(R.string.common_fee_selector_option_fast)
        var capturedFastFee: String? = null
        val bitcoinBalanceScenarioName = "bitcoin_utxo"
        val bitcoinBalanceScenarioState = "Balance"
        val assetsScenarioName = "express_api_assets"
        val assetsScenarioState = "BitcoinExchangeEnabledWithXRP"
        val coinsScenarioName = "coins_api"
        val coinsScenarioState = "WithXRP"
        val userTokensScenarioState = "Wallet2"

        setupHooks().run {

            step("Set WireMock scenario: '$bitcoinBalanceScenarioName' to state: '$bitcoinBalanceScenarioState'") {
                setWireMockScenarioState(scenarioName = bitcoinBalanceScenarioName, state = bitcoinBalanceScenarioState)
            }
            step("Set WireMock scenario: '$assetsScenarioName' to state: '$assetsScenarioState'") {
                setWireMockScenarioState(scenarioName = assetsScenarioName, state = assetsScenarioState)
            }
            step("Set WireMock scenario: '$USER_TOKENS_API_SCENARIO' to state: '$userTokensScenarioState'") {
                setWireMockScenarioState(scenarioName = USER_TOKENS_API_SCENARIO, state = userTokensScenarioState)
            }
            step("Set WireMock scenario: '$coinsScenarioName' to state: '$coinsScenarioState'") {
                setWireMockScenarioState(scenarioName = coinsScenarioName, state = coinsScenarioState)
            }

            step("Open 'Send' screen") {
                openSendScreen(tokenName, mockContent = Wallet2WithDerivationsMockContent)
            }
            step("Type '$firstInputAmount' in text field") {
                onSendScreen { amountInputTextField.performTextInput(firstInputAmount) }
            }
            step("Click on 'Swap to another token' button") {
                onSendScreen { swapToAnotherTokenButton.performClick() }
            }
            step("Type '$notAddedTokenName' in search text field") {
                onSendViaSwapScreen {
                    searchField.performClick()
                    searchField.performTextInput(notAddedTokenName)
                }
            }
            step("Assert token '$notAddedTokenName' that is not in the wallet is found") {
                onSendViaSwapScreen {
                    flakySafely(WAIT_UNTIL_TIMEOUT_LONG) { tokenItem(notAddedTokenName).assertIsDisplayed() }
                }
            }
            step("Click on token: '$notAddedTokenName'") {
                onSendViaSwapScreen { tokenItem(notAddedTokenName).performClick() }
            }
            step("Assert network '$notAddedTokenNetwork' is offered for '$notAddedTokenName'") {
                onChooseNetworkBottomSheet {
                    flakySafely(WAIT_UNTIL_TIMEOUT_LONG) { networkItem(notAddedTokenNetwork).assertIsDisplayed() }
                }
            }
            step("Click on 'Close' button to close network selection") {
                onChooseNetworkBottomSheet {
                    closeButton.performClick()
                    flakySafely(WAIT_UNTIL_TIMEOUT) { networkItem(notAddedTokenNetwork).assertIsNotDisplayed() }
                }
            }
            step("Type '$swapTokenName' in search text field") {
                onSendViaSwapScreen { searchField.performTextReplacement(swapTokenName) }
            }
            step("Click on token: '$swapTokenName'") {
                onSendViaSwapScreen { tokenItem(swapTokenName).performClick() }
            }
            step("Click on '$swapTokenName $main' network") {
                onChooseNetworkBottomSheet { networkItem(swapTokenName, main).performClick() }
            }
            step("Click on 'Next' button") {
                flakySafely(WAIT_UNTIL_TIMEOUT_LONG) {
                    onSendScreen {
                        nextButton.assertIsEnabled()
                        nextButton.performClick()
                    }
                }
            }
            step("Type recipient address") {
                onSendAddressScreen { addressTextField.performTextReplacement(ETHEREUM_RECIPIENT_ADDRESS) }
            }
            step("Open 'Send confirm' screen via 'Next' button") {
                flakySafely(WAIT_UNTIL_TIMEOUT_LONG) {
                    openSendConfirmScreenViaNextButton()
                }
            }
            step("Assert 'Best rate' badge is displayed") {
                onSendConfirmScreen { bestRateBadge.assertIsDisplayed() }
            }
            step("Click on 'Provider'") {
                onSendConfirmScreen { provider.performClick() }
            }
            step("Assert '$bestRateProviderName' is displayed") {
                onSelectSwapProviderBottomSheet {
                    providerItem(
                        name = bestRateProviderName,
                        type = cexType,
                        isBestRate = true
                    ).assertIsDisplayed()
                }
            }
            step("Click on '$regularProviderName'") {
                onSelectSwapProviderBottomSheet {
                    providerItem(
                        name = regularProviderName,
                        type = cexType,
                        isBestRate = false
                    ).performClick()
                }
            }
            step("Assert provider name is '$regularProviderName'") {
                onSendConfirmScreen { providerName.assertTextContains(regularProviderName) }
            }
            step("Assert 'Best rate' badge is not displayed") {
                onSendConfirmScreen { bestRateBadge.assertIsNotDisplayed() }
            }
            step("Assert provider name is '$regularProviderName'") {
                onSendConfirmScreen { providerName.assertTextContains(regularProviderName) }
            }
            step("Open fee selector bottom sheet via click on fee selector icon") {
                flakySafely(WAIT_UNTIL_TIMEOUT_LONG) {
                    onSendConfirmScreen { feeSelectorIcon.performClick() }
                    onSendSelectNetworkFeeBottomSheet { regularFeeSelectorItem(fastSelectorItem).assertIsDisplayed() }
                }
            }
            step("Click on '$fastSelectorItem' selector item") {
                onSendSelectNetworkFeeBottomSheet { regularFeeSelectorItem(fastSelectorItem).performClick() }
            }
            step("Capture fast fee value") {
                onSendConfirmScreen { capturedFastFee = feeAmount.extractText() }
            }
            step("Click on send amount") {
                onSendConfirmScreen { primaryAmount.performClick() }
            }
            step("Click on swap token '$tokenName'") {
                onSendScreen { swapTokenName(tokenName).performClick() }
            }
            step("Type '$secondInputAmount' in text field") {
                onSendScreen { amountInputTextField.performTextReplacement(secondInputAmount) }
            }
            step("Click on 'Continue' button") {
                flakySafely(WAIT_UNTIL_TIMEOUT_LONG) {
                    onSendScreen {
                        continueButton.assertIsDisplayed()
                        continueButton.assertIsEnabled()
                        continueButton.performClick()
                    }
                    onSendConfirmScreen { sendButton.assertIsDisplayed() }
                }
            }
            step("Assert 'Best rate' badge is displayed") {
                onSendConfirmScreen { bestRateBadge.assertIsDisplayed() }
            }
            step("Assert provider name is '$bestRateProviderName'") {
                onSendConfirmScreen { providerName.assertTextContains(bestRateProviderName) }
            }
            step("Assert fee is equal to previously captured fast fee") {
                val expectedFee = requireNotNull(capturedFastFee) { "Fast fee was not captured" }
                onSendConfirmScreen { feeAmount.assertTextContains(expectedFee) }
            }
        }
    }

    @AllureId("3969")
    @DisplayName("Send via Swap: flow cancel and return")
    @Test
    fun sendViaSwapCancelAndReturnFlowTest() {
        val tokenName = "Bitcoin"
        val firstSwapTokenName = "Ethereum"
        val secondSwapTokenName = "Solana"
        val main = "MAIN"
        val inputAmount = "0.001"
        val bitcoinBalanceScenarioName = "bitcoin_utxo"
        val bitcoinBalanceScenarioState = "Balance"
        val assetsScenarioName = "express_api_assets"
        val assetsScenarioState = "BitcoinExchangeEnabled"
        val userTokensScenarioState = "Wallet2"
        val dialogTitle = getResourceString(R.string.send_with_swap_change_token_alert_title)
        val dialogMessage = getResourceString(R.string.send_with_swap_change_token_alert_message)
        val addressHint = getResourceString(R.string.send_enter_address_field_ens)

        setupHooks().run {

            step("Set WireMock scenario: '$bitcoinBalanceScenarioName' to state: '$bitcoinBalanceScenarioState'") {
                setWireMockScenarioState(scenarioName = bitcoinBalanceScenarioName, state = bitcoinBalanceScenarioState)
            }
            step("Set WireMock scenario: '$assetsScenarioName' to state: '$assetsScenarioState'") {
                setWireMockScenarioState(scenarioName = assetsScenarioName, state = assetsScenarioState)
            }
            step("Set WireMock scenario: '$USER_TOKENS_API_SCENARIO' to state: '$userTokensScenarioState'") {
                setWireMockScenarioState(scenarioName = USER_TOKENS_API_SCENARIO, state = userTokensScenarioState)
            }

            step("Open 'Send' screen") {
                openSendScreen(tokenName, mockContent = Wallet2WithDerivationsMockContent)
            }
            step("Type '$inputAmount' in text field") {
                onSendScreen { amountInputTextField.performTextInput(inputAmount) }
            }
            // The typed amount reaches the model asynchronously — leaving the screen first drops it.
            step("Assert amount '$inputAmount' is displayed before leaving the screen") {
                flakySafely(WAIT_UNTIL_TIMEOUT) {
                    onSendScreen { amountInputTextField.assertTextContains(inputAmount) }
                }
            }
            step("Click on 'Swap to another token' button") {
                onSendScreen { swapToAnotherTokenButton.performClick() }
            }
            step("Click on token: '$firstSwapTokenName'") {
                onSendViaSwapScreen { tokenItem(firstSwapTokenName).performClick() }
            }
            step("Click on '$firstSwapTokenName $main' network") {
                onChooseNetworkBottomSheet { networkItem(firstSwapTokenName, main).performClick() }
            }
            step("Click on 'Close convert' button") {
                onSendScreen { closeConvertIcon.performClick() }
            }
            step("Assert 'Swap to another token' button is displayed") {
                onSendScreen { swapToAnotherTokenButton.assertIsDisplayed() }
            }
            step("Assert amount: '$inputAmount'") {
                onSendScreen { amountInputTextField.assertTextContains(inputAmount) }
            }
            step("Click on 'Swap to another token' button") {
                onSendScreen { swapToAnotherTokenButton.performClick() }
            }
            step("Click on token: '$secondSwapTokenName'") {
                onSendViaSwapScreen { tokenItem(secondSwapTokenName).performClick() }
            }
            step("Click on '$secondSwapTokenName $main' network") {
                onChooseNetworkBottomSheet { networkItem(secondSwapTokenName, main).performClick() }
            }
            step("Click on token '$tokenName'") {
                onSendScreen { swapTokenName(tokenName).performClick() }
            }
            step("Type '$inputAmount' in text field") {
                onSendScreen { amountInputTextField.performTextInput(inputAmount) }
            }
            step("Click on 'Next' button") {
                flakySafely(WAIT_UNTIL_TIMEOUT_LONG) {
                    onSendScreen {
                        nextButton.assertIsEnabled()
                        nextButton.performClick()
                    }
                }
            }
            step("Type recipient address") {
                onSendAddressScreen { addressTextField.performTextReplacement(SOLANA_RECIPIENT_ADDRESS) }
            }
            step("Open 'Send confirm' screen via 'Next' button") {
                flakySafely(WAIT_UNTIL_TIMEOUT_LONG) {
                    openSendConfirmScreenViaNextButton()
                }
            }
            step("Click on 'Amount to receive'") {
                onSendConfirmScreen { secondaryAmount.performClick() }
            }
            step("Click on token '$secondSwapTokenName' to open 'Send via Swap' screen") {
                flakySafely(WAIT_UNTIL_TIMEOUT_LONG) {
                    onSendScreen { swapTokenName(secondSwapTokenName).performClick() }
                    onSendViaSwapScreen { tokenItem(firstSwapTokenName).assertIsDisplayed() }
                }
            }
            step("Click on token: '$firstSwapTokenName'") {
                onSendViaSwapScreen { tokenItem(firstSwapTokenName).performClick() }
            }
            step("Click on '$firstSwapTokenName $main' network") {
                onChooseNetworkBottomSheet { networkItem(firstSwapTokenName, main).performClick() }
            }
            step("Assert '$dialogTitle' dialog title is displayed") {
                onDialog { title.assertTextEquals(dialogTitle) }
            }
            step("Assert '$dialogMessage' dialog message is displayed") {
                onDialog { text.assertTextEquals(dialogMessage) }
            }
            step("Click on 'Cancel' button") {
                onDialog { cancelButton.performClick() }
            }
            step("Click on 'Close' button in network selection") {
                onChooseNetworkBottomSheet { closeButton.performClick() }
            }
            step("Click on 'Close' button") {
                onSendViaSwapScreen { closeButton.performClick() }
            }
            step("Click on 'Continue' button") {
                onSendScreen { continueButton.performClick() }
            }
            step("Assert recipient address is displayed") {
                onSendConfirmScreen { recipientAddress(SOLANA_RECIPIENT_ADDRESS).assertIsDisplayed() }
            }
            step("Click on 'Amount to receive'") {
                onSendConfirmScreen { secondaryAmount.performClick() }
            }
            step("Click on token '$secondSwapTokenName' to open 'Send via Swap' screen") {
                flakySafely(WAIT_UNTIL_TIMEOUT_LONG) {
                    onSendScreen { swapTokenName(secondSwapTokenName).performClick() }
                    onSendViaSwapScreen { tokenItem(firstSwapTokenName).assertIsDisplayed() }
                }
            }
            step("Click on token: $firstSwapTokenName") {
                onSendViaSwapScreen { tokenItem(firstSwapTokenName).performClick() }
            }
            step("Click on '$firstSwapTokenName $main' network") {
                onChooseNetworkBottomSheet { networkItem(firstSwapTokenName, main).performClick() }
            }
            step("Click on 'Change' button") {
                onDialog { changeButton.performClick() }
            }
            step("Assert '$firstSwapTokenName' is displayed") {
                onSendScreen { swapTokenName(firstSwapTokenName).assertIsDisplayed() }
            }
            step("Click on 'Next' button to open 'Send address' screen") {
                flakySafely(WAIT_UNTIL_TIMEOUT_LONG) {
                    onSendScreen {
                        nextButton.assertIsEnabled()
                        nextButton.performClick()
                    }
                    onSendAddressScreen { container.assertIsDisplayed() }
                }
            }
            step("Assert address text field is empty and hint is displayed") {
                onSendAddressScreen { addressTextFieldHint.assertTextContains(addressHint) }
            }
        }
    }

    @AllureId("3967")
    @DisplayName("Send via Swap: full successful send via swap flow")
    @Test
    fun sendViaSwapSuccessfulFlowTest() {
        val tokenName = "Bitcoin"
        val swapTokenName = "Ethereum"
        val main = "MAIN"
        val inputAmount = "0.001"
        val swapHistoryTitle = getResourceString(R.string.common_swapping)
        val bitcoinBalanceScenarioName = "bitcoin_utxo"
        val bitcoinBalanceScenarioState = "BalanceHotWalletSvS"
        val assetsScenarioName = "express_api_assets"
        val assetsScenarioState = "BitcoinExchangeEnabled"
        val hotWalletScenarioState = "HotWalletSvS"
        val providersScenarioName = "networks_providers"
        val providersScenarioState = "HotWalletSvS"

        setupHooks().run {

            step("Set WireMock scenario: '$USER_TOKENS_API_SCENARIO' to state: '$hotWalletScenarioState'") {
                setWireMockScenarioState(scenarioName = USER_TOKENS_API_SCENARIO, state = hotWalletScenarioState)
            }
            step("Set WireMock scenario: '$QUOTES_API_SCENARIO' to state: '$tokenName'") {
                setWireMockScenarioState(scenarioName = QUOTES_API_SCENARIO, state = tokenName)
            }
            step("Set WireMock scenario: '$bitcoinBalanceScenarioName' to state: '$bitcoinBalanceScenarioState'") {
                setWireMockScenarioState(scenarioName = bitcoinBalanceScenarioName, state = bitcoinBalanceScenarioState)
            }
            step("Set WireMock scenario: '$assetsScenarioName' to state: '$assetsScenarioState'") {
                setWireMockScenarioState(scenarioName = assetsScenarioName, state = assetsScenarioState)
            }
            step("Set WireMock scenario: '$providersScenarioName' to state: '$providersScenarioState'") {
                setWireMockScenarioState(scenarioName = providersScenarioName, state = providersScenarioState)
            }

            step("Open 'Main Screen' with existing hot wallet") {
                openMainScreenWithExistingHotWallet(SVS_SEED_PHRASE_12)
            }
            step("Click on token with name: '$tokenName'") {
                openTokenDetailsFromTokenList(tokenName)
            }
            step("Select token to Send via Swap") {
                selectTokenToSendViaSwap(swapTokenName = swapTokenName, networkName = swapTokenName, networkType = main)
            }
            step("Type '$inputAmount' in text field") {
                onSendScreen { amountInputTextField.performTextInput(inputAmount) }
            }
            step("Click on 'Next' button") {
                flakySafely(WAIT_UNTIL_TIMEOUT_LONG) {
                    onSendScreen {
                        nextButton.assertIsEnabled()
                        nextButton.performClick()
                    }
                }
            }
            step("Type recipient address") {
                onSendAddressScreen { addressTextField.performTextReplacement(ETHEREUM_RECIPIENT_ADDRESS) }
            }
            step("Open 'Send confirm' screen via 'Next' button") {
                flakySafely(WAIT_UNTIL_TIMEOUT_LONG) {
                    openSendConfirmScreenViaNextButton()
                }
            }
            step("Assert 'Best rate' badge is displayed") {
                onSendConfirmScreen { bestRateBadge.assertIsDisplayed() }
            }
            step("Open 'Send via swap success' screen") {
                flakySafely(WAIT_UNTIL_TIMEOUT_LONG) {
                    openSendSuccessScreenViaLongClickOnSendButton()
                }
            }
            step("Check 'Send via swap' screen") {
                checkSendViaSwapSuccessScreen()
            }
            step("Click on 'Explore' button") {
                onSendSuccessScreen { exploreButton.performClick() }
            }
            step("Assert Chrome Browser is opened") {
                ThirdPartyAppPageObject { assertChromeIsOpened() }
            }
            step("Press 'Back' button to close 'Chrome' browser") {
                device.uiDevice.pressBack()
            }
            step("Click on 'Close' button") {
                onSendSuccessScreen { closeButton.performClick() }
            }
            // The history only re-reads on a refresh, so pull it until the swap row lands.
            step("Assert '$swapHistoryTitle' transaction is displayed in the history") {
                awaitAssert(timeoutMillis = WAIT_UNTIL_TIMEOUT_LONG) {
                    pullToRefreshTokenDetails()
                    onTxHistoryScreen { transactionItem(swapHistoryTitle).assertIsDisplayed() }
                }
            }
        }
    }

    @AllureId("4017")
    @DisplayName("Send via Swap: send same token in different network")
    @Test
    fun sendSameTokenInDifferentNetworkTest() {
        val tokenName = "Tether"
        val swapTokenName = "Tether"
        val networkName = "Polygon"
        val inputAmount = "0.001"
        val ethCallScenarioName = "eth_call_api"
        val ethCallScenarioState = "Started"
        val hotWalletScenarioState = "USDTHotWalletSvS"
        val ethNetworkBalanceScenarioName = "eth_network_balance"
        val ethNetworkBalanceScenarioState = "Started"
        val swapHistoryTitle = getResourceString(R.string.common_swapping)

        setupHooks().run {

            step("Set WireMock scenario: '$USER_TOKENS_API_SCENARIO' to state: '$hotWalletScenarioState'") {
                setWireMockScenarioState(scenarioName = USER_TOKENS_API_SCENARIO, state = hotWalletScenarioState)
            }
            step("Set WireMock scenario: '$QUOTES_API_SCENARIO' to state: '$hotWalletScenarioState'") {
                setWireMockScenarioState(scenarioName = QUOTES_API_SCENARIO, state = hotWalletScenarioState)
            }
            step("Set WireMock scenario: '$ethCallScenarioName' to state: '$ethCallScenarioState'") {
                setWireMockScenarioState(scenarioName = ethCallScenarioName, state = ethCallScenarioState)
            }
            step("Set WireMock scenario: '$ethNetworkBalanceScenarioName' to state: '$ethNetworkBalanceScenarioState'") {
                setWireMockScenarioState(scenarioName = ethNetworkBalanceScenarioName, state = ethNetworkBalanceScenarioState)
            }

            step("Open 'Main Screen' with existing hot wallet") {
                openMainScreenWithExistingHotWallet(SVS_SEED_PHRASE_12)
            }
            step("Click on token with name: '$tokenName'") {
                openTokenDetailsFromTokenList(tokenName)
            }
            step("Select token to Send via Swap") {
                selectTokenToSendViaSwap(swapTokenName = swapTokenName, networkName = networkName)
            }
            step("Type '$inputAmount' in text field") {
                onSendScreen { amountInputTextField.performTextInput(inputAmount) }
            }
            step("Click on 'Next' button") {
                flakySafely(WAIT_UNTIL_TIMEOUT_LONG) {
                    onSendScreen {
                        nextButton.assertIsEnabled()
                        nextButton.performClick()
                    }
                }
            }
            step("Type recipient address") {
                onSendAddressScreen { addressTextField.performTextReplacement(POLYGON_RECIPIENT_ADDRESS) }
            }
            step("Open 'Send confirm' screen via 'Next' button") {
                flakySafely(WAIT_UNTIL_TIMEOUT_LONG) {
                    openSendConfirmScreenViaNextButton()
                }
            }
            step("Assert 'Best rate' badge is displayed") {
                onSendConfirmScreen { bestRateBadge.assertIsDisplayed() }
            }
            step("Open 'Send via swap success' screen") {
                flakySafely(WAIT_UNTIL_TIMEOUT_LONG) {
                    openSendSuccessScreenViaLongClickOnSendButton()
                }
            }
            step("Check 'Send via swap' screen") {
                checkSendViaSwapSuccessScreen()
            }
            step("Click on 'Close' button") {
                onSendSuccessScreen { closeButton.performClick() }
            }
            // The history only re-reads on a refresh, so pull it until the swap row lands.
            step("Assert '$swapHistoryTitle' transaction is displayed in the history") {
                awaitAssert(timeoutMillis = WAIT_UNTIL_TIMEOUT_LONG) {
                    pullToRefreshTokenDetails()
                    onTxHistoryScreen { transactionItem(swapHistoryTitle).assertIsDisplayed() }
                }
            }
        }
    }

    @AllureId("4545")
    @DisplayName("Send via Swap: successful send of a token to a network with memo/tag")
    @Test
    fun sendViaSwapTokenWithTagTest() {
        val tokenName = "Bitcoin"
        val swapTokenName = "XRP"
        val networkName = "XRP Ledger"
        val inputAmount = "0.001"
        val recipientAddress = XRP_ACTIVATED_RECIPIENT_ADDRESS
        val memo = "45454545"
        val exchangeDataPath = "/v[12]/exchange-data"
        val memoQueryParam = "toExtraId"
        val hotWalletScenarioState = "HotWalletSvS"
        val quotesScenarioState = "Ripple"
        val bitcoinBalanceScenarioName = "bitcoin_utxo"
        val bitcoinBalanceScenarioState = "BalanceHotWalletSvS"
        val assetsScenarioName = "express_api_assets"
        val assetsScenarioState = "BitcoinExchangeEnabledWithXRP"
        val coinsScenarioName = "coins_api"
        val coinsScenarioState = "WithXRP"
        val providersScenarioName = "networks_providers"
        val providersScenarioState = "HotWalletSvS"

        setupHooks(
            additionalBeforeAppLaunchSection = {
                setWireMockScenarioState(scenarioName = providersScenarioName, state = providersScenarioState)
            }
        ).run {

            step("Set WireMock scenario: '$USER_TOKENS_API_SCENARIO' to state: '$hotWalletScenarioState'") {
                setWireMockScenarioState(scenarioName = USER_TOKENS_API_SCENARIO, state = hotWalletScenarioState)
            }
            step("Set WireMock scenario: '$QUOTES_API_SCENARIO' to state: '$quotesScenarioState'") {
                setWireMockScenarioState(scenarioName = QUOTES_API_SCENARIO, state = quotesScenarioState)
            }
            step("Set WireMock scenario: '$bitcoinBalanceScenarioName' to state: '$bitcoinBalanceScenarioState'") {
                setWireMockScenarioState(scenarioName = bitcoinBalanceScenarioName, state = bitcoinBalanceScenarioState)
            }
            step("Set WireMock scenario: '$assetsScenarioName' to state: '$assetsScenarioState'") {
                setWireMockScenarioState(scenarioName = assetsScenarioName, state = assetsScenarioState)
            }
            step("Set WireMock scenario: '$coinsScenarioName' to state: '$coinsScenarioState'") {
                setWireMockScenarioState(scenarioName = coinsScenarioName, state = coinsScenarioState)
            }

            step("Open 'Main Screen' with existing hot wallet") {
                openMainScreenWithExistingHotWallet(SVS_SEED_PHRASE_12)
            }
            step("Click on token with name: '$tokenName'") {
                openTokenDetailsFromTokenList(tokenName)
            }
            step("Click on 'Transfer' button") {
                onTokenDetailsScreen { transferButton.clickWithAssertion() }
            }
            step("Click on 'Send' button in bottom sheet") {
                onTransferBottomSheet { sendButton.clickWithAssertion() }
            }
            step("Click on 'Swap to another token' button") {
                onSendScreen { swapToAnotherTokenButton.performClick() }
            }
            step("Type '$swapTokenName' in search text field") {
                onSendViaSwapScreen {
                    searchField.performClick()
                    searchField.performTextInput(swapTokenName)
                }
            }
            step("Click on token: '$swapTokenName'") {
                onSendViaSwapScreen { tokenItem(swapTokenName).performClick() }
            }
            step("Click on '$networkName' network") {
                onChooseNetworkBottomSheet { networkItem(networkName).performClick() }
            }
            step("Type '$inputAmount' in text field") {
                onSendScreen { amountInputTextField.performTextInput(inputAmount) }
            }
            step("Click on 'Next' button") {
                flakySafely(WAIT_UNTIL_TIMEOUT_LONG) {
                    onSendScreen {
                        nextButton.assertIsEnabled()
                        nextButton.performClick()
                    }
                }
            }
            step("Assert 'Destination Tag' field is displayed") {
                onSendAddressScreen {
                    flakySafely(WAIT_UNTIL_TIMEOUT_LONG) { destinationTagTextField.assertIsDisplayed() }
                }
            }
            step("Type recipient address") {
                onSendAddressScreen { addressTextField.performTextReplacement(recipientAddress) }
            }
            step("Type '$memo' in 'Destination Tag' field") {
                onSendAddressScreen { destinationTagTextField.performTextReplacement(memo) }
            }
            step("Assert 'Destination Tag' field value is '$memo'") {
                onSendAddressScreen { destinationTagTextField.assertTextContains(memo) }
            }
            step("Open 'Send confirm' screen via 'Next' button") {
                flakySafely(WAIT_UNTIL_TIMEOUT_LONG) {
                    openSendConfirmScreenViaNextButton()
                }
            }
            step("Assert recipient address '$recipientAddress' is displayed on 'Send confirm' screen") {
                onSendConfirmScreen {
                    flakySafely(WAIT_UNTIL_TIMEOUT_LONG) { recipientAddress(recipientAddress).assertIsDisplayed() }
                }
            }
            step("Assert recipient memo on 'Send confirm' screen contains '$memo'") {
                onSendConfirmScreen { recipientMemo.assertTextContains(memo, substring = true) }
            }
            val exchangeDataWithMemoBefore = getWireMockRequestCountByQueryParam(
                method = "GET",
                urlPath = exchangeDataPath,
                queryParam = memoQueryParam,
                queryValue = memo,
            )
            step("Open 'Send via swap success' screen") {
                flakySafely(WAIT_UNTIL_TIMEOUT_LONG) {
                    openSendSuccessScreenViaLongClickOnSendButton()
                }
            }
            step("Check 'Send via swap' screen") {
                checkSendViaSwapSuccessScreen()
            }
            step("Assert exchange was requested with memo '$memo'") {
                val exchangeDataWithMemoAfter = getWireMockRequestCountByQueryParam(
                    method = "GET",
                    urlPath = exchangeDataPath,
                    queryParam = memoQueryParam,
                    queryValue = memo,
                )
                assertTrue(
                    "No '$exchangeDataPath' request with $memoQueryParam=$memo was sent",
                    exchangeDataWithMemoAfter > exchangeDataWithMemoBefore,
                )
            }
        }
    }

    @AllureId("9924")
    @DisplayName("Send via Swap: editing the memo persists the latest value")
    @Test
    fun sendViaSwapMemoEditPersistsLatestValueTest() {
        val tokenName = "Bitcoin"
        val swapTokenName = "XRP"
        val networkName = "XRP Ledger"
        val inputAmount = "0.001"
        val recipientAddress = XRP_ACTIVATED_RECIPIENT_ADDRESS
        val memoFirst = "11111111"
        val memoSecond = "22222222"
        val hotWalletScenarioState = "HotWalletSvS"
        val quotesScenarioState = "Ripple"
        val bitcoinBalanceScenarioName = "bitcoin_utxo"
        val bitcoinBalanceScenarioState = "BalanceHotWalletSvS"
        val assetsScenarioName = "express_api_assets"
        val assetsScenarioState = "BitcoinExchangeEnabledWithXRP"
        val coinsScenarioName = "coins_api"
        val coinsScenarioState = "WithXRP"
        val providersScenarioName = "networks_providers"
        val providersScenarioState = "HotWalletSvS"

        setupHooks().run {

            step("Set WireMock scenario: '$USER_TOKENS_API_SCENARIO' to state: '$hotWalletScenarioState'") {
                setWireMockScenarioState(scenarioName = USER_TOKENS_API_SCENARIO, state = hotWalletScenarioState)
            }
            step("Set WireMock scenario: '$QUOTES_API_SCENARIO' to state: '$quotesScenarioState'") {
                setWireMockScenarioState(scenarioName = QUOTES_API_SCENARIO, state = quotesScenarioState)
            }
            step("Set WireMock scenario: '$bitcoinBalanceScenarioName' to state: '$bitcoinBalanceScenarioState'") {
                setWireMockScenarioState(scenarioName = bitcoinBalanceScenarioName, state = bitcoinBalanceScenarioState)
            }
            step("Set WireMock scenario: '$assetsScenarioName' to state: '$assetsScenarioState'") {
                setWireMockScenarioState(scenarioName = assetsScenarioName, state = assetsScenarioState)
            }
            step("Set WireMock scenario: '$coinsScenarioName' to state: '$coinsScenarioState'") {
                setWireMockScenarioState(scenarioName = coinsScenarioName, state = coinsScenarioState)
            }
            step("Set WireMock scenario: '$providersScenarioName' to state: '$providersScenarioState'") {
                setWireMockScenarioState(scenarioName = providersScenarioName, state = providersScenarioState)
            }

            step("Open 'Main Screen' with existing hot wallet") {
                openMainScreenWithExistingHotWallet(SVS_SEED_PHRASE_12)
            }
            step("Click on token with name: '$tokenName'") {
                openTokenDetailsFromTokenList(tokenName)
            }
            step("Click on 'Transfer' button") {
                onTokenDetailsScreen { transferButton.clickWithAssertion() }
            }
            step("Click on 'Send' button in bottom sheet") {
                onTransferBottomSheet { sendButton.clickWithAssertion() }
            }
            step("Click on 'Swap to another token' button") {
                onSendScreen { swapToAnotherTokenButton.performClick() }
            }
            step("Type '$swapTokenName' in search text field") {
                onSendViaSwapScreen {
                    searchField.performClick()
                    searchField.performTextInput(swapTokenName)
                }
            }
            step("Click on token: '$swapTokenName'") {
                onSendViaSwapScreen { tokenItem(swapTokenName).performClick() }
            }
            step("Click on '$networkName' network") {
                onChooseNetworkBottomSheet { networkItem(networkName).performClick() }
            }
            step("Type '$inputAmount' in text field") {
                onSendScreen { amountInputTextField.performTextInput(inputAmount) }
            }
            step("Click on 'Next' button") {
                flakySafely(WAIT_UNTIL_TIMEOUT_LONG) {
                    onSendScreen {
                        nextButton.assertIsEnabled()
                        nextButton.performClick()
                    }
                }
            }
            step("Type recipient address") {
                onSendAddressScreen { addressTextField.performTextReplacement(recipientAddress) }
            }
            step("Type '$memoFirst' in 'Destination Tag' field") {
                flakySafely(WAIT_UNTIL_TIMEOUT_LONG) {
                    onSendAddressScreen { destinationTagTextField.performTextReplacement(memoFirst) }
                }
            }
            step("Assert 'Destination Tag' field value is '$memoFirst'") {
                onSendAddressScreen { destinationTagTextField.assertTextContains(memoFirst) }
            }
            step("Open 'Send confirm' screen via 'Next' button") {
                flakySafely(WAIT_UNTIL_TIMEOUT_LONG) {
                    openSendConfirmScreenViaNextButton()
                }
            }
            step("Assert recipient memo on 'Send confirm' screen contains '$memoFirst'") {
                flakySafely(WAIT_UNTIL_TIMEOUT_LONG) {
                    onSendConfirmScreen { recipientMemo.assertTextContains(memoFirst, substring = true) }
                }
            }

            // Edit-mode re-entry from Confirm uses the 'Continue' button, not 'Next'.
            step("Click on recipient block to edit memo") {
                onSendConfirmScreen { recipientBlock.performClick() }
            }
            step("Replace 'Destination Tag' field value with '$memoSecond'") {
                flakySafely(WAIT_UNTIL_TIMEOUT_LONG) {
                    onSendAddressScreen { destinationTagTextField.performTextReplacement(memoSecond) }
                }
            }
            step("Assert 'Destination Tag' field value is '$memoSecond'") {
                onSendAddressScreen { destinationTagTextField.assertTextContains(memoSecond) }
            }
            step("Return to 'Send confirm' screen via 'Continue' button") {
                flakySafely(WAIT_UNTIL_TIMEOUT_LONG) {
                    openSendConfirmScreenViaContinueButton()
                }
            }
            step("Assert recipient memo on 'Send confirm' screen contains '$memoSecond'") {
                flakySafely(WAIT_UNTIL_TIMEOUT_LONG) {
                    onSendConfirmScreen { recipientMemo.assertTextContains(memoSecond, substring = true) }
                }
            }

            step("Click on recipient block to edit memo") {
                onSendConfirmScreen { recipientBlock.performClick() }
            }
            step("Replace 'Destination Tag' field value back with '$memoFirst'") {
                flakySafely(WAIT_UNTIL_TIMEOUT_LONG) {
                    onSendAddressScreen { destinationTagTextField.performTextReplacement(memoFirst) }
                }
            }
            step("Assert 'Destination Tag' field value is '$memoFirst'") {
                onSendAddressScreen { destinationTagTextField.assertTextContains(memoFirst) }
            }
            step("Return to 'Send confirm' screen via 'Continue' button") {
                flakySafely(WAIT_UNTIL_TIMEOUT_LONG) {
                    openSendConfirmScreenViaContinueButton()
                }
            }
            step("Assert recipient memo on 'Send confirm' screen contains '$memoFirst'") {
                flakySafely(WAIT_UNTIL_TIMEOUT_LONG) {
                    onSendConfirmScreen { recipientMemo.assertTextContains(memoFirst, substring = true) }
                }
            }
        }
    }

    @AllureId("3972")
    @DisplayName("Send via Swap: single-currency card has no 'Convert' button in Send")
    @Test
    fun singleCurrencyCardNoConvertButtonInSendTest() {
        val cardType = ProductType.Note
        val tokenTitle = "Dogecoin"

        setupHooks().run {
            step("Open 'Main Screen' on '${cardType.name}' card") {
                openMainScreen(cardType)
            }
            step("Assert 'Add funds' button is displayed") {
                onMainScreen { addFundsButton.assertIsDisplayed() }
            }
            step("Assert 'Transfer' button is displayed") {
                onMainScreen { transferButton.assertIsDisplayed() }
            }
            step("Assert 'Swap' button is not displayed") {
                onMainScreen { swapButton.assertIsNotDisplayed() }
            }
            step("Click on 'Transfer' button") {
                onMainScreen { transferButton.performClick() }
            }
            step("Click on token: '$tokenTitle'") {
                onChooseTokenBottomSheet { tokenWithTitle(tokenTitle).clickWithAssertion() }
            }
            step("Click on 'Send' button in bottom sheet") {
                onTransferBottomSheet { sendButton.clickWithAssertion() }
            }
            step("Assert amount input text field is displayed") {
                flakySafely { onSendScreen { amountInputTextField.assertIsDisplayed() } }
            }
            step("Assert 'Swap to another token' button is not displayed") {
                onSendScreen { swapToAnotherTokenButton.assertDoesNotExist() }
            }
        }
    }

    @AllureId("10196")
    @DisplayName("Send via Swap: memo-restricted network is not selectable as a receive token")
    @Test
    fun memoRestrictedNetworkNotSelectableAsReceiveTokenTest() {
        val tokenName = "Bitcoin"
        val algorand = "Algorand"
        val bitcoinBalanceScenarioName = "bitcoin_utxo"
        val bitcoinBalanceScenarioState = "Balance"
        val assetsScenarioName = "express_api_assets"
        val assetsScenarioState = "BitcoinExchangeEnabled"
        val userTokensScenarioState = "Wallet2"
        val coinsScenarioName = "coins_api"
        val coinsScenarioState = "WithAlgorand"
        val warningTitle = getResourceString(R.string.express_swap_not_supported_title, algorand)
        val warningMessage = getResourceString(R.string.express_swap_not_supported_text)

        setupHooks().run {

            step("Set WireMock scenario: '$bitcoinBalanceScenarioName' to state: '$bitcoinBalanceScenarioState'") {
                setWireMockScenarioState(scenarioName = bitcoinBalanceScenarioName, state = bitcoinBalanceScenarioState)
            }
            step("Set WireMock scenario: '$assetsScenarioName' to state: '$assetsScenarioState'") {
                setWireMockScenarioState(scenarioName = assetsScenarioName, state = assetsScenarioState)
            }
            step("Set WireMock scenario: '$USER_TOKENS_API_SCENARIO' to state: '$userTokensScenarioState'") {
                setWireMockScenarioState(scenarioName = USER_TOKENS_API_SCENARIO, state = userTokensScenarioState)
            }
            step("Set WireMock scenario: '$coinsScenarioName' to state: '$coinsScenarioState'") {
                setWireMockScenarioState(scenarioName = coinsScenarioName, state = coinsScenarioState)
            }
            step("Open 'Send' screen") {
                openSendScreen(tokenName, mockContent = Wallet2WithDerivationsMockContent)
            }
            step("Click on 'Swap to another token' button") {
                onSendScreen { swapToAnotherTokenButton.performClick() }
            }
            step("Type '$algorand' in search text field") {
                onSendViaSwapScreen {
                    searchField.performClick()
                    searchField.performTextInput(algorand)
                }
            }
            step("Click on token: '$algorand'") {
                onSendViaSwapScreen { tokenItem(algorand).performClick() }
            }
            step("Assert warning bottom sheet icon is displayed") {
                flakySafely(WAIT_UNTIL_TIMEOUT) { onWarningBottomSheet { icon.assertIsDisplayed() } }
            }
            step("Assert warning bottom sheet title is displayed") {
                flakySafely(WAIT_UNTIL_TIMEOUT) { onWarningBottomSheet { title(warningTitle).assertIsDisplayed() } }
            }
            step("Assert warning bottom sheet message is displayed") {
                flakySafely(WAIT_UNTIL_TIMEOUT) { onWarningBottomSheet { message(warningMessage).assertIsDisplayed() } }
            }
            step("Click on 'Ok, Got it!' button") {
                onWarningBottomSheet { okGotItButton.performClick() }
            }
            step("Assert 'Swap to another token' screen is displayed") {
                onSendViaSwapScreen { tokenItem(algorand).assertIsDisplayed() }
            }
        }
    }

    @AllureId("10347")
    @DisplayName("Send via Swap: 'Liquidity impact' banner is displayed")
    @Test
    fun sendViaSwapLiquidityImpactWarningTest() {
        val tokenName = "Bitcoin"
        val swapTokenName = "Ethereum"
        val main = "MAIN"
        val inputAmount = "0.001"
        val bitcoinBalanceScenarioName = "bitcoin_utxo"
        val bitcoinBalanceScenarioState = "Balance"
        val assetsScenarioName = "express_api_assets"
        val assetsScenarioState = "BitcoinExchangeEnabled"
        val userTokensScenarioState = "Wallet2"
        // swap-v2 raises the "High price impact" banner already at the MEDIUM threshold — hence the Medium mock.
        val quotesScenarioState = "MediumPriceImpact"
        val bannerTitle = getResourceString(R.string.swapping_liquidity_impact_title)
        val dialogTitle = getResourceString(R.string.swapping_alert_title)

        setupHooks().run {

            step("Set WireMock scenario: '$bitcoinBalanceScenarioName' to state: '$bitcoinBalanceScenarioState'") {
                setWireMockScenarioState(scenarioName = bitcoinBalanceScenarioName, state = bitcoinBalanceScenarioState)
            }
            step("Set WireMock scenario: '$assetsScenarioName' to state: '$assetsScenarioState'") {
                setWireMockScenarioState(scenarioName = assetsScenarioName, state = assetsScenarioState)
            }
            step("Set WireMock scenario: '$USER_TOKENS_API_SCENARIO' to state: '$userTokensScenarioState'") {
                setWireMockScenarioState(scenarioName = USER_TOKENS_API_SCENARIO, state = userTokensScenarioState)
            }
            step("Set WireMock scenario: '$QUOTES_API_SCENARIO' to state: '$quotesScenarioState'") {
                setWireMockScenarioState(scenarioName = QUOTES_API_SCENARIO, state = quotesScenarioState)
            }

            step("Open 'Send' screen") {
                openSendScreen(tokenName, mockContent = Wallet2WithDerivationsMockContent)
            }
            step("Type '$inputAmount' in text field") {
                onSendScreen { amountInputTextField.performTextInput(inputAmount) }
            }
            step("Click on 'Swap to another token' button") {
                onSendScreen { swapToAnotherTokenButton.performClick() }
            }
            step("Click on token: '$swapTokenName'") {
                flakySafely(WAIT_UNTIL_TIMEOUT_LONG) {
                    onSendViaSwapScreen { tokenItem(swapTokenName).performClick() }
                }
            }
            step("Click on '$swapTokenName $main' network") {
                flakySafely(WAIT_UNTIL_TIMEOUT_LONG) {
                    onChooseNetworkBottomSheet { networkItem(swapTokenName, main).performClick() }
                }
            }
            step("Click on 'Next' button") {
                flakySafely(WAIT_UNTIL_TIMEOUT_LONG) {
                    onSendScreen {
                        nextButton.assertIsEnabled()
                        nextButton.performClick()
                    }
                }
            }
            step("Type recipient address") {
                onSendAddressScreen { addressTextField.performTextReplacement(ETHEREUM_RECIPIENT_ADDRESS) }
            }
            step("Open 'Send confirm' screen via 'Next' button") {
                flakySafely(WAIT_UNTIL_TIMEOUT_LONG) {
                    openSendConfirmScreenViaNextButton()
                }
            }
            step("Assert price impact percentile is displayed") {
                flakySafely(WAIT_UNTIL_TIMEOUT_LONG) {
                    onSendConfirmScreen { priceImpactPercent.assertIsDisplayed() }
                }
            }
            step("Assert price impact information icon is displayed") {
                onSendConfirmScreen { priceImpactInfoIcon.assertIsDisplayed() }
            }
            step("Assert 'Liquidity impact' warning banner is displayed") {
                onSendConfirmScreen { warningTitle(bannerTitle).assertIsDisplayed() }
            }
            step("Click on price impact information icon") {
                onSendConfirmScreen { priceImpactInfoIcon.performClick() }
            }
            step("Assert information dialog title is displayed") {
                onDialog { title.assertTextEquals(dialogTitle) }
            }
        }
    }

    @AllureId("10388")
    @DisplayName("Send via Swap: 'Liquidity exceeded' banner is displayed")
    @Test
    fun sendViaSwapLiquidityExceededWarningTest() {
        val tokenName = "Bitcoin"
        val swapTokenName = "Ethereum"
        val main = "MAIN"
        val inputAmount = "0.001"
        val bitcoinBalanceScenarioName = "bitcoin_utxo"
        val bitcoinBalanceScenarioState = "Balance"
        val assetsScenarioName = "express_api_assets"
        val assetsScenarioState = "BitcoinExchangeEnabled"
        val userTokensScenarioState = "Wallet2"
        val quotesScenarioState = "HighPriceImpact"
        val bannerMessage = getResourceString(R.string.swapping_liquidity_exceeded_text)
        val dialogTitle = getResourceString(R.string.swapping_alert_title)

        setupHooks().run {

            step("Set WireMock scenario: '$bitcoinBalanceScenarioName' to state: '$bitcoinBalanceScenarioState'") {
                setWireMockScenarioState(scenarioName = bitcoinBalanceScenarioName, state = bitcoinBalanceScenarioState)
            }
            step("Set WireMock scenario: '$assetsScenarioName' to state: '$assetsScenarioState'") {
                setWireMockScenarioState(scenarioName = assetsScenarioName, state = assetsScenarioState)
            }
            step("Set WireMock scenario: '$USER_TOKENS_API_SCENARIO' to state: '$userTokensScenarioState'") {
                setWireMockScenarioState(scenarioName = USER_TOKENS_API_SCENARIO, state = userTokensScenarioState)
            }
            step("Set WireMock scenario: '$QUOTES_API_SCENARIO' to state: '$quotesScenarioState'") {
                setWireMockScenarioState(scenarioName = QUOTES_API_SCENARIO, state = quotesScenarioState)
            }

            step("Open 'Send' screen") {
                openSendScreen(tokenName, mockContent = Wallet2WithDerivationsMockContent)
            }
            step("Type '$inputAmount' in text field") {
                onSendScreen { amountInputTextField.performTextInput(inputAmount) }
            }
            step("Click on 'Swap to another token' button") {
                onSendScreen { swapToAnotherTokenButton.performClick() }
            }
            step("Click on token: '$swapTokenName'") {
                flakySafely(WAIT_UNTIL_TIMEOUT_LONG) {
                    onSendViaSwapScreen { tokenItem(swapTokenName).performClick() }
                }
            }
            step("Click on '$swapTokenName $main' network") {
                flakySafely(WAIT_UNTIL_TIMEOUT_LONG) {
                    onChooseNetworkBottomSheet { networkItem(swapTokenName, main).performClick() }
                }
            }
            step("Click on 'Next' button") {
                flakySafely(WAIT_UNTIL_TIMEOUT_LONG) {
                    onSendScreen {
                        nextButton.assertIsEnabled()
                        nextButton.performClick()
                    }
                }
            }
            step("Type recipient address") {
                onSendAddressScreen { addressTextField.performTextReplacement(ETHEREUM_RECIPIENT_ADDRESS) }
            }
            step("Open 'Send confirm' screen via 'Next' button") {
                flakySafely(WAIT_UNTIL_TIMEOUT_LONG) {
                    openSendConfirmScreenViaNextButton()
                }
            }
            step("Assert price impact percentile is displayed") {
                flakySafely(WAIT_UNTIL_TIMEOUT_LONG) {
                    onSendConfirmScreen { priceImpactPercent.assertIsDisplayed() }
                }
            }
            step("Assert price impact information icon is displayed") {
                onSendConfirmScreen { priceImpactInfoIcon.assertIsDisplayed() }
            }
            step("Assert 'Liquidity exceeded' warning banner is displayed") {
                onSendConfirmScreen { sendWarningMessage(bannerMessage).assertIsDisplayed() }
            }
            step("Click on price impact information icon") {
                onSendConfirmScreen { priceImpactInfoIcon.performClick() }
            }
            step("Assert information dialog title is displayed") {
                onDialog { title.assertTextEquals(dialogTitle) }
            }
        }
    }
}