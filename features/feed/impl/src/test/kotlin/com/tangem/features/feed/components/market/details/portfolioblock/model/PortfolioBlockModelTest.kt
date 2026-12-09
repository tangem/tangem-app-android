package com.tangem.features.feed.components.market.details.portfolioblock.model

import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Blockchain
import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.tangem.common.test.domain.wallet.MockUserWalletFactory
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.navigation.Router
import com.tangem.domain.account.models.AccountStatusList
import com.tangem.domain.account.status.supplier.MultiAccountStatusListSupplier
import com.tangem.domain.appcurrency.GetSelectedAppCurrencyUseCase
import com.tangem.domain.appcurrency.model.AppCurrency
import com.tangem.domain.balancehiding.GetBalanceHidingSettingsUseCase
import com.tangem.domain.markets.TokenMarketParams
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.wallets.usecase.GetUserWalletUseCase
import com.tangem.domain.wallets.usecase.GetWalletsUseCase
import com.tangem.features.feed.FeedFeatureToggles
import com.tangem.features.feed.components.market.details.portfolioblock.PortfolioBlockComponent
import com.tangem.features.feed.components.market.details.portfolioblock.PortfolioBlockParentClickIntents
import com.tangem.features.feed.components.market.details.portfolioblock.ui.state.PortfolioBlockUM
import com.tangem.features.feed.model.market.details.analytics.MarketDetailsAnalyticsEvent
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import java.math.BigDecimal
import kotlin.reflect.KClass

@OptIn(ExperimentalCoroutinesApi::class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class PortfolioBlockModelTest {

    private val ethereum = MockCryptoCurrencyFactory().createCoin(Blockchain.Ethereum)
    private val wallet = MockUserWalletFactory.create().copy(walletId = WALLET_ID, isMultiCurrency = true)

    private val multiAccountStatusListSupplier: MultiAccountStatusListSupplier = mockk()
    private val getUserWalletUseCase: GetUserWalletUseCase = mockk()
    private val getSelectedAppCurrencyUseCase: GetSelectedAppCurrencyUseCase = mockk()
    private val getBalanceHidingSettingsUseCase: GetBalanceHidingSettingsUseCase = mockk()
    private val feedFeatureToggles: FeedFeatureToggles = mockk()
    private val parentRouter: PortfolioBlockParentClickIntents = mockk(relaxed = true)
    private val getVariant: GetMarketsAddFundsButtonVariantUseCase = mockk()
    private val swapSourceResolver: PortfolioSwapSourceResolver = mockk()
    private val swapSupportResolver: PortfolioSwapSupportResolver = mockk()
    private val getWalletsUseCase: GetWalletsUseCase = mockk()
    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxed = true)

    private val token: TokenMarketParams = mockk {
        every { id } returns ethereum.id.rawCurrencyId!!
        every { name } returns "Ethereum"
        every { symbol } returns "ETH"
        every { imageUrl } returns null
    }

    @BeforeEach
    fun setup() {
        clearMocks(
            multiAccountStatusListSupplier,
            getUserWalletUseCase,
            feedFeatureToggles,
            parentRouter,
            getVariant,
            swapSourceResolver,
            swapSupportResolver,
            getWalletsUseCase,
            analyticsEventHandler,
        )
        coEvery { getVariant() } returns MarketsAddFundsButtonVariant.TREATMENT
        every { getWalletsUseCase() } returns flowOf(listOf(wallet))
        every { swapSupportResolver.observe(any()) } returns flowOf(SwapSupport.SUPPORTED)
        every { getUserWalletUseCase.invokeFlow(WALLET_ID) } returns flowOf(wallet.right())
        every { getSelectedAppCurrencyUseCase.invokeOrDefault() } returns flowOf(AppCurrency.Default)
        every { getBalanceHidingSettingsUseCase.isBalanceHidden() } returns flowOf(false)
    }

    @ParameterizedTest
    @ProvideTestModels
    fun state(model: StateModel) = runTest {
        // Arrange
        givenToggle(model.isGetAndSwapEnabled)
        coEvery { getVariant() } returns model.variant
        every { swapSupportResolver.observe(any()) } returns flowOf(model.swapSupport)
        givenHoldings(model.holdings)

        // Act
        val actual = loadState()

        // Assert
        assertThat(actual::class).isEqualTo(model.expected)
    }

    private fun provideTestModels() = listOf(
        StateModel(
            name = "GIVEN toggle off and token not held WHEN loaded THEN add token",
            isGetAndSwapEnabled = false,
            holdings = emptyList(),
            expected = PortfolioBlockUM.AddToken::class,
        ),
        StateModel(
            name = "GIVEN toggle off and zero balance WHEN loaded THEN content",
            isGetAndSwapEnabled = false,
            holdings = listOf(status(BigDecimal.ZERO)),
            expected = PortfolioBlockUM.Content::class,
        ),
        StateModel(
            name = "GIVEN toggle off and positive balance WHEN loaded THEN content",
            isGetAndSwapEnabled = false,
            holdings = listOf(status(BigDecimal.ONE)),
            expected = PortfolioBlockUM.Content::class,
        ),
        StateModel(
            name = "GIVEN toggle on and control variant and positive balance WHEN loaded THEN content",
            isGetAndSwapEnabled = true,
            variant = MarketsAddFundsButtonVariant.CONTROL,
            holdings = listOf(status(BigDecimal.ONE)),
            expected = PortfolioBlockUM.Content::class,
        ),
        StateModel(
            name = "GIVEN toggle on and control variant and token not held WHEN loaded THEN add token",
            isGetAndSwapEnabled = true,
            variant = MarketsAddFundsButtonVariant.CONTROL,
            holdings = emptyList(),
            expected = PortfolioBlockUM.AddToken::class,
        ),
        StateModel(
            name = "GIVEN toggle on and token not held WHEN loaded THEN get token",
            isGetAndSwapEnabled = true,
            holdings = emptyList(),
            expected = PortfolioBlockUM.GetToken::class,
        ),
        StateModel(
            name = "GIVEN toggle on and zero balance WHEN loaded THEN get token",
            isGetAndSwapEnabled = true,
            holdings = listOf(status(BigDecimal.ZERO)),
            expected = PortfolioBlockUM.GetToken::class,
        ),
        StateModel(
            name = "GIVEN toggle on and positive balance WHEN loaded THEN funded",
            isGetAndSwapEnabled = true,
            holdings = listOf(status(BigDecimal.ZERO), status(BigDecimal.ONE)),
            expected = PortfolioBlockUM.Funded::class,
        ),
        StateModel(
            name = "GIVEN toggle on and positive balance and swap support loading WHEN loaded THEN hidden",
            isGetAndSwapEnabled = true,
            holdings = listOf(status(BigDecimal.ONE)),
            swapSupport = SwapSupport.UNKNOWN,
            expected = PortfolioBlockUM.Hidden::class,
        ),
        StateModel(
            name = "GIVEN toggle on and balance loading for the first time WHEN loaded THEN hidden",
            isGetAndSwapEnabled = true,
            holdings = listOf(status(BigDecimal.ZERO), CryptoCurrencyStatus(ethereum, CryptoCurrencyStatus.Loading)),
            expected = PortfolioBlockUM.Hidden::class,
        ),
    )

    @Test
    fun `GIVEN toggle on and token not held WHEN get clicked THEN token is added directly`() = runTest {
        // Arrange
        givenToggle(isEnabled = true)
        givenHoldings(emptyList())
        val state = loadState() as PortfolioBlockUM.GetToken

        // Act
        state.onClick()

        // Assert
        assertThat(state.tokenName).isEqualTo("Ethereum")
        verify(exactly = 1) { parentRouter.openAddToPortfolioDirect() }
    }

    @Test
    fun `GIVEN toggle on and zero balance WHEN get clicked THEN add funds opens`() = runTest {
        // Arrange
        givenToggle(isEnabled = true)
        givenHoldings(listOf(status(BigDecimal.ZERO)))
        val state = loadState() as PortfolioBlockUM.GetToken

        // Act
        state.onClick()

        // Assert
        verify(exactly = 1) { parentRouter.openAddFunds(ethereum.id.rawCurrencyId!!) }
    }

    @ParameterizedTest
    @MethodSource("provideFundedActionModels")
    fun fundedAction(model: FundedActionModel) = runTest {
        // Arrange
        givenToggle(isEnabled = true)
        givenHoldings(listOf(status(BigDecimal.ONE)))
        every { swapSupportResolver.observe(any()) } returns flowOf(model.swapSupport)

        // Act
        val actual = loadState() as PortfolioBlockUM.Funded

        // Assert
        assertThat(actual.action::class).isEqualTo(model.expected)
    }

    private fun provideFundedActionModels() = listOf(
        FundedActionModel(
            name = "GIVEN token swappable WHEN loaded THEN plate offers swap",
            swapSupport = SwapSupport.SUPPORTED,
            expected = PortfolioBlockUM.FundedAction.Swap::class,
        ),
        FundedActionModel(
            name = "GIVEN token never swappable WHEN loaded THEN plate offers add funds",
            swapSupport = SwapSupport.UNSUPPORTED,
            expected = PortfolioBlockUM.FundedAction.AddFunds::class,
        ),
    )

    @Test
    fun `GIVEN a single currency wallet on device WHEN loaded THEN legacy block without reading the experiment`() =
        runTest {
            // Arrange
            givenToggle(isEnabled = true)
            givenHoldings(listOf(status(BigDecimal.ONE)))
            val singleCurrencyWallet = MockUserWalletFactory.create().copy(
                walletId = UserWalletId("02"),
                isMultiCurrency = false,
            )
            every { getWalletsUseCase() } returns flowOf(listOf(wallet, singleCurrencyWallet))

            // Act
            val actual = loadState()

            // Assert
            assertThat(actual).isInstanceOf(PortfolioBlockUM.Content::class.java)
            coVerify(exactly = 0) { getVariant() }
        }

    @Test
    fun `GIVEN no portfolios on device WHEN loaded THEN unsupported without reading the experiment`() = runTest {
        // Arrange
        givenToggle(isEnabled = true)
        every { multiAccountStatusListSupplier() } returns flowOf(emptyList())

        // Act
        val actual = loadState()

        // Assert
        assertThat(actual).isInstanceOf(PortfolioBlockUM.Unsupported::class.java)
        coVerify(exactly = 0) { getVariant() }
    }

    @Test
    fun `GIVEN balance only in a locked wallet WHEN loaded THEN get token instead of swap`() = runTest {
        // Arrange
        givenToggle(isEnabled = true)
        givenHoldings(listOf(status(BigDecimal.ONE)))
        val lockedWallet = wallet.copy(
            scanResponse = wallet.scanResponse.copy(card = wallet.scanResponse.card.copy(wallets = emptyList())),
        )
        every { getUserWalletUseCase.invokeFlow(WALLET_ID) } returns flowOf(lockedWallet.right())

        // Act
        val actual = loadState()

        // Assert
        assertThat(actual).isInstanceOf(PortfolioBlockUM.GetToken::class.java)
    }

    @Test
    fun `GIVEN balance in unlocked and locked wallets WHEN loaded THEN funded total counts unlocked wallets only`() =
        runTest {
            // Arrange
            givenToggle(isEnabled = true)
            val lockedWallet = wallet.copy(
                walletId = LOCKED_WALLET_ID,
                scanResponse = wallet.scanResponse.copy(card = wallet.scanResponse.card.copy(wallets = emptyList())),
            )
            every { getUserWalletUseCase.invokeFlow(LOCKED_WALLET_ID) } returns flowOf(lockedWallet.right())
            givenHoldings(listOf(status(BigDecimal.ONE)))
            val expected = (loadState() as PortfolioBlockUM.Funded).totalBalance
            givenHoldings(
                WALLET_ID to listOf(status(BigDecimal.ONE)),
                LOCKED_WALLET_ID to listOf(status(BigDecimal.TEN)),
            )

            // Act
            val actual = loadState() as PortfolioBlockUM.Funded

            // Assert
            assertThat(actual.totalBalance).isEqualTo(expected)
        }

    @Test
    fun `GIVEN the block rebuilt several times WHEN loaded THEN the experiment is read once`() = runTest {
        // Arrange
        givenToggle(isEnabled = true)
        givenHoldings(listOf(status(BigDecimal.ONE)))
        every { getBalanceHidingSettingsUseCase.isBalanceHidden() } returns flowOf(false, true, false)

        // Act
        loadState()

        // Assert
        coVerify(exactly = 1) { getVariant() }
    }

    @Test
    fun `GIVEN funded token WHEN swap clicked THEN portfolio swap event is sent`() = runTest {
        // Arrange
        givenToggle(isEnabled = true)
        givenHoldings(listOf(status(BigDecimal.ONE)))
        coEvery { swapSourceResolver.resolve(any()) } returns null
        val model = createModel()
        model.setTokenNetworks(listOf(mockk()))
        advanceUntilIdle()
        val state = model.state.value as PortfolioBlockUM.Funded

        // Act
        state.action.onClick()
        advanceUntilIdle()

        // Assert
        val expected = MarketDetailsAnalyticsEvent.EventBuilder(token).portfolioSwapClicked()
        verify(exactly = 1) { analyticsEventHandler.send(expected) }
        model.onDestroy()
    }

    private fun TestScope.loadState(): PortfolioBlockUM {
        val model = createModel()
        model.setTokenNetworks(listOf(mockk()))
        advanceUntilIdle()
        val state = model.state.value
        model.onDestroy()
        return state
    }

    private fun TestScope.createModel() = PortfolioBlockModel(
        dispatchers = createTestingCoroutineDispatcherProvider(),
        paramsContainer = MutableParamsContainer(
            PortfolioBlockComponent.PortfolioBlockModelParams(token = token, parentRouter = parentRouter),
        ),
        allAccountSupplier = multiAccountStatusListSupplier,
        getUserWalletUseCase = getUserWalletUseCase,
        getSelectedAppCurrencyUseCase = getSelectedAppCurrencyUseCase,
        getBalanceHidingSettingsUseCase = getBalanceHidingSettingsUseCase,
        getWalletsUseCase = getWalletsUseCase,
        swapSourceResolver = swapSourceResolver,
        swapSupportResolver = swapSupportResolver,
        router = mockk<Router>(),
        messageSender = mockk<UiMessageSender>(),
        analyticsEventHandler = analyticsEventHandler,
        feedFeatureToggles = feedFeatureToggles,
        getMarketsAddFundsButtonVariant = getVariant,
    )

    private fun givenToggle(isEnabled: Boolean) {
        every { feedFeatureToggles.isGetAndSwapPortfolioBlockEnabled } returns isEnabled
    }

    private fun givenHoldings(statuses: List<CryptoCurrencyStatus>) {
        givenHoldings(WALLET_ID to statuses)
    }

    private fun givenHoldings(vararg holdingsByWallet: Pair<UserWalletId, List<CryptoCurrencyStatus>>) {
        val accountStatusLists = holdingsByWallet.map { (walletId, statuses) ->
            val portfolio: AccountStatus.CryptoPortfolio = mockk {
                every { tokenList.flattenCurrencies() } returns statuses
            }
            mockk<AccountStatusList> {
                every { userWalletId } returns walletId
                every { accountStatuses } returns listOf(portfolio)
            }
        }
        every { multiAccountStatusListSupplier() } returns flowOf(accountStatusLists)
    }

    private fun status(amount: BigDecimal) = CryptoCurrencyStatus(
        currency = ethereum,
        value = CryptoCurrencyStatus.Loaded(
            amount = amount,
            fiatAmount = amount,
            fiatRate = BigDecimal.ONE,
            priceChange = BigDecimal.ZERO,
            hasCurrentNetworkTransactions = false,
            pendingTransactions = emptySet(),
            networkAddress = mockk(relaxed = true),
            sources = CryptoCurrencyStatus.Sources(),
        ),
    )

    internal data class StateModel(
        val name: String,
        val isGetAndSwapEnabled: Boolean,
        val holdings: List<CryptoCurrencyStatus>,
        val expected: KClass<out PortfolioBlockUM>,
        val variant: MarketsAddFundsButtonVariant = MarketsAddFundsButtonVariant.TREATMENT,
        val swapSupport: SwapSupport = SwapSupport.SUPPORTED,
    ) {
        override fun toString(): String = name
    }

    internal data class FundedActionModel(
        val name: String,
        val swapSupport: SwapSupport,
        val expected: KClass<out PortfolioBlockUM.FundedAction>,
    ) {
        override fun toString(): String = name
    }

    private companion object {
        val WALLET_ID = UserWalletId("01")
        val LOCKED_WALLET_ID = UserWalletId("03")
    }
}