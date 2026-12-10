package com.tangem.feature.swap.model

import arrow.core.Either
import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.domain.express.models.ExpressError
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.feature.swap.analytics.SwapEvents
import com.tangem.feature.swap.createHotWallet
import com.tangem.feature.swap.createSwapCurrencyStatus
import com.tangem.feature.swap.mcp.createCoin
import com.tangem.feature.swap.mcp.createNetwork
import com.tangem.feature.swap.mcp.createToken
import com.tangem.features.commonfeatures.api.choosetoken.ChooseTokenAnalyticsPayload
import com.tangem.features.commonfeatures.api.choosetoken.ChooseTokenResult
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource

internal class SwapModelTokenSelectionAnalyticsTest : SwapModelTestBase() {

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
        coEvery { initialCurrenciesResolver.invoke(any(), any(), any(), any(), any()) } returns (fromStatus to toStatus)
        coEvery { swapInteractor.getPair(any(), any(), any()) } returns Either.Left(ExpressError.UnknownError())
        coEvery { getFeePaidCryptoCurrencyStatusSyncUseCase(any(), any()) } returns Either.Right(null)
        coEvery { getMinimumTransactionAmountSyncUseCase(any(), any()) } returns Either.Right(null)
    }

    @ParameterizedTest
    @EnumSource(Direction::class)
    fun `GIVEN token chooser open WHEN closed without a pick THEN choose token result sent as not chosen`(
        direction: Direction,
    ) = runTest {
        // Arrange
        val model = createLoadedModel()

        // Act
        model.bridge(direction).onClose.trySend(Unit)
        runCurrent()

        // Assert
        assertThat(events.filterIsInstance<SwapEvents.ChooseTokenScreenResult>())
            .containsExactly(SwapEvents.ChooseTokenScreenResult(isTokenChosen = false))
        model.onDestroy()
    }

    @ParameterizedTest
    @EnumSource(Direction::class)
    fun `GIVEN market token picked WHEN chooser returns it THEN choose popular token sent for that direction`(
        direction: Direction,
    ) = runTest {
        // Arrange
        val model = createLoadedModel()
        val picked = pickedStatus(createCoin(network = createNetwork(rawId = "solana", name = "Solana"), symbol = "SOL"))

        // Act
        model.bridge(direction).onCurrencyChosen.trySend(
            chooseTokenResult(picked, setOf(ChooseTokenAnalyticsPayload.IsMarketTokenSelected(true))),
        )
        runCurrent()

        // Assert
        assertThat(events.filterIsInstance<SwapEvents.ChoosePopularToken>()).containsExactly(
            SwapEvents.ChoosePopularToken(
                direction = direction.analyticsName,
                currency = picked.currency,
            ),
        )
        model.onDestroy()
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN token not from markets WHEN chooser returns it THEN choose popular token not sent`(
        model: NotMarketTokenModel,
    ) = runTest {
        // Arrange
        val swapModel = createLoadedModel()
        val picked = pickedStatus(createCoin(network = createNetwork(rawId = "solana", name = "Solana"), symbol = "SOL"))

        // Act
        swapModel.chooseToTokenBridge.onCurrencyChosen.trySend(chooseTokenResult(picked, model.payload))
        runCurrent()

        // Assert
        assertThat(events.filterIsInstance<SwapEvents.ChoosePopularToken>()).isEmpty()
        swapModel.onDestroy()
    }

    data class NotMarketTokenModel(val name: String, val payload: Set<ChooseTokenAnalyticsPayload>) {
        override fun toString() = name
    }

    @ParameterizedTest
    @EnumSource(Direction::class)
    fun `GIVEN preselected token WHEN another token picked THEN preselected token changed sent for that direction`(
        direction: Direction,
    ) = runTest {
        // Arrange
        val model = createLoadedModel()
        val picked = pickedStatus(createToken(symbol = "DAI", contractAddress = "0x6B175474E89094C44Da98b954EedeAC495271d0F"))

        // Act
        model.bridge(direction).onCurrencyChosen.trySend(chooseTokenResult(picked))
        runCurrent()

        // Assert
        assertThat(events.filterIsInstance<SwapEvents.PreselectedTokenChanged>()).containsExactly(
            SwapEvents.PreselectedTokenChanged(
                direction = direction.analyticsName,
                preSelectedToken = preselectedCurrency(direction),
                selectedToken = picked.currency,
            ),
        )
        model.onDestroy()
    }

    @Test
    fun `GIVEN preselected token already changed WHEN another token picked THEN preselected token changed not repeated`() =
        runTest {
            // Arrange
            val model = createLoadedModel()
            val firstPick = pickedStatus(createToken(symbol = "DAI", contractAddress = "0x6B175474E89094C44Da98b954EedeAC495271d0F"))
            val secondPick = pickedStatus(createCoin(network = createNetwork(rawId = "solana", name = "Solana"), symbol = "SOL"))
            model.chooseToTokenBridge.onCurrencyChosen.trySend(chooseTokenResult(firstPick))
            runCurrent()

            // Act
            model.chooseToTokenBridge.onCurrencyChosen.trySend(chooseTokenResult(secondPick))
            runCurrent()

            // Assert
            assertThat(events.filterIsInstance<SwapEvents.PreselectedTokenChanged>()).containsExactly(
                SwapEvents.PreselectedTokenChanged(
                    direction = "To",
                    preSelectedToken = toStatus.currency,
                    selectedToken = firstPick.currency,
                ),
            )
            model.onDestroy()
        }

    private fun TestScope.createLoadedModel(): SwapModel {
        val model = createModel(dispatchers = createTestingCoroutineDispatcherProvider())
        runCurrent()
        return model
    }

    private fun SwapModel.bridge(direction: Direction) = when (direction) {
        Direction.FROM -> chooseFromTokenBridge
        Direction.TO -> chooseToTokenBridge
    }

    private fun preselectedCurrency(direction: Direction) = when (direction) {
        Direction.FROM -> fromStatus.currency
        Direction.TO -> toStatus.currency
    }

    enum class Direction(val analyticsName: String) {
        FROM("From"),
        TO("To"),
    }

    private fun pickedStatus(currency: CryptoCurrency) =
        CryptoCurrencyStatus(currency = currency, value = CryptoCurrencyStatus.Loading)

    private fun chooseTokenResult(
        status: CryptoCurrencyStatus,
        payload: Set<ChooseTokenAnalyticsPayload> = emptySet(),
    ): ChooseTokenResult = ChooseTokenResult(
        currency = status,
        account = mockk<AccountStatus.Personal>(relaxed = true) {
            every { account } returns Account.Personal.createMainAccount(userWalletId)
        },
        wallet = wallet,
        analyticsPayload = payload,
    )

    companion object {
        @JvmStatic
        fun provideTestModels() = listOf(
            NotMarketTokenModel(
                name = "GIVEN market flag false",
                payload = setOf(ChooseTokenAnalyticsPayload.IsMarketTokenSelected(false)),
            ),
            NotMarketTokenModel(name = "GIVEN no market flag", payload = emptySet()),
        )
    }
}