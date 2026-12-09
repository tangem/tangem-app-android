package com.tangem.feature.swap.model

import arrow.core.Either
import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.domain.swap.models.PredefinedPercentAmount
import com.tangem.feature.swap.analytics.SwapEvents
import com.tangem.feature.swap.createHotWallet
import com.tangem.feature.swap.createQuotesLoadedState
import com.tangem.feature.swap.createSwapCurrencyStatus
import com.tangem.feature.swap.domain.models.domain.SwapProvider
import com.tangem.feature.swap.domain.models.domain.SwapUIMode
import com.tangem.feature.swap.mcp.createNetwork
import com.tangem.feature.swap.mcp.createToken
import com.tangem.feature.swap.models.SwapPermissionUM
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.every
import io.mockk.just
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import java.math.BigDecimal

internal class SwapModelActionAnalyticsTest : SwapModelTestBase() {

    private val sentEvents = mutableListOf<AnalyticsEvent>()
    private val createdModels = mutableListOf<SwapModel>()

    private val wallet = createHotWallet(walletId = userWalletId)
    private val fromStatus = createSwapCurrencyStatus(wallet = wallet)
    private val toStatus = createSwapCurrencyStatus(
        currency = createToken(network = createNetwork(rawId = "polygon-pos", name = "Polygon")),
        wallet = wallet,
    )
    private val provider = swapProvider(slippage = BigDecimal("0.5"), isCustomSlippageSupported = true)

    @BeforeEach
    fun setUp() {
        setUpBase()
        sentEvents.clear()
        every { analyticsEventHandler.send(capture(sentEvents)) } just Runs
        coEvery { getSwapUiModeUseCase() } returns SwapUIMode.Detailed
        coEvery { getFeePaidCryptoCurrencyStatusSyncUseCase(any(), any()) } returns Either.Right(null)
    }

    @AfterEach
    fun tearDown() {
        createdModels.forEach(SwapModel::onDestroy)
        createdModels.clear()
    }

    @Test
    fun `GIVEN pair and provider WHEN swap type menu opened THEN swap type select sent with the pair`() {
        // Arrange
        val model = modelWithPair(selectedProvider = provider)

        // Act
        model.actions.onSwapTypeMenuOpened()

        // Assert
        assertThat(sentEvents.filterIsInstance<SwapEvents.SwapTypeSelect>()).containsExactly(
            SwapEvents.SwapTypeSelect(
                provider = provider,
                sendToken = "ETH",
                sendBlockchain = "Ethereum",
                receiveToken = "USDT",
                receiveBlockchain = "Polygon",
            ),
        )
    }

    @Test
    fun `GIVEN no receive token WHEN swap type menu opened THEN swap type select sent without receive params`() {
        // Arrange
        val model = createTrackedModel()
        model.dataState = model.dataState.copy(fromSwapCurrencyStatus = fromStatus)

        // Act
        model.actions.onSwapTypeMenuOpened()

        // Assert
        assertThat(sentEvents.filterIsInstance<SwapEvents.SwapTypeSelect>()).containsExactly(
            SwapEvents.SwapTypeSelect(
                provider = null,
                sendToken = "ETH",
                sendBlockchain = "Ethereum",
                receiveToken = null,
                receiveBlockchain = null,
            ),
        )
    }

    @Test
    fun `GIVEN detailed mode WHEN simple mode picked THEN swap type re-selection sent`() {
        // Arrange
        val model = createTrackedModel()
        model.uiState = model.uiState.copy(swapUIMode = SwapUIMode.Detailed)

        // Act
        model.actions.onSwapUIModeChange(SwapUIMode.Simple)

        // Assert
        assertThat(sentEvents.filterIsInstance<SwapEvents.SwapTypeReSelection>()).containsExactly(
            SwapEvents.SwapTypeReSelection(typeFrom = SwapUIMode.Detailed, typeTo = SwapUIMode.Simple),
        )
    }

    @Test
    fun `GIVEN detailed mode WHEN detailed mode picked again THEN swap type re-selection not sent`() {
        // Arrange
        val model = createTrackedModel()
        model.uiState = model.uiState.copy(swapUIMode = SwapUIMode.Detailed)

        // Act
        model.actions.onSwapUIModeChange(SwapUIMode.Detailed)

        // Assert
        assertThat(sentEvents.filterIsInstance<SwapEvents.SwapTypeReSelection>()).isEmpty()
    }

    @Test
    fun `GIVEN send card WHEN balance selected THEN send token balance clicked sent`() {
        // Arrange
        val model = createTrackedModel()

        // Act
        model.actions.onAmountSelected(true)

        // Assert
        assertThat(sentEvents.filterIsInstance<SwapEvents.SendTokenBalanceClicked>())
            .containsExactly(SwapEvents.SendTokenBalanceClicked())
    }

    @Test
    fun `GIVEN send card WHEN balance deselected THEN send token balance clicked not sent`() {
        // Arrange
        val model = createTrackedModel()

        // Act
        model.actions.onAmountSelected(false)

        // Assert
        assertThat(sentEvents.filterIsInstance<SwapEvents.SendTokenBalanceClicked>()).isEmpty()
    }

    @Test
    fun `GIVEN custom slippage applied WHEN swap clicked THEN button swap sent with pair mode and slippage`() {
        // Arrange
        val model = modelWithPair(selectedProvider = provider)
        model.dataState = model.dataState.copy(
            slippage = SwapSlippageState.Custom(value = BigDecimal("0.3"), quoteKey = null),
        )

        // Act
        model.actions.onSwapClick()

        // Assert
        assertThat(sentEvents.filterIsInstance<SwapEvents.ButtonSwapClicked>()).containsExactly(
            SwapEvents.ButtonSwapClicked(
                fromCurrency = fromStatus.currency,
                toCurrency = toStatus.currency,
                swapUIMode = SwapUIMode.Detailed,
                slippage = BigDecimal("0.3"),
            ),
        )
    }

    @Test
    fun `GIVEN no receive token WHEN swap clicked THEN button swap not sent`() {
        // Arrange
        val model = createTrackedModel()
        model.dataState = model.dataState.copy(fromSwapCurrencyStatus = fromStatus)

        // Act
        model.actions.onSwapClick()

        // Assert
        assertThat(sentEvents.filterIsInstance<SwapEvents.ButtonSwapClicked>()).isEmpty()
    }

    @Test
    fun `GIVEN swap screen WHEN cards swapped THEN button swipe sent`() {
        // Arrange
        val model = createTrackedModel()

        // Act
        model.actions.onChangeCardsClicked()

        // Assert
        assertThat(sentEvents.filterIsInstance<SwapEvents.ButtonSwipeClicked>())
            .containsExactly(SwapEvents.ButtonSwipeClicked())
    }

    @Test
    fun `GIVEN provider sheet closed WHEN provider clicked THEN provider clicked sent`() {
        // Arrange
        val model = createTrackedModel()
        SlotTracker(model.flatSheetSlotNavigation)

        // Act
        model.actions.onProviderClick(provider.providerId)

        // Assert
        assertThat(sentEvents.filterIsInstance<SwapEvents.ProviderClicked>()).containsExactly(SwapEvents.ProviderClicked())
    }

    @Test
    fun `GIVEN loaded quote WHEN provider selected THEN provider chosen sent`() {
        // Arrange
        val model = modelWithPair(selectedProvider = null)
        model.dataState = model.dataState.copy(lastLoadedSwapStates = mapOf(provider to quote()))

        // Act
        model.actions.onProviderSelect(provider.providerId)

        // Assert
        assertThat(sentEvents.filterIsInstance<SwapEvents.ProviderChosen>())
            .containsExactly(SwapEvents.ProviderChosen(provider))
    }

    @Test
    fun `GIVEN unknown provider WHEN provider selected THEN provider chosen not sent`() {
        // Arrange
        val model = modelWithPair(selectedProvider = null)
        model.dataState = model.dataState.copy(lastLoadedSwapStates = mapOf(provider to quote()))

        // Act
        model.actions.onProviderSelect("unknown")

        // Assert
        assertThat(sentEvents.filterIsInstance<SwapEvents.ProviderChosen>()).isEmpty()
    }

    @ParameterizedTest
    @EnumSource(PredefinedPercentAmount::class)
    fun `GIVEN send card WHEN predefined percent picked THEN fast amount input sent with that percent`(
        percent: PredefinedPercentAmount,
    ) {
        // Arrange
        val model = createTrackedModel()

        // Act
        model.actions.onPredefinedPercentSelected(percent)

        // Assert
        assertThat(sentEvents.filterIsInstance<SwapEvents.FastAmountInput>())
            .containsExactly(SwapEvents.FastAmountInput(percent))
    }

    @Test
    fun `GIVEN transfer pair WHEN transfer clicked THEN button transfer sent with the pair`() {
        // Arrange
        val model = modelWithPair(selectedProvider = null)

        // Act
        model.actions.onTransferClick()

        // Assert
        assertThat(sentEvents.filterIsInstance<SwapEvents.ButtonTransferClicked>()).containsExactly(
            SwapEvents.ButtonTransferClicked(fromCurrency = fromStatus.currency, toCurrency = toStatus.currency),
        )
    }

    @Test
    fun `GIVEN permission required WHEN approve clicked THEN give permission sent with send token from the source`() {
        // Arrange
        val model = modelRequiringPermission()
        SlotTracker(model.glassSheetSlotNavigation)

        // Act
        model.actions.onApproveClick()

        // Assert
        assertThat(sentEvents.filterIsInstance<SwapEvents.ButtonGivePermissionClicked>()).containsExactly(
            SwapEvents.ButtonGivePermissionClicked(sendToken = "ETH", receiveToken = "USDT", provider = provider),
        )
    }

    @Test
    fun `GIVEN no permission required WHEN approve clicked THEN give permission not sent`() {
        // Arrange
        val model = modelWithPair(selectedProvider = provider)
        model.dataState = model.dataState.copy(feePaidCryptoCurrency = fromStatus.status)
        SlotTracker(model.glassSheetSlotNavigation)

        // Act
        model.actions.onApproveClick()

        // Assert
        assertThat(sentEvents.filterIsInstance<SwapEvents.ButtonGivePermissionClicked>()).isEmpty()
    }

    private fun modelWithPair(selectedProvider: SwapProvider?): SwapModel {
        val model = createTrackedModel()
        model.dataState = model.dataState.copy(
            fromSwapCurrencyStatus = fromStatus,
            toSwapCurrencyStatus = toStatus,
            selectedProvider = selectedProvider,
        )
        return model
    }

    private fun modelRequiringPermission(): SwapModel {
        val model = modelWithPair(selectedProvider = provider)
        model.dataState = model.dataState.copy(feePaidCryptoCurrency = fromStatus.status)
        model.uiState = model.uiState.copy(
            permissionUM = SwapPermissionUM.PermissionRequired(isResetApproval = false, spenderAddress = "0xSpender"),
        )
        return model
    }

    private fun createTrackedModel(): SwapModel = createModel().also(createdModels::add)

    private fun quote() = createQuotesLoadedState(provider = provider, from = fromStatus, to = toStatus)
}