package com.tangem.feature.swap.model

import arrow.core.Either
import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.domain.express.models.ExpressError
import com.tangem.feature.swap.analytics.SwapEvents
import com.tangem.feature.swap.createHotWallet
import com.tangem.feature.swap.createSwapCurrencyStatus
import com.tangem.feature.swap.domain.models.domain.SwapUIMode
import com.tangem.feature.swap.mcp.createNetwork
import com.tangem.feature.swap.mcp.createToken
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.coEvery
import io.mockk.every
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource

internal class SwapModelScreenAnalyticsTest : SwapModelTestBase() {

    private val wallet = createHotWallet(walletId = userWalletId)
    private val fromStatus = createSwapCurrencyStatus(wallet = wallet)
    private val toStatus = createSwapCurrencyStatus(
        currency = createToken(network = createNetwork(rawId = "polygon-pos", name = "Polygon")),
        wallet = wallet,
    )
    private val events = mutableListOf<AnalyticsEvent>()

    @BeforeEach
    fun setUp() {
        setUpBase()
        events.clear()
        every { analyticsEventHandler.send(capture(events)) } returns Unit
        every { swapTransferInteractor.shouldTransferInsteadOfSwap(any(), any()) } returns false
        coEvery { swapInteractor.getPair(any(), any(), any()) } returns Either.Left(ExpressError.UnknownError())
        coEvery { getFeePaidCryptoCurrencyStatusSyncUseCase(any(), any()) } returns Either.Right(null)
        coEvery { getMinimumTransactionAmountSyncUseCase(any(), any()) } returns Either.Right(null)
        coEvery { getSwapUiModeUseCase() } returns SwapUIMode.Detailed
    }

    @Test
    fun `GIVEN both currencies resolved WHEN model created THEN screen opened sent with the pair`() = runTest {
        // Arrange
        coEvery { initialCurrenciesResolver.invoke(any(), any(), any(), any(), any()) } returns (fromStatus to toStatus)

        // Act
        val model = createModel(dispatchers = createTestingCoroutineDispatcherProvider())
        runCurrent()

        // Assert
        assertThat(events.filterIsInstance<SwapEvents.SwapScreenOpened>()).containsExactly(
            SwapEvents.SwapScreenOpened(fromCurrency = fromStatus.currency, toCurrency = toStatus.currency),
        )
        model.onDestroy()
    }

    @Test
    fun `GIVEN only the send currency resolved WHEN model created THEN screen opened sent without receive token`() =
        runTest {
            // Arrange
            coEvery { initialCurrenciesResolver.invoke(any(), any(), any(), any(), any()) } returns (fromStatus to null)

            // Act
            val model = createModel(dispatchers = createTestingCoroutineDispatcherProvider())
            runCurrent()

            // Assert
            assertThat(events.filterIsInstance<SwapEvents.SwapScreenOpened>()).containsExactly(
                SwapEvents.SwapScreenOpened(fromCurrency = fromStatus.currency, toCurrency = null),
            )
            model.onDestroy()
        }

    @ParameterizedTest
    @EnumSource(SwapUIMode::class)
    fun `GIVEN stored swap UI mode WHEN model created THEN swap type sent with that mode`(mode: SwapUIMode) =
        runTest {
            // Arrange
            coEvery { getSwapUiModeUseCase() } returns mode

            // Act
            val model = createModel(dispatchers = createTestingCoroutineDispatcherProvider())
            runCurrent()

            // Assert
            assertThat(events.filterIsInstance<SwapEvents.SwapType>()).containsExactly(SwapEvents.SwapType(mode))
            model.onDestroy()
        }
}