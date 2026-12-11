package com.tangem.feature.swap.analytics

import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.domain.swap.models.PredefinedPercentAmount
import com.tangem.feature.swap.analytics.SwapEvents.ChangellyActivity.PromoState
import com.tangem.feature.swap.domain.models.domain.ExchangeProviderType
import com.tangem.feature.swap.domain.models.domain.SwapProvider
import com.tangem.feature.swap.domain.models.domain.SwapUIMode
import com.tangem.feature.swap.domain.models.ui.FeeBucket
import com.tangem.feature.swap.mcp.createCoin
import com.tangem.feature.swap.mcp.createNetwork
import com.tangem.feature.swap.mcp.createToken
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class SwapEventsTest {

    private val polygon = createNetwork(rawId = "polygon", name = "Polygon")
    private val eth = createCoin()
    private val usdt = createToken(network = polygon)
    private val provider = SwapProvider(
        providerId = "changenow",
        name = "ChangeNOW",
        type = ExchangeProviderType.CEX,
        imageLarge = "",
        termsOfUse = null,
        privacyPolicy = null,
        slippage = null,
    )

    private val pairParams = mapOf(
        "Send Token" to "ETH",
        "Send Blockchain" to "Ethereum",
        "Receive Token" to "USDT",
        "Receive Blockchain" to "Polygon",
    )
    private val emptyPairParams = mapOf(
        "Send Token" to "",
        "Send Blockchain" to "",
        "Receive Token" to "",
        "Receive Blockchain" to "",
    )

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN swap event WHEN built THEN id and params follow the spec`(model: EventModel) {
        // Act
        val event = model.event

        // Assert
        assertThat(event.id to event.params).isEqualTo(model.expectedId to model.expectedParams)
    }

    @Suppress("LongMethod")
    private fun provideTestModels() = listOf(
        EventModel(
            name = "GIVEN both currencies WHEN screen opened THEN pair params",
            event = SwapEvents.SwapScreenOpened(fromCurrency = eth, toCurrency = usdt),
            expectedId = "[Swap] Swap Screen Opened",
            expectedParams = pairParams,
        ),
        EventModel(
            name = "GIVEN no currencies WHEN screen opened THEN empty pair params",
            event = SwapEvents.SwapScreenOpened(fromCurrency = null, toCurrency = null),
            expectedId = "[Swap] Swap Screen Opened",
            expectedParams = emptyPairParams,
        ),
        EventModel(
            name = "GIVEN simple mode WHEN swap type THEN simple",
            event = SwapEvents.SwapType(mode = SwapUIMode.Simple),
            expectedId = "[Swap] Swap type simple/detailed",
            expectedParams = mapOf("Swap type" to "simple"),
        ),
        EventModel(
            name = "GIVEN provider and receive leg WHEN swap type menu THEN all params",
            event = SwapEvents.SwapTypeSelect(
                provider = provider,
                sendToken = "ETH",
                sendBlockchain = "Ethereum",
                receiveToken = "USDT",
                receiveBlockchain = "Polygon",
            ),
            expectedId = "[Swap] Button - Swap type menu",
            expectedParams = mapOf("Provider" to "ChangeNOW") + pairParams,
        ),
        EventModel(
            name = "GIVEN no provider and no receive leg WHEN swap type menu THEN send leg only",
            event = SwapEvents.SwapTypeSelect(
                provider = null,
                sendToken = "ETH",
                sendBlockchain = "Ethereum",
                receiveToken = null,
                receiveBlockchain = null,
            ),
            expectedId = "[Swap] Button - Swap type menu",
            expectedParams = mapOf("Send Token" to "ETH", "Send Blockchain" to "Ethereum"),
        ),
        EventModel(
            name = "GIVEN simple to detailed WHEN swap type re-selected THEN both keys",
            event = SwapEvents.SwapTypeReSelection(typeFrom = SwapUIMode.Simple, typeTo = SwapUIMode.Detailed),
            expectedId = "[Swap] Swap type re-selection",
            expectedParams = mapOf("Type from" to "simple", "Type to" to "detailed"),
        ),
        EventModel(
            name = "GIVEN balance tapped WHEN send token balance clicked THEN no params",
            event = SwapEvents.SendTokenBalanceClicked(),
            expectedId = "[Swap] Send Token Balance Clicked",
            expectedParams = emptyMap(),
        ),
        EventModel(
            name = "GIVEN token chosen WHEN choose token result THEN Yes and token",
            event = SwapEvents.ChooseTokenScreenResult(isTokenChosen = true, token = "USDT"),
            expectedId = "[Swap] Choose Token Screen Result",
            expectedParams = mapOf("Token Chosen" to "Yes", "Token" to "USDT"),
        ),
        EventModel(
            name = "GIVEN nothing chosen WHEN choose token result THEN No and no token",
            event = SwapEvents.ChooseTokenScreenResult(isTokenChosen = false),
            expectedId = "[Swap] Choose Token Screen Result",
            expectedParams = mapOf("Token Chosen" to "No"),
        ),
        EventModel(
            name = "GIVEN popular token WHEN chosen THEN direction token and blockchain",
            event = SwapEvents.ChoosePopularToken(direction = "Receive", currency = usdt),
            expectedId = "[Swap] Choose popular token",
            expectedParams = mapOf("Direction" to "Receive", "Token" to "USDT", "Blockchain" to "Polygon"),
        ),
        EventModel(
            name = "GIVEN preselected token replaced WHEN changed THEN both symbols",
            event = SwapEvents.PreselectedTokenChanged(
                direction = "Send",
                preSelectedToken = eth,
                selectedToken = usdt,
            ),
            expectedId = "[Swap] Pre-selected token changed",
            expectedParams = mapOf(
                "Direction" to "Send",
                "Pre-selected Token" to "ETH",
                "Selected Token" to "USDT",
            ),
        ),
        EventModel(
            name = "GIVEN slippage WHEN swap clicked THEN slippage without trailing zeros",
            event = SwapEvents.ButtonSwapClicked(
                fromCurrency = eth,
                toCurrency = usdt,
                swapUIMode = SwapUIMode.Detailed,
                slippage = BigDecimal("0.50"),
            ),
            expectedId = "[Swap] Button - Swap",
            expectedParams = pairParams + mapOf("Swap type" to "detailed", "Slippage" to "0.5"),
        ),
        EventModel(
            name = "GIVEN no slippage WHEN swap clicked THEN no slippage param",
            event = SwapEvents.ButtonSwapClicked(
                fromCurrency = eth,
                toCurrency = usdt,
                swapUIMode = SwapUIMode.Simple,
                slippage = null,
            ),
            expectedId = "[Swap] Button - Swap",
            expectedParams = pairParams + mapOf("Swap type" to "simple"),
        ),
        EventModel(
            name = "GIVEN custom slippage below threshold WHEN warned THEN pair and slippage",
            event = SwapEvents.NoticeCustomSlippageThreshold(
                fromCurrency = eth,
                toCurrency = usdt,
                slippage = BigDecimal("0.10"),
            ),
            expectedId = "[Swap] Warning - Custom slippage threshold",
            expectedParams = pairParams + mapOf("Slippage" to "0.1"),
        ),
        EventModel(
            name = "GIVEN approval needed WHEN give permission clicked THEN tokens and provider",
            event = SwapEvents.ButtonGivePermissionClicked(
                sendToken = "ETH",
                receiveToken = "USDT",
                provider = provider,
            ),
            expectedId = "[Swap] Button - Give permission",
            expectedParams = mapOf("Send Token" to "ETH", "Receive Token" to "USDT", "Provider" to "ChangeNOW"),
        ),
        EventModel(
            name = "GIVEN cards swapped WHEN swipe clicked THEN no params",
            event = SwapEvents.ButtonSwipeClicked(),
            expectedId = "[Swap] Button - Swipe",
            expectedParams = emptyMap(),
        ),
        EventModel(
            name = "GIVEN market fee and both derivations and referral WHEN in progress THEN all params",
            event = SwapEvents.SwapInProgressScreen(
                provider = provider,
                commission = FeeBucket.MARKET,
                sendBlockchain = "Ethereum",
                receiveBlockchain = "Polygon",
                sendToken = "ETH",
                receiveToken = "USDT",
                feeToken = "ETH",
                feeAssetType = AnalyticsParam.FeeAssetType.Coin,
                fromDerivationIndex = 0,
                toDerivationIndex = 3,
                referralId = "ref-42",
            ),
            expectedId = "[Swap] Swap in Progress Screen Opened",
            expectedParams = mapOf(
                "Provider" to "ChangeNOW",
                "Commission" to "Market",
                "Send Token" to "ETH",
                "Receive Token" to "USDT",
                "Send Blockchain" to "Ethereum",
                "Receive Blockchain" to "Polygon",
                "Account Derivation (from)" to "0",
                "Account Derivation (to)" to "3",
                "Fee Token" to "ETH",
                "Fee Asset Type" to "Coin",
                "Referral" to "True",
                "Referral_ID" to "ref-42",
            ),
        ),
        EventModel(
            name = "GIVEN fast fee and no derivations and no referral WHEN in progress THEN Fast and Empty referral",
            event = SwapEvents.SwapInProgressScreen(
                provider = provider,
                commission = FeeBucket.FAST,
                sendBlockchain = "Ethereum",
                receiveBlockchain = "Polygon",
                sendToken = "ETH",
                receiveToken = "USDT",
                feeToken = "USDT",
                feeAssetType = AnalyticsParam.FeeAssetType.Token,
                fromDerivationIndex = null,
                toDerivationIndex = null,
                referralId = null,
            ),
            expectedId = "[Swap] Swap in Progress Screen Opened",
            expectedParams = mapOf(
                "Provider" to "ChangeNOW",
                "Commission" to "Fast",
                "Send Token" to "ETH",
                "Receive Token" to "USDT",
                "Send Blockchain" to "Ethereum",
                "Receive Blockchain" to "Polygon",
                "Fee Token" to "USDT",
                "Fee Asset Type" to "Token",
                "Referral" to "False",
                "Referral_ID" to "Empty",
            ),
        ),
        EventModel(
            name = "GIVEN provider sheet WHEN provider clicked THEN no params",
            event = SwapEvents.ProviderClicked(),
            expectedId = "[Swap] Provider Clicked",
            expectedParams = emptyMap(),
        ),
        EventModel(
            name = "GIVEN provider picked WHEN chosen THEN provider name",
            event = SwapEvents.ProviderChosen(provider = provider),
            expectedId = "[Swap] Provider Chosen",
            expectedParams = mapOf("Provider" to "ChangeNOW"),
        ),
        EventModel(
            name = "GIVEN error code WHEN provider hidden THEN code and Swap source",
            event = SwapEvents.ProviderHidden(provider = provider, errorCode = 2250),
            expectedId = "[Swap] Provider Hidden",
            expectedParams = mapOf("Provider" to "ChangeNOW", "Error Code" to "2250", "Source" to "Swap"),
        ),
        EventModel(
            name = "GIVEN no response WHEN provider hidden THEN Unknown code",
            event = SwapEvents.ProviderHidden(provider = provider, errorCode = -1),
            expectedId = "[Swap] Provider Hidden",
            expectedParams = mapOf("Provider" to "ChangeNOW", "Error Code" to "Unknown", "Source" to "Swap"),
        ),
        EventModel(
            name = "GIVEN success screen WHEN status clicked THEN token",
            event = SwapEvents.ButtonStatus(token = "ETH"),
            expectedId = "[Swap] Button - Status",
            expectedParams = mapOf("Token" to "ETH"),
        ),
        EventModel(
            name = "GIVEN success screen WHEN explore clicked THEN token",
            event = SwapEvents.ButtonExplore(token = "ETH"),
            expectedId = "[Swap] Button - Explore",
            expectedParams = mapOf("Token" to "ETH"),
        ),
        EventModel(
            name = "GIVEN no tokens WHEN notice shown THEN no params",
            event = SwapEvents.NoticeNoAvailableTokensToSwap(),
            expectedId = "[Swap] Notice - No Available Tokens To Swap",
            expectedParams = emptyMap(),
        ),
        EventModel(
            name = "GIVEN unsupported pair WHEN notice shown THEN pair params",
            event = SwapEvents.NoticeUnavailableToSwapPair(
                sendToken = "ETH",
                receiveToken = "USDT",
                sendBlockchain = "Ethereum",
                receiveBlockchain = "Polygon",
            ),
            expectedId = "[Swap] Notice - Unavailable To Swap Pair",
            expectedParams = pairParams,
        ),
        EventModel(
            name = "GIVEN empty fee balance WHEN not enough fee THEN token blockchain and Empty",
            event = SwapEvents.NoticeNotEnoughFee(
                token = "ETH",
                blockchain = "Ethereum",
                balance = AnalyticsParam.TokenBalanceState.Empty,
            ),
            expectedId = "[Swap] Notice - Not Enough Fee",
            expectedParams = mapOf("Token" to "ETH", "Blockchain" to "Ethereum", "Balance" to "Empty"),
        ),
        EventModel(
            name = "GIVEN high impact WHEN notice shown THEN pair and provider",
            event = SwapEvents.HighPriceImpact(
                sendToken = "ETH",
                receiveToken = "USDT",
                sendBlockchain = "Ethereum",
                receiveBlockchain = "Polygon",
                providerName = "ChangeNOW",
            ),
            expectedId = "[Swap] Notice - High price impact",
            expectedParams = pairParams + mapOf("Provider" to "ChangeNOW"),
        ),
        EventModel(
            name = "GIVEN trade too large WHEN notice shown THEN pair and provider",
            event = SwapEvents.TradeTooLarge(
                sendToken = "ETH",
                receiveToken = "USDT",
                sendBlockchain = "Ethereum",
                receiveBlockchain = "Polygon",
                providerName = "ChangeNOW",
            ),
            expectedId = "[Swap] Notice - Trade too large",
            expectedParams = pairParams + mapOf("Provider" to "ChangeNOW"),
        ),
        EventModel(
            name = "GIVEN restricted region WHEN notice shown THEN pair params",
            event = SwapEvents.NoticeGeoRestriction(
                sendToken = "ETH",
                receiveToken = "USDT",
                sendBlockchain = "Ethereum",
                receiveBlockchain = "Polygon",
            ),
            expectedId = "[Swap] Notice - Geo Restriction",
            expectedParams = pairParams,
        ),
        EventModel(
            name = "GIVEN error message WHEN express error THEN code and message",
            event = SwapEvents.NoticeProviderError(
                sendToken = "ETH",
                receiveToken = "USDT",
                provider = provider,
                errorCode = 2210,
                errorMessage = "Amount too small",
            ),
            expectedId = "[Swap] Notice - Express Error",
            expectedParams = mapOf(
                "Send Token" to "ETH",
                "Receive Token" to "USDT",
                "Provider" to "ChangeNOW",
                "Error Code" to "2210",
                "Error Message" to "Amount too small",
            ),
        ),
        EventModel(
            name = "GIVEN no error message WHEN express error THEN no message param",
            event = SwapEvents.NoticeProviderError(
                sendToken = "ETH",
                receiveToken = "USDT",
                provider = provider,
                errorCode = 2210,
                errorMessage = null,
            ),
            expectedId = "[Swap] Notice - Express Error",
            expectedParams = mapOf(
                "Send Token" to "ETH",
                "Receive Token" to "USDT",
                "Provider" to "ChangeNOW",
                "Error Code" to "2210",
            ),
        ),
        EventModel(
            name = "GIVEN native promo WHEN Changelly activity THEN Promo category and Native",
            event = SwapEvents.ChangellyActivity(promoState = PromoState.Native),
            expectedId = "[Promo] Changelly Activity",
            expectedParams = mapOf("State" to "Native"),
        ),
        EventModel(
            name = "GIVEN recommended promo WHEN Changelly activity THEN Recommended",
            event = SwapEvents.ChangellyActivity(promoState = PromoState.Recommended),
            expectedId = "[Promo] Changelly Activity",
            expectedParams = mapOf("State" to "Recommended"),
        ),
        EventModel(
            name = "GIVEN approval required WHEN permission notice THEN tokens and provider",
            event = SwapEvents.NoticePermissionNeeded(
                sendToken = "ETH",
                receiveToken = "USDT",
                provider = provider,
            ),
            expectedId = "[Swap] Notice - Permission Needed",
            expectedParams = mapOf("Send Token" to "ETH", "Receive Token" to "USDT", "Provider" to "ChangeNOW"),
        ),
        EventModel(
            name = "GIVEN 25 percent WHEN fast amount input THEN 25",
            event = SwapEvents.FastAmountInput(PredefinedPercentAmount.PERCENT_25),
            expectedId = "[Swap] Fast amount input",
            expectedParams = mapOf("Percentage" to "25"),
        ),
        EventModel(
            name = "GIVEN 50 percent WHEN fast amount input THEN 50",
            event = SwapEvents.FastAmountInput(PredefinedPercentAmount.PERCENT_50),
            expectedId = "[Swap] Fast amount input",
            expectedParams = mapOf("Percentage" to "50"),
        ),
        EventModel(
            name = "GIVEN 75 percent WHEN fast amount input THEN 75",
            event = SwapEvents.FastAmountInput(PredefinedPercentAmount.PERCENT_75),
            expectedId = "[Swap] Fast amount input",
            expectedParams = mapOf("Percentage" to "75"),
        ),
        EventModel(
            name = "GIVEN max WHEN fast amount input THEN Max",
            event = SwapEvents.FastAmountInput(PredefinedPercentAmount.MAX),
            expectedId = "[Swap] Fast amount input",
            expectedParams = mapOf("Percentage" to "Max"),
        ),
        EventModel(
            name = "GIVEN both currencies WHEN transfer mode switched THEN pair params",
            event = SwapEvents.TransferModeSwitched(fromCurrency = eth, toCurrency = usdt),
            expectedId = "[Swap] Transfer Mode Switched",
            expectedParams = pairParams,
        ),
        EventModel(
            name = "GIVEN no currencies WHEN transfer mode switched THEN empty pair params",
            event = SwapEvents.TransferModeSwitched(fromCurrency = null, toCurrency = null),
            expectedId = "[Swap] Transfer Mode Switched",
            expectedParams = emptyPairParams,
        ),
        EventModel(
            name = "GIVEN both currencies WHEN transfer clicked THEN pair params",
            event = SwapEvents.ButtonTransferClicked(fromCurrency = eth, toCurrency = usdt),
            expectedId = "[Swap] Button - Transfer",
            expectedParams = pairParams,
        ),
        EventModel(
            name = "GIVEN no currencies WHEN transfer clicked THEN empty pair params",
            event = SwapEvents.ButtonTransferClicked(fromCurrency = null, toCurrency = null),
            expectedId = "[Swap] Button - Transfer",
            expectedParams = emptyPairParams,
        ),
        EventModel(
            name = "GIVEN Tangem Pay transfer WHEN in progress THEN fee network and Pay Account true",
            event = SwapEvents.TransferInProgressScreen(
                fromCurrency = eth,
                toCurrency = usdt,
                feeNetwork = polygon,
                isTangemPay = true,
            ),
            expectedId = "[Swap] Transfer in Progress Screen Opened",
            expectedParams = pairParams + mapOf("Network fee" to "Polygon", "Pay Account" to "true"),
        ),
        EventModel(
            name = "GIVEN regular transfer WHEN in progress THEN Pay Account false",
            event = SwapEvents.TransferInProgressScreen(
                fromCurrency = eth,
                toCurrency = usdt,
                feeNetwork = eth.network,
                isTangemPay = false,
            ),
            expectedId = "[Swap] Transfer in Progress Screen Opened",
            expectedParams = pairParams + mapOf("Network fee" to "Ethereum", "Pay Account" to "false"),
        ),
        EventModel(
            name = "GIVEN override failed WHEN approve gas error THEN token blockchain rpc and message",
            event = SwapEvents.ApproveGasOverrideError(
                fromTokenSymbol = "USDT",
                fromTokenBlockchain = "Polygon",
                rpcProvider = "quicknode",
                error = "execution reverted",
            ),
            expectedId = "[Swap] Gas Estimation Override Error",
            expectedParams = mapOf(
                "Token" to "USDT",
                "Blockchain" to "Polygon",
                "RPC Provider" to "quicknode",
                "Error Message" to "execution reverted",
            ),
        ),
    )

    data class EventModel(
        val name: String,
        val event: AnalyticsEvent,
        val expectedId: String,
        val expectedParams: Map<String, String>,
    ) {
        override fun toString() = name
    }
}