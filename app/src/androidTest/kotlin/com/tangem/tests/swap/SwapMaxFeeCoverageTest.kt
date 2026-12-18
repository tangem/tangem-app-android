package com.tangem.tests.swap

import com.tangem.common.BaseTestCase
import com.tangem.common.constants.TestConstants.PROVIDERS_API_SCENARIO
import com.tangem.common.constants.TestConstants.QUOTES_API_SCENARIO
import com.tangem.common.constants.TestConstants.SVS_SEED_PHRASE_12
import com.tangem.common.constants.TestConstants.USER_TOKENS_API_SCENARIO
import com.tangem.common.constants.TestConstants.WAIT_UNTIL_TIMEOUT_LONG
import com.tangem.common.extensions.clickWithAssertion
import com.tangem.common.utils.setWireMockScenarioState
import com.tangem.core.res.R as CoreResR
import com.tangem.scenarios.awaitExpressDataRequest
import com.tangem.scenarios.awaitExpressQuoteRequests
import com.tangem.scenarios.clickSwapMaxAmountButton
import com.tangem.scenarios.countExpressQuoteRequests
import com.tangem.scenarios.confirmSwapByHolding
import com.tangem.scenarios.countTronGaslessSubmits
import com.tangem.scenarios.countTronGaslessSwapEstimates
import com.tangem.scenarios.findTronGaslessApproveAmounts
import com.tangem.scenarios.holdToApprove
import com.tangem.scenarios.openSwapAmountScreen
import com.tangem.scenarios.switchFeeTokenAndApply
import com.tangem.screens.onChooseProviderBottomSheet
import com.tangem.screens.onGiveApprovalBottomSheet
import com.tangem.screens.onSwapSuccessScreen
import com.tangem.screens.onSwapTokenScreen
import dagger.hilt.android.testing.HiltAndroidTest
import io.github.kakaocup.kakao.common.utilities.getResourceString
import io.qameta.allure.kotlin.AllureId
import io.qameta.allure.kotlin.junit4.DisplayName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger

@HiltAndroidTest
class SwapMaxFeeCoverageTest : BaseTestCase() {

    override val featureToggleOverrides = mapOf("AND_20016_SWAP_MAX_FEE_COVERAGE_ENABLED" to true)

    private val tokenName = "Tether"
    private val receiveTokenName = "USDC"
    private val feeCurrencySymbol = "USDT"
    private val nativeFeeTokenName = "Tron"
    private val nativeFeeSymbol = "TRX"
    private val dexProviderName = "LI.FI"
    private val dexProviderId = "li-fi"
    private val transferProviderName = "MoonPay Trade"
    private val transferProviderId = "moonpay-trade"
    private val fullBalanceAmount = "100000000"
    private val fullBalanceText = "100"
    private val dexCutAmount = "97000000"
    private val transferCutAmount = "98500000"
    private val transferReceiveAmount = "93.5"
    private val feeCoverageTitle = getResourceString(CoreResR.string.send_network_fee_warning_title)

    private val userTokensState = "TronUSDTHotWallet"
    private val quotesState = "PolygonUSDC"
    private val assetsScenarioName = "express_api_assets"
    private val assetsState = "TronUSDTExchangeEnabled"
    private val expressProvidersScenarioName = "express_api_providers"
    private val expressProvidersState = "TronUSDTSwap"
    private val networksProvidersState = "TronUSDTSwap"

    @AllureId("16181")
    @DisplayName("Swap Max: a plain transfer provider cuts the amount by the fee, a DEX by the fee plus 20%")
    @Test
    fun maxCutDiffersBetweenTransferAndDexProvidersTest() {
        setupHooks(
            additionalBeforeAppLaunchSection = {
                setWireMockScenarioState(scenarioName = PROVIDERS_API_SCENARIO, state = networksProvidersState)
            },
        ).run {
            step("Set WireMock scenario '$USER_TOKENS_API_SCENARIO' to '$userTokensState'") {
                setWireMockScenarioState(scenarioName = USER_TOKENS_API_SCENARIO, state = userTokensState)
            }
            step("Set WireMock scenario '$QUOTES_API_SCENARIO' to '$quotesState'") {
                setWireMockScenarioState(scenarioName = QUOTES_API_SCENARIO, state = quotesState)
            }
            step("Set WireMock scenario '$assetsScenarioName' to '$assetsState'") {
                setWireMockScenarioState(scenarioName = assetsScenarioName, state = assetsState)
            }
            step("Set WireMock scenario '$expressProvidersScenarioName' to '$expressProvidersState'") {
                setWireMockScenarioState(scenarioName = expressProvidersScenarioName, state = expressProvidersState)
            }

            step("Open the swap amount screen for '$tokenName' -> '$receiveTokenName' on an existing hot wallet") {
                openSwapAmountScreen(
                    fromTokenName = tokenName,
                    receiveTokenName = receiveTokenName,
                    amount = "1",
                    seedPhrase = SVS_SEED_PHRASE_12,
                )
            }
            step("Assert the network fee is paid in '$feeCurrencySymbol'") {
                onSwapTokenScreen {
                    flakySafely(WAIT_UNTIL_TIMEOUT_LONG) { feeBlockCurrency(feeCurrencySymbol).assertIsDisplayed() }
                }
            }
            step("Click on 'Max' button") {
                clickSwapMaxAmountButton()
            }
            step("Assert the amount field shows the full balance") {
                onSwapTokenScreen {
                    flakySafely(WAIT_UNTIL_TIMEOUT_LONG) { textInput.assertTextContains(fullBalanceText) }
                }
            }
            step("Assert the provider '$transferProviderName' is selected after 'Max'") {
                onSwapTokenScreen {
                    flakySafely(WAIT_UNTIL_TIMEOUT_LONG) { providerNameText.assertTextContains(transferProviderName) }
                }
            }
            step("Assert '$transferProviderName' is quoted for the balance minus the fee") {
                awaitExpressQuoteRequests(providerId = transferProviderId, fromAmount = transferCutAmount)
            }
            step("Assert the 'Network fee coverage' notification is displayed") {
                onSwapTokenScreen {
                    flakySafely(WAIT_UNTIL_TIMEOUT_LONG) { warningTitle(feeCoverageTitle).assertIsDisplayed() }
                }
            }
            step("Assert the received amount is calculated from the reduced amount") {
                onSwapTokenScreen {
                    flakySafely(WAIT_UNTIL_TIMEOUT_LONG) {
                        receiveAmount.assertTextContains(transferReceiveAmount, substring = true)
                    }
                }
            }

            step("Click on 'Providers' block") {
                onSwapTokenScreen { providersBlock.performClick() }
            }
            step("Click on provider '$dexProviderName'") {
                onChooseProviderBottomSheet {
                    flakySafely(WAIT_UNTIL_TIMEOUT_LONG) { providerItem(dexProviderName).clickWithAssertion() }
                }
            }
            step("Assert the provider '$dexProviderName' is selected") {
                onSwapTokenScreen {
                    flakySafely(WAIT_UNTIL_TIMEOUT_LONG) { providerNameText.assertTextContains(dexProviderName) }
                }
            }
            step("Assert '$dexProviderName' is quoted for the balance minus the fee and a fifth of it") {
                awaitExpressQuoteRequests(providerId = dexProviderId, fromAmount = dexCutAmount)
            }
            step("Assert the swap data of '$dexProviderName' is requested for the reduced amount") {
                awaitExpressDataRequest(providerId = dexProviderId, fromAmount = dexCutAmount)
            }
            step("Assert the 'Network fee coverage' notification is displayed for '$dexProviderName'") {
                onSwapTokenScreen {
                    flakySafely(WAIT_UNTIL_TIMEOUT_LONG) { warningTitle(feeCoverageTitle).assertIsDisplayed() }
                }
            }

            val transferQuotesBeforeSwitchBack = countExpressQuoteRequests(transferProviderId, transferCutAmount)
            step("Click on 'Providers' block") {
                onSwapTokenScreen { providersBlock.performClick() }
            }
            step("Click on provider '$transferProviderName'") {
                onChooseProviderBottomSheet {
                    flakySafely(WAIT_UNTIL_TIMEOUT_LONG) { providerItem(transferProviderName).clickWithAssertion() }
                }
            }
            step("Assert the provider '$transferProviderName' is selected") {
                onSwapTokenScreen {
                    flakySafely(WAIT_UNTIL_TIMEOUT_LONG) { providerNameText.assertTextContains(transferProviderName) }
                }
            }
            step("Assert '$transferProviderName' is quoted for the balance minus the fee again") {
                awaitExpressQuoteRequests(
                    providerId = transferProviderId,
                    fromAmount = transferCutAmount,
                    moreThan = transferQuotesBeforeSwitchBack,
                )
            }
            step("Assert the received amount is calculated from the reduced amount again") {
                onSwapTokenScreen {
                    flakySafely(WAIT_UNTIL_TIMEOUT_LONG) {
                        receiveAmount.assertTextContains(transferReceiveAmount, substring = true)
                    }
                }
            }
            step("Assert the 'Network fee coverage' notification is displayed for '$transferProviderName'") {
                onSwapTokenScreen {
                    flakySafely(WAIT_UNTIL_TIMEOUT_LONG) { warningTitle(feeCoverageTitle).assertIsDisplayed() }
                }
            }
        }
    }

    @AllureId("16183")
    @DisplayName("Swap Max: a DEX approve on Tron paid with USDT, then the swap on the reduced amount")
    @Test
    fun maxApproveAndSwapOnReducedAmountTest() {
        val allowanceScenarioName = "tron_usdt_allowance"
        val noAllowanceState = "NoAllowance"

        setupHooks(
            additionalBeforeAppLaunchSection = {
                setWireMockScenarioState(scenarioName = PROVIDERS_API_SCENARIO, state = networksProvidersState)
            },
        ).run {
            step("Set WireMock scenario '$USER_TOKENS_API_SCENARIO' to '$userTokensState'") {
                setWireMockScenarioState(scenarioName = USER_TOKENS_API_SCENARIO, state = userTokensState)
            }
            step("Set WireMock scenario '$QUOTES_API_SCENARIO' to '$quotesState'") {
                setWireMockScenarioState(scenarioName = QUOTES_API_SCENARIO, state = quotesState)
            }
            step("Set WireMock scenario '$assetsScenarioName' to '$assetsState'") {
                setWireMockScenarioState(scenarioName = assetsScenarioName, state = assetsState)
            }
            step("Set WireMock scenario '$expressProvidersScenarioName' to '$expressProvidersState'") {
                setWireMockScenarioState(scenarioName = expressProvidersScenarioName, state = expressProvidersState)
            }
            step("Set WireMock scenario '$allowanceScenarioName' to '$noAllowanceState'") {
                setWireMockScenarioState(scenarioName = allowanceScenarioName, state = noAllowanceState)
            }

            step("Open the swap amount screen for '$tokenName' -> '$receiveTokenName' on an existing hot wallet") {
                openSwapAmountScreen(
                    fromTokenName = tokenName,
                    receiveTokenName = receiveTokenName,
                    amount = "1",
                    seedPhrase = SVS_SEED_PHRASE_12,
                )
            }
            step("Assert the 'Give Permission' button is displayed before 'Max'") {
                onSwapTokenScreen {
                    flakySafely(WAIT_UNTIL_TIMEOUT_LONG) { givePermissionButton.assertIsDisplayed() }
                }
            }
            step("Click on 'Max' button") {
                clickSwapMaxAmountButton()
            }
            step("Assert the amount field shows the full balance") {
                onSwapTokenScreen {
                    flakySafely(WAIT_UNTIL_TIMEOUT_LONG) { textInput.assertTextContains(fullBalanceText) }
                }
            }
            step("Assert the 'Give Permission' button is displayed") {
                onSwapTokenScreen {
                    flakySafely(WAIT_UNTIL_TIMEOUT_LONG) { givePermissionButton.assertIsDisplayed() }
                }
            }
            step("Click on 'Give Permission' button") {
                onSwapTokenScreen { givePermissionButton.performClick() }
            }
            val submitsBeforeApprove = countTronGaslessSubmits()
            val approvesBeforeApprove = findTronGaslessApproveAmounts().size
            step("Hold the 'Approve' button") {
                holdToApprove()
            }
            step("Assert the approve was submitted") {
                awaitSuccess(timeoutMillis = WAIT_UNTIL_TIMEOUT_LONG) {
                    assertEquals(submitsBeforeApprove + 1, countTronGaslessSubmits())
                }
            }
            step("Assert the approve was signed for the full balance, since the swap fee is unknown before it") {
                val approvedAmounts = findTronGaslessApproveAmounts().drop(approvesBeforeApprove).distinct()
                assertEquals(listOf(BigInteger(fullBalanceAmount)), approvedAmounts)
            }
            step("Assert the approve sheet is closed") {
                awaitSuccess(timeoutMillis = WAIT_UNTIL_TIMEOUT_LONG) {
                    onGiveApprovalBottomSheet { approveButton.assertDoesNotExist() }
                }
            }
            step("Assert '$dexProviderName' is quoted for the balance minus the fee and a fifth of it") {
                awaitExpressQuoteRequests(providerId = dexProviderId, fromAmount = dexCutAmount)
            }
            step("Assert the 'Network fee coverage' notification is displayed") {
                onSwapTokenScreen {
                    flakySafely(WAIT_UNTIL_TIMEOUT_LONG) { warningTitle(feeCoverageTitle).assertIsDisplayed() }
                }
            }
            step("Assert the swap fee is estimated for the reduced amount") {
                awaitSuccess(timeoutMillis = WAIT_UNTIL_TIMEOUT_LONG) {
                    assertTrue(countTronGaslessSwapEstimates(dexCutAmount) > 0)
                }
            }
            step("Assert the 'Swap' button is displayed") {
                onSwapTokenScreen {
                    flakySafely(WAIT_UNTIL_TIMEOUT_LONG) { mainButtonWithAnyLabel.assertIsDisplayed() }
                }
            }
            step("Confirm the swap by holding the 'Swap' button and sign") {
                confirmSwapByHolding()
            }
            step("Assert the 'Swap in progress' screen is displayed") {
                awaitSuccess(timeoutMillis = WAIT_UNTIL_TIMEOUT_LONG) {
                    onSwapSuccessScreen { title.assertIsDisplayed() }
                }
            }
            step("Assert the approve and the swap were submitted") {
                awaitSuccess(timeoutMillis = WAIT_UNTIL_TIMEOUT_LONG) {
                    assertEquals(submitsBeforeApprove + 2, countTronGaslessSubmits())
                }
            }
        }
    }

    @AllureId("16182")
    @DisplayName("Swap Max: switching the fee token USDT -> TRX -> USDT resets the amount to the full balance and cuts it again")
    @Test
    fun maxAfterFeeTokenSwitchTest() {
        setupHooks(
            additionalBeforeAppLaunchSection = {
                setWireMockScenarioState(scenarioName = PROVIDERS_API_SCENARIO, state = networksProvidersState)
            },
        ).run {
            step("Set WireMock scenario '$USER_TOKENS_API_SCENARIO' to '$userTokensState'") {
                setWireMockScenarioState(scenarioName = USER_TOKENS_API_SCENARIO, state = userTokensState)
            }
            step("Set WireMock scenario '$QUOTES_API_SCENARIO' to '$quotesState'") {
                setWireMockScenarioState(scenarioName = QUOTES_API_SCENARIO, state = quotesState)
            }
            step("Set WireMock scenario '$assetsScenarioName' to '$assetsState'") {
                setWireMockScenarioState(scenarioName = assetsScenarioName, state = assetsState)
            }
            step("Set WireMock scenario '$expressProvidersScenarioName' to '$expressProvidersState'") {
                setWireMockScenarioState(scenarioName = expressProvidersScenarioName, state = expressProvidersState)
            }

            step("Open the swap amount screen for '$tokenName' -> '$receiveTokenName' on an existing hot wallet") {
                openSwapAmountScreen(
                    fromTokenName = tokenName,
                    receiveTokenName = receiveTokenName,
                    amount = "1",
                    seedPhrase = SVS_SEED_PHRASE_12,
                )
            }
            step("Assert the network fee is paid in '$feeCurrencySymbol'") {
                onSwapTokenScreen {
                    flakySafely(WAIT_UNTIL_TIMEOUT_LONG) { feeBlockCurrency(feeCurrencySymbol).assertIsDisplayed() }
                }
            }
            step("Click on 'Max' button") {
                clickSwapMaxAmountButton()
            }
            step("Click on 'Providers' block") {
                onSwapTokenScreen { providersBlock.performClick() }
            }
            step("Click on provider '$dexProviderName'") {
                onChooseProviderBottomSheet {
                    flakySafely(WAIT_UNTIL_TIMEOUT_LONG) { providerItem(dexProviderName).clickWithAssertion() }
                }
            }
            step("Assert '$dexProviderName' is quoted for the balance minus the fee and a fifth of it") {
                awaitExpressQuoteRequests(providerId = dexProviderId, fromAmount = dexCutAmount)
            }
            step("Assert the 'Network fee coverage' notification is displayed") {
                onSwapTokenScreen {
                    flakySafely(WAIT_UNTIL_TIMEOUT_LONG) { warningTitle(feeCoverageTitle).assertIsDisplayed() }
                }
            }
            step("Assert the provider '$dexProviderName' is selected") {
                onSwapTokenScreen {
                    flakySafely(WAIT_UNTIL_TIMEOUT_LONG) { providerNameText.assertTextContains(dexProviderName) }
                }
            }

            val fullQuotesBeforeCoinFee = countExpressQuoteRequests(dexProviderId, fullBalanceAmount)
            step("Pay the network fee with the coin '$nativeFeeTokenName'") {
                switchFeeTokenAndApply(currentFeeToken = tokenName, newFeeToken = nativeFeeTokenName)
            }
            step("Assert '$dexProviderName' is quoted for the full balance again") {
                awaitExpressQuoteRequests(
                    providerId = dexProviderId,
                    fromAmount = fullBalanceAmount,
                    moreThan = fullQuotesBeforeCoinFee,
                )
            }
            step("Assert the network fee is paid in '$nativeFeeSymbol'") {
                onSwapTokenScreen {
                    flakySafely(WAIT_UNTIL_TIMEOUT_LONG) { feeBlockCurrency(nativeFeeSymbol).assertIsDisplayed() }
                }
            }
            step("Assert the 'Network fee coverage' notification is not displayed") {
                onSwapTokenScreen {
                    flakySafely(WAIT_UNTIL_TIMEOUT_LONG) { warningTitle(feeCoverageTitle).assertIsNotDisplayed() }
                }
            }
            step("Assert the provider '$dexProviderName' is still selected") {
                onSwapTokenScreen {
                    flakySafely(WAIT_UNTIL_TIMEOUT_LONG) { providerNameText.assertTextContains(dexProviderName) }
                }
            }

            val cutQuotesBeforeStablecoinFee = countExpressQuoteRequests(dexProviderId, dexCutAmount)
            step("Pay the network fee with the stablecoin '$tokenName'") {
                switchFeeTokenAndApply(currentFeeToken = nativeFeeTokenName, newFeeToken = tokenName)
            }
            step("Assert '$dexProviderName' is quoted for the balance minus the fee and a fifth of it again") {
                awaitExpressQuoteRequests(
                    providerId = dexProviderId,
                    fromAmount = dexCutAmount,
                    moreThan = cutQuotesBeforeStablecoinFee,
                )
            }
            step("Assert the network fee is paid in '$feeCurrencySymbol'") {
                onSwapTokenScreen {
                    flakySafely(WAIT_UNTIL_TIMEOUT_LONG) { feeBlockCurrency(feeCurrencySymbol).assertIsDisplayed() }
                }
            }
            step("Assert the 'Network fee coverage' notification is displayed") {
                onSwapTokenScreen {
                    flakySafely(WAIT_UNTIL_TIMEOUT_LONG) { warningTitle(feeCoverageTitle).assertIsDisplayed() }
                }
            }
            step("Assert the provider '$dexProviderName' is still selected") {
                onSwapTokenScreen {
                    flakySafely(WAIT_UNTIL_TIMEOUT_LONG) { providerNameText.assertTextContains(dexProviderName) }
                }
            }
        }
    }
}