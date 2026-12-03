package com.tangem.features.swap.v2.impl.amount.model

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Blockchain
import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.tangem.common.test.domain.wallet.MockUserWalletFactory
import com.tangem.common.ui.amountScreen.models.AmountState
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.ui.extensions.TextReference
import com.tangem.domain.appcurrency.GetSelectedAppCurrencyUseCase
import com.tangem.domain.appcurrency.model.AppCurrency
import com.tangem.domain.express.models.ExpressError
import com.tangem.domain.express.models.ExpressRateType
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.network.NetworkAddress
import com.tangem.domain.quotes.GetCurrencyUSDQuoteUseCase
import com.tangem.domain.settings.usercountry.GetUserCountryUseCase
import com.tangem.domain.settings.usercountry.models.UserCountry
import com.tangem.domain.swap.models.SwapCryptoCurrency
import com.tangem.domain.swap.models.SwapCurrencies
import com.tangem.domain.swap.models.SwapCurrenciesGroup
import com.tangem.domain.swap.models.SwapDirection
import com.tangem.domain.swap.models.SwapQuoteModel
import com.tangem.domain.swap.usecase.GetSwapQuoteUseCase
import com.tangem.domain.swap.usecase.SelectInitialPairUseCase
import com.tangem.domain.tokens.GetMinimumTransactionAmountSyncUseCase
import com.tangem.domain.wallets.usecase.GetWalletsUseCase
import com.tangem.features.swap.v2.impl.amount.DefaultSwapAmountUpdateTrigger
import com.tangem.features.swap.v2.impl.amount.SwapAmountComponent
import com.tangem.features.swap.v2.impl.amount.SwapAmountComponentParams
import com.tangem.features.swap.v2.impl.amount.entity.SwapAmountFieldUM
import com.tangem.features.swap.v2.impl.amount.entity.SwapAmountUM
import com.tangem.features.swap.v2.impl.amount.store.SwapBestRateAnimationStore
import com.tangem.features.swap.v2.impl.choosetoken.fromSupported.DefaultSwapChooseTokenNetworkTrigger
import com.tangem.features.swap.v2.impl.sendviaswap.SendWithSwapRoute
import com.tangem.features.swap.v2.impl.sendviaswap.confirm.model.expressProvider
import com.tangem.features.send.api.analytics.CommonSendAnalyticEvents
import com.tangem.features.send.api.subcomponents.feeSelector.FeeSelectorReloadTrigger
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.TestScope
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.math.BigDecimal

@OptIn(ExperimentalCoroutinesApi::class)
internal class SwapAmountModelTest {

    private val getMinimumTransactionAmountSyncUseCase: GetMinimumTransactionAmountSyncUseCase = mockk()
    private val selectInitialPairUseCase: SelectInitialPairUseCase = mockk()
    private val getSwapQuoteUseCase: GetSwapQuoteUseCase = mockk()
    private val getSelectedAppCurrencyUseCase: GetSelectedAppCurrencyUseCase = mockk()
    private val getUserCountryUseCase: GetUserCountryUseCase = mockk()
    private val swapBestRateAnimationStore: SwapBestRateAnimationStore = mockk()
    private val getWalletsUseCase: GetWalletsUseCase = mockk()
    private val getCurrencyUSDQuoteUseCase: GetCurrencyUSDQuoteUseCase = mockk()
    private val callback: SwapAmountComponent.ModelCallback = mockk(relaxed = true)
    private val feeSelectorReloadTrigger: FeeSelectorReloadTrigger = mockk(relaxed = true)

    private val currencyFactory = MockCryptoCurrencyFactory()
    private val userWallet = MockUserWalletFactory.create()
    private val bitcoinStatus = loadedStatus(currencyFactory.createCoin(Blockchain.Bitcoin))
    private val ethereumStatus = loadedStatus(currencyFactory.createCoin(Blockchain.Ethereum))
    private val ethereumSwapCurrency = SwapCryptoCurrency(
        currencyStatus = ethereumStatus,
        providers = listOf(expressProvider().copy(rateTypes = listOf(ExpressRateType.Float))),
    )
    private val swapCurrencies = SwapCurrencies(
        fromGroup = SwapCurrenciesGroup(
            available = listOf(ethereumSwapCurrency),
            unavailable = emptyList(),
            isAfterSearch = false,
        ),
        toGroup = SwapCurrenciesGroup(available = emptyList(), unavailable = emptyList(), isAfterSearch = false),
    )

    private val swapAmountUpdateTrigger = DefaultSwapAmountUpdateTrigger()
    private val swapChooseTokenNetworkTrigger = DefaultSwapChooseTokenNetworkTrigger()

    /** Keeps `initCurrencies` suspended, as a slow wallet-manager creation does on device. */
    private var minimumAmountResult = CompletableDeferred<Either<Throwable, BigDecimal?>>()

    @BeforeEach
    fun setUp() {
        clearMocks(
            getMinimumTransactionAmountSyncUseCase,
            selectInitialPairUseCase,
            getSwapQuoteUseCase,
            getSelectedAppCurrencyUseCase,
            getUserCountryUseCase,
            swapBestRateAnimationStore,
            getWalletsUseCase,
            getCurrencyUSDQuoteUseCase,
            callback,
            feeSelectorReloadTrigger,
        )
        minimumAmountResult = CompletableDeferred()
        coEvery { getMinimumTransactionAmountSyncUseCase(any(), any()) } coAnswers { minimumAmountResult.await() }
        coEvery { selectInitialPairUseCase(any(), any(), any(), any(), any()) } returns ethereumSwapCurrency
        coEvery {
            getSwapQuoteUseCase(any(), any(), any(), any(), any(), any(), any())
        } returns ExpressError.UnknownError().left()
        coEvery { getSelectedAppCurrencyUseCase.invokeSync() } returns AppCurrency.Default.right()
        every { getUserCountryUseCase.invokeSync() } returns UserCountry.fromDeviceLocale().right()
        coEvery { swapBestRateAnimationStore.getSyncOrNull() } returns false
        every { getWalletsUseCase.invokeSync() } returns listOf(userWallet)
        coEvery { getCurrencyUSDQuoteUseCase(any()) } returns BigDecimal.ONE
    }

    /**
     * Driven by a hand-held scheduler instead of `runTest`: the model's quote polling is an endless
     * `PeriodicTask` loop, and `runTest`'s terminal `advanceUntilIdle()` would spin it forever.
     */
    @Test
    fun `GIVEN amount handed off while state is Empty WHEN receive token selected THEN amount applied and quoted`() {
        // Arrange
        val scheduler = TestCoroutineScheduler()
        val scope = TestScope(StandardTestDispatcher(scheduler))
        val model = createModel(testScope = scope)
        scheduler.runCurrent()

        // Act
        scope.launch {
            swapChooseTokenNetworkTrigger.trigger(
                swapCurrencies = swapCurrencies,
                cryptoCurrency = ethereumStatus.currency,
                shouldResetNavigation = false,
            )
        }
        scheduler.runCurrent()
        scope.launch {
            swapAmountUpdateTrigger.triggerUpdateAmount(amountValue = "0.001", isEnterInFiatSelected = false)
        }
        scheduler.runCurrent()
        minimumAmountResult.complete(BigDecimal.ZERO.right())
        scheduler.runCurrent()

        // Assert
        assertThat(model.uiState.value.enteredPrimaryAmount()).isEqualTo("0.001")
        coVerify(exactly = 1) {
            getSwapQuoteUseCase(
                userWallet = any(),
                fromCryptoCurrency = bitcoinStatus.currency,
                toCryptoCurrency = ethereumStatus.currency,
                amount = match { it.compareTo(BigDecimal("0.001")) == 0 },
                amountType = any(),
                rateType = any(),
                provider = any(),
            )
        }
        model.onDestroy()
    }

    @Test
    fun `GIVEN fee-adjusted quote WHEN amount changed and changed back THEN the quote does not come back`() {
        // Arrange
        val scheduler = TestCoroutineScheduler()
        val scope = TestScope(StandardTestDispatcher(scheduler))
        val model = createModel(testScope = scope)
        scheduler.runCurrent()
        scope.launch {
            swapChooseTokenNetworkTrigger.trigger(
                swapCurrencies = swapCurrencies,
                cryptoCurrency = ethereumStatus.currency,
                shouldResetNavigation = false,
            )
        }
        scheduler.runCurrent()
        model.enterAmount(scope, scheduler, value = "0.001")
        minimumAmountResult.complete(BigDecimal.ZERO.right())
        scheduler.runCurrent()
        val content = model.uiState.value as SwapAmountUM.Content
        model.updateState(
            content.copy(
                feeAdjustedQuote = SwapAmountUM.FeeAdjustedQuote(
                    key = requireNotNull(content.feeAdjustedQuoteKey),
                    amount = BigDecimal("0.0009"),
                ),
            ),
        )

        // Act
        model.enterAmount(scope, scheduler, value = "0.002")
        model.enterAmount(scope, scheduler, value = "0.001")

        // Assert
        assertThat((model.uiState.value as SwapAmountUM.Content).feeAdjustedQuote).isNull()
        model.onDestroy()
    }

    @Test
    fun `GIVEN confirm amount block WHEN fee-adjusted quote triggered THEN the cut is quoted AND the fee selector kept`() {
        // Arrange
        val scheduler = TestCoroutineScheduler()
        val scope = TestScope(StandardTestDispatcher(scheduler))
        val amountScreen = createModel(testScope = scope)
        scheduler.runCurrent()
        scope.launch {
            swapChooseTokenNetworkTrigger.trigger(
                swapCurrencies = swapCurrencies,
                cryptoCurrency = ethereumStatus.currency,
                shouldResetNavigation = false,
            )
        }
        scheduler.runCurrent()
        amountScreen.enterAmount(scope, scheduler, value = "0.001")
        minimumAmountResult.complete(BigDecimal.ZERO.right())
        scheduler.runCurrent()
        val block = createModel(testScope = scope, params = amountBlockParams(amountScreen.uiState.value))
        block.onStart()
        scheduler.runCurrent()
        clearMocks(feeSelectorReloadTrigger, getSwapQuoteUseCase, answers = false)

        // Act
        scope.launch { swapAmountUpdateTrigger.triggerFeeAdjustedQuote(BigDecimal("0.0009")) }
        scheduler.runCurrent()

        // Assert
        coVerify(exactly = 1) {
            getSwapQuoteUseCase(
                userWallet = any(),
                fromCryptoCurrency = bitcoinStatus.currency,
                toCryptoCurrency = ethereumStatus.currency,
                amount = match { it.compareTo(BigDecimal("0.0009")) == 0 },
                amountType = any(),
                rateType = any(),
                provider = any(),
            )
        }
        coVerify(exactly = 0) { feeSelectorReloadTrigger.triggerLoadingState() }
        coVerify(exactly = 0) { feeSelectorReloadTrigger.triggerUpdate(any()) }
        block.onDestroy()
        amountScreen.onDestroy()
    }

    @Test
    fun `GIVEN fee-adjusted quote loaded WHEN the next quote tick runs THEN the fee is reloaded`() {
        // Arrange
        val scheduler = TestCoroutineScheduler()
        val scope = TestScope(StandardTestDispatcher(scheduler))
        val amountScreen = createModel(testScope = scope)
        scheduler.runCurrent()
        scope.launch {
            swapChooseTokenNetworkTrigger.trigger(
                swapCurrencies = swapCurrencies,
                cryptoCurrency = ethereumStatus.currency,
                shouldResetNavigation = false,
            )
        }
        scheduler.runCurrent()
        amountScreen.enterAmount(scope, scheduler, value = "0.001")
        minimumAmountResult.complete(BigDecimal.ZERO.right())
        scheduler.runCurrent()
        val block = createModel(testScope = scope, params = amountBlockParams(amountScreen.uiState.value))
        block.onStart()
        scheduler.runCurrent()
        amountScreen.onDestroy()
        scope.launch { swapAmountUpdateTrigger.triggerFeeAdjustedQuote(BigDecimal("0.0009")) }
        scheduler.runCurrent()
        clearMocks(feeSelectorReloadTrigger, answers = false)

        // Act
        scheduler.advanceTimeBy(QUOTES_UPDATE_DELAY_MS + 1)
        scheduler.runCurrent()

        // Assert
        coVerify(exactly = 1) { feeSelectorReloadTrigger.triggerUpdate(any()) }
        block.onDestroy()
    }

    @Test
    fun `GIVEN stopped confirm block WHEN fee-adjusted quote triggered THEN the cut is quoted only once started`() {
        // Arrange
        val scheduler = TestCoroutineScheduler()
        val scope = TestScope(StandardTestDispatcher(scheduler))
        val amountScreen = createModel(testScope = scope)
        scheduler.runCurrent()
        scope.launch {
            swapChooseTokenNetworkTrigger.trigger(
                swapCurrencies = swapCurrencies,
                cryptoCurrency = ethereumStatus.currency,
                shouldResetNavigation = false,
            )
        }
        scheduler.runCurrent()
        amountScreen.enterAmount(scope, scheduler, value = "0.001")
        minimumAmountResult.complete(BigDecimal.ZERO.right())
        scheduler.runCurrent()
        val block = createModel(testScope = scope, params = amountBlockParams(amountScreen.uiState.value))
        scheduler.runCurrent()
        amountScreen.onDestroy()
        clearMocks(getSwapQuoteUseCase, answers = false)

        // Act
        scope.launch { swapAmountUpdateTrigger.triggerFeeAdjustedQuote(BigDecimal("0.0009")) }
        scheduler.runCurrent()
        block.onStart()
        scheduler.advanceTimeBy(BLOCK_INITIAL_QUOTE_DELAY_MS + 1)
        scheduler.runCurrent()

        // Assert
        coVerify(exactly = 1) {
            getSwapQuoteUseCase(
                userWallet = any(),
                fromCryptoCurrency = any(),
                toCryptoCurrency = any(),
                amount = match { it.compareTo(BigDecimal("0.0009")) == 0 },
                amountType = any(),
                rateType = any(),
                provider = any(),
            )
        }
        block.onDestroy()
    }

    @Test
    fun `GIVEN cut quote in flight WHEN state replaced by an edit THEN the quote does not overwrite the edited amount`() {
        // Arrange
        val scheduler = TestCoroutineScheduler()
        val scope = TestScope(StandardTestDispatcher(scheduler))
        val amountScreen = createModel(testScope = scope)
        scheduler.runCurrent()
        scope.launch {
            swapChooseTokenNetworkTrigger.trigger(
                swapCurrencies = swapCurrencies,
                cryptoCurrency = ethereumStatus.currency,
                shouldResetNavigation = false,
            )
        }
        scheduler.runCurrent()
        amountScreen.enterAmount(scope, scheduler, value = "0.001")
        minimumAmountResult.complete(BigDecimal.ZERO.right())
        scheduler.runCurrent()
        val block = createModel(testScope = scope, params = amountBlockParams(amountScreen.uiState.value))
        block.onStart()
        scheduler.runCurrent()
        amountScreen.enterAmount(scope, scheduler, value = "0.0005")
        val editedState = amountScreen.uiState.value
        amountScreen.onDestroy()
        val cutQuote = CompletableDeferred<SwapQuoteModel>()
        coEvery {
            getSwapQuoteUseCase(any(), any(), any(), any(), any(), any(), any())
        } coAnswers { cutQuote.await().right() }
        scope.launch { swapAmountUpdateTrigger.triggerFeeAdjustedQuote(BigDecimal("0.0009")) }
        scheduler.runCurrent()

        // Act
        block.updateState(editedState)
        cutQuote.complete(
            SwapQuoteModel(
                provider = expressProvider().copy(rateTypes = listOf(ExpressRateType.Float)),
                toTokenAmount = BigDecimal.ONE,
                fromTokenAmount = BigDecimal("0.0009"),
                allowanceContract = null,
            ),
        )
        scheduler.runCurrent()

        // Assert
        val enteredAmount = (block.uiState.value as SwapAmountUM.Content).enteredFromAmount
        assertThat(enteredAmount?.compareTo(BigDecimal("0.0005"))).isEqualTo(0)
        block.onDestroy()
    }

    private fun SwapAmountModel.enterAmount(scope: TestScope, scheduler: TestCoroutineScheduler, value: String) {
        scope.launch { swapAmountUpdateTrigger.triggerUpdateAmount(amountValue = value, isEnterInFiatSelected = false) }
        scheduler.advanceTimeBy(AMOUNT_DEBOUNCE_MS + 1)
        scheduler.runCurrent()
    }

    private fun SwapAmountUM.enteredPrimaryAmount(): String? {
        val field = (primaryAmount as? SwapAmountFieldUM.Content)?.amountField as? AmountState.Data
        return field?.amountTextField?.value
    }

    private fun createModel(
        testScope: TestScope,
        params: SwapAmountComponentParams = amountScreenParams(),
    ): SwapAmountModel {
        return SwapAmountModel(
            paramsContainer = MutableParamsContainer(params),
            dispatchers = testScope.createTestingCoroutineDispatcherProvider(),
            getMinimumTransactionAmountSyncUseCase = getMinimumTransactionAmountSyncUseCase,
            selectInitialPairUseCase = selectInitialPairUseCase,
            getSwapQuoteUseCase = getSwapQuoteUseCase,
            swapChooseTokenNetworkListener = swapChooseTokenNetworkTrigger,
            getAllowanceInfoUseCase = mockk(),
            getSelectedAppCurrencyUseCase = getSelectedAppCurrencyUseCase,
            getUserCountryUseCase = getUserCountryUseCase,
            swapBestRateAnimationStore = swapBestRateAnimationStore,
            router = mockk(relaxed = true),
            swapAmountAlertFactory = mockk(relaxed = true),
            swapAlertFactory = mockk(relaxed = true),
            swapAmountUpdateListener = swapAmountUpdateTrigger,
            swapAmountReduceListener = swapAmountUpdateTrigger,
            feeSelectorReloadTrigger = feeSelectorReloadTrigger,
            shouldShowNotificationUseCase = mockk(),
            analyticsEventHandler = mockk(relaxed = true),
            getWalletsUseCase = getWalletsUseCase,
            getCurrencyUSDQuoteUseCase = getCurrencyUSDQuoteUseCase,
            sendWithSwapFeatureToggles = mockk { every { isSwapLiquidityImpactEnabled } returns false },
        )
    }

    private fun amountScreenParams() = SwapAmountComponentParams.AmountParams(
        amountUM = SwapAmountUM.Empty(swapDirection = SwapDirection.Direct),
        analyticsCategoryName = CommonSendAnalyticEvents.SEND_CATEGORY,
        userWallet = userWallet,
        isBalanceHidingFlow = MutableStateFlow(false),
        swapDirection = SwapDirection.Direct,
        primaryCryptoCurrencyStatusFlow = MutableStateFlow(bitcoinStatus),
        secondaryCryptoCurrency = null,
        analyticsSendSource = CommonSendAnalyticEvents.CommonSendSource.SendWithSwap,
        accountFlow = MutableStateFlow(null),
        isAccountModeFlow = MutableStateFlow(false),
        title = TextReference.EMPTY,
        callback = callback,
        route = SendWithSwapRoute.Amount(isEditMode = false),
        filterProviderTypes = emptyList(),
        hiddenProviderIdsFlow = MutableStateFlow(emptySet()),
        onCloseFlow = {},
    )

    private fun amountBlockParams(amountUM: SwapAmountUM) = SwapAmountComponentParams.AmountBlockParams(
        amountUM = amountUM,
        analyticsCategoryName = CommonSendAnalyticEvents.SEND_CATEGORY,
        userWallet = userWallet,
        isBalanceHidingFlow = MutableStateFlow(false),
        swapDirection = SwapDirection.Direct,
        primaryCryptoCurrencyStatusFlow = MutableStateFlow(bitcoinStatus),
        secondaryCryptoCurrency = ethereumStatus.currency,
        analyticsSendSource = CommonSendAnalyticEvents.CommonSendSource.SendWithSwap,
        accountFlow = MutableStateFlow(null),
        isAccountModeFlow = MutableStateFlow(false),
        hiddenProviderIdsFlow = MutableStateFlow(emptySet()),
        onCloseFlow = {},
        blockClickEnableFlow = MutableStateFlow(true),
    )

    private fun loadedStatus(currency: CryptoCurrency): CryptoCurrencyStatus = CryptoCurrencyStatus(
        currency = currency,
        value = CryptoCurrencyStatus.Loaded(
            amount = BigDecimal.ONE,
            fiatAmount = BigDecimal.ONE,
            fiatRate = BigDecimal.ONE,
            priceChange = BigDecimal.ZERO,
            yieldSupplyStatus = null,
            hasCurrentNetworkTransactions = false,
            pendingTransactions = emptySet(),
            networkAddress = NetworkAddress.Single(
                NetworkAddress.Address(value = "address", type = NetworkAddress.Address.Type.Primary),
            ),
            sources = CryptoCurrencyStatus.Sources(),
        ),
    )

    private companion object {
        const val AMOUNT_DEBOUNCE_MS = 500L
        const val QUOTES_UPDATE_DELAY_MS = 10_000L
        const val BLOCK_INITIAL_QUOTE_DELAY_MS = 1_000L
    }
}