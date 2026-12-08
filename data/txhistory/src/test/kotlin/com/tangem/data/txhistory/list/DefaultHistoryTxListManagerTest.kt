package com.tangem.data.txhistory.list

import arrow.core.Either
import arrow.core.none
import arrow.core.right
import arrow.core.some
import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.api.AnalyticsExceptionHandler
import com.tangem.core.local.connection.NetworkConnectionManager
import com.tangem.data.txhistory.list.chain.Action
import com.tangem.data.txhistory.list.chain.BsdkOnChainHistory
import com.tangem.data.txhistory.list.chain.IndexTableOnChainHistory
import com.tangem.data.txhistory.list.chain.TangemPayOnChainHistory
import com.tangem.domain.account.status.model.AccountCryptoCurrencyStatus
import com.tangem.domain.account.status.usecase.GetAccountCurrencyStatusUseCase
import com.tangem.domain.express.ExpressServiceFetcher
import com.tangem.domain.express.models.ExpressAsset
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.domain.models.account.MoneyAccountStatusValue
import com.tangem.domain.models.account.PaymentAccountStatusValue
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.moneyaccount.flow.MoneyAccountStatusSupplier
import com.tangem.domain.tangempay.flow.PaymentAccountStatusSupplier
import com.tangem.domain.txhistory.list.HistoryTxListManager.HistorySources
import com.tangem.domain.txhistory.list.HistoryTxListManager.HistoryState
import com.tangem.domain.txhistory.list.HistoryTxListManager.OnChainSource
import com.tangem.domain.txhistory.model.JointOperationTx
import com.tangem.domain.txhistory.model.OnChainTx
import com.tangem.domain.txhistory.model.TxHistoryInfo
import com.tangem.domain.txhistory.models.TxHistoryStateError
import com.tangem.domain.txhistory.repository.TxHistoryRepositoryV2
import com.tangem.domain.txhistory.usecase.GetTxHistoryItemsCountUseCase
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.getEmittedValues
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource

/**
 * Verifies the orchestration in [DefaultHistoryTxListManager]: which on-chain backbone is chosen, availability gating,
 * the universal state sequence (initial load → error → retry → content), analytics on unexpected failures, and
 * forwarding of external actions to the chosen backbone. The backbones themselves are stubbed (tested separately).
 */
@OptIn(ExperimentalCoroutinesApi::class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class DefaultHistoryTxListManagerTest {

    private val userWalletId = UserWalletId(stringValue = "01")
    private val currency = mockk<CryptoCurrency>(relaxed = true)

    private val expressServiceFetcher = mockk<ExpressServiceFetcher>()
    private val paymentAccountStatusSupplier = mockk<PaymentAccountStatusSupplier>()
    private val moneyAccountStatusSupplier = mockk<MoneyAccountStatusSupplier>()
    private val getAccountCurrencyStatusUseCase = mockk<GetAccountCurrencyStatusUseCase>()
    private val txHistoryItemsCountUseCase = mockk<GetTxHistoryItemsCountUseCase>()
    private val analyticsExceptionHandler = mockk<AnalyticsExceptionHandler>(relaxed = true)
    private val txHistoryRepositoryV2 = mockk<TxHistoryRepositoryV2>()
    private val networkConnectionManager = mockk<NetworkConnectionManager>()

    private val bsdk = mockk<BsdkOnChainHistory>(relaxed = true)
    private val tangemPay = mockk<TangemPayOnChainHistory>(relaxed = true)
    private val indexTable = mockk<IndexTableOnChainHistory>(relaxed = true)
    private val bsdkFactory = mockk<BsdkOnChainHistory.Factory>()
    private val tangemPayFactory = mockk<TangemPayOnChainHistory.Factory>()
    private val indexTableFactory = mockk<IndexTableOnChainHistory.Factory>()

    @BeforeEach
    fun setup() {
        clearMocks(
            expressServiceFetcher,
            paymentAccountStatusSupplier,
            moneyAccountStatusSupplier,
            getAccountCurrencyStatusUseCase,
            txHistoryItemsCountUseCase,
            analyticsExceptionHandler,
            txHistoryRepositoryV2,
            networkConnectionManager,
            bsdk,
            tangemPay,
            indexTable,
            bsdkFactory,
            tangemPayFactory,
            indexTableFactory,
        )
        every { networkConnectionManager.isOnlineSync } returns true
        every { bsdkFactory.create(any()) } returns bsdk
        every { tangemPayFactory.create(any()) } returns tangemPay
        every { indexTableFactory.create(any()) } returns indexTable
        every { bsdk.history() } returns emptyFlow()
        every { tangemPay.history() } returns emptyFlow()
        every { indexTable.history() } returns emptyFlow()

        // Defaults: not a crypto portfolio, not a money account, not a payment account, express available.
        coEvery { getAccountCurrencyStatusUseCase.invokeSync(any<UserWalletId>(), any<CryptoCurrency>()) } returns none()
        coEvery {
            moneyAccountStatusSupplier.getSyncOrNull(any<UserWalletId>(), any<MoneyAccountCurrency>())
        } returns null
        coEvery { paymentAccountStatusSupplier.getSyncOrNull(any<UserWalletId>()) } returns null
        coEvery { txHistoryItemsCountUseCase(any(), any()) } returns 5.right()
        coEvery { expressServiceFetcher.getOrFetch(any(), any()) } returns asset(exchange = true, onramp = false).right()
    }

    // region source resolution

    @ParameterizedTest
    @ProvideTestModels
    fun resolveOnChainSource(model: ResolutionModel) = runTest {
        // Arrange
        coEvery { getAccountCurrencyStatusUseCase.invokeSync(any<UserWalletId>(), any<CryptoCurrency>()) } returns
            if (model.isCryptoPortfolio) mockk<AccountCryptoCurrencyStatus>().some() else none()
        model.itemsCount?.let { coEvery { txHistoryItemsCountUseCase(any(), any()) } returns it }
        if (model.isMoneyAccount) {
            coEvery { moneyAccountStatusSupplier.getSyncOrNull(any(), model.moneyAccountCurrency) } returns
                moneyAccountStatusHoldingCurrency(model.moneyAccountCurrency)
        }
        coEvery { paymentAccountStatusSupplier.getSyncOrNull(any<UserWalletId>()) } returns
            if (model.isPayment) paymentAccountStatusHoldingCurrency() else null
        every { networkConnectionManager.isOnlineSync } returns model.isOnline

        // Act
        val scope = runManager(shouldUseCacheWhenOffline = model.shouldUseCacheWhenOffline)

        // Assert
        verify(exactly = if (model.expected == OnChainSource.BSDK) 1 else 0) {
            bsdkFactory.create(match { it.shouldUseCacheWhenOffline == model.shouldUseCacheWhenOffline })
        }
        verify(exactly = if (model.expected == OnChainSource.TangemPay) 1 else 0) { tangemPayFactory.create(any()) }
        verify(exactly = if (model.expected == OnChainSource.IndexTable) 1 else 0) { indexTableFactory.create(any()) }
        scope.cancel()
    }

    private fun provideTestModels() = listOf(
        ResolutionModel(
            name = "crypto portfolio with tx history",
            isCryptoPortfolio = true,
            itemsCount = 5.right(),
            expected = OnChainSource.BSDK,
        ),
        ResolutionModel(
            name = "crypto portfolio with empty tx history",
            isCryptoPortfolio = true,
            itemsCount = Either.Left(TxHistoryStateError.EmptyTxHistories()),
            expected = OnChainSource.BSDK,
        ),
        ResolutionModel(
            name = "crypto portfolio without tx history support",
            isCryptoPortfolio = true,
            itemsCount = Either.Left(TxHistoryStateError.TxHistoryNotImplemented()),
            expected = OnChainSource.IndexTable,
        ),
        ResolutionModel(
            name = "money account with tx history",
            isCryptoPortfolio = false,
            isMoneyAccount = true,
            itemsCount = 5.right(),
            expected = OnChainSource.BSDK,
        ),
        ResolutionModel(
            name = "eur money account with tx history",
            isCryptoPortfolio = false,
            isMoneyAccount = true,
            moneyAccountCurrency = MoneyAccountCurrency.EUR,
            itemsCount = 5.right(),
            expected = OnChainSource.BSDK,
        ),
        ResolutionModel(
            name = "money account with empty tx history",
            isCryptoPortfolio = false,
            isMoneyAccount = true,
            itemsCount = Either.Left(TxHistoryStateError.EmptyTxHistories()),
            expected = OnChainSource.BSDK,
        ),
        ResolutionModel(
            name = "money account without tx history support",
            isCryptoPortfolio = false,
            isMoneyAccount = true,
            itemsCount = Either.Left(TxHistoryStateError.TxHistoryNotImplemented()),
            expected = OnChainSource.IndexTable,
        ),
        ResolutionModel(
            name = "money account with tx history and offline cache",
            isCryptoPortfolio = false,
            isMoneyAccount = true,
            itemsCount = 5.right(),
            shouldUseCacheWhenOffline = true,
            expected = OnChainSource.BSDK,
        ),
        ResolutionModel(
            name = "money account offline with offline cache",
            isCryptoPortfolio = false,
            isMoneyAccount = true,
            itemsCount = Either.Left(TxHistoryStateError.DataError(RuntimeException("offline"))),
            isOnline = false,
            shouldUseCacheWhenOffline = true,
            expected = OnChainSource.BSDK,
        ),
        ResolutionModel(
            name = "payment account",
            isCryptoPortfolio = false,
            isPayment = true,
            expected = OnChainSource.TangemPay,
        ),
        ResolutionModel(
            name = "neither crypto nor payment",
            isCryptoPortfolio = false,
            isPayment = false,
            expected = OnChainSource.IndexTable,
        ),
    )

    @ParameterizedTest
    @MethodSource("provideCacheNotApplicableModels")
    fun `GIVEN items count fails WHEN offline cache not applicable THEN Error`(model: CacheNotApplicableModel) =
        runTest {
            // Arrange
            coEvery { moneyAccountStatusSupplier.getSyncOrNull(any(), MoneyAccountCurrency.USD) } returns
                moneyAccountStatusHoldingCurrency(MoneyAccountCurrency.USD)
            coEvery { txHistoryItemsCountUseCase(any(), any()) } returns
                Either.Left(TxHistoryStateError.DataError(RuntimeException("count")))
            every { networkConnectionManager.isOnlineSync } returns model.isOnline

            // Act
            val scope = CoroutineScope(StandardTestDispatcher(testScheduler))
            val states = getEmittedValues(createManager(scope, model.shouldUseCacheWhenOffline).state)
            advanceUntilIdle()

            // Assert
            assertThat(states.last()).isEqualTo(HistoryState.Error)
            verify(exactly = 0) { bsdkFactory.create(any()) }
            scope.cancel()
        }

    private fun provideCacheNotApplicableModels() = listOf(
        CacheNotApplicableModel(isOnline = true, shouldUseCacheWhenOffline = true),
        CacheNotApplicableModel(isOnline = false, shouldUseCacheWhenOffline = false),
    )

    // endregion

    // region availability

    @Test
    fun `GIVEN index-table source and express unavailable WHEN loading THEN Unavailable`() = runTest {
        // Arrange: no on-chain source and express not available → nothing to show.
        coEvery { expressServiceFetcher.getOrFetch(any(), any()) } returns asset(exchange = false, onramp = false).right()

        // Act
        val states: List<HistoryState>
        val scope = CoroutineScope(StandardTestDispatcher(testScheduler))
        val manager = createManager(scope)
        states = getEmittedValues(manager.state)
        advanceUntilIdle()

        // Assert
        assertThat(states.last()).isEqualTo(HistoryState.Unavailable)
        verify(exactly = 0) { indexTableFactory.create(any()) }
        scope.cancel()
    }

    @Test
    fun `GIVEN index-table source WHEN backbone is empty THEN Unavailable`() = runTest {
        // Arrange: express is available, but it has nothing to list and the blockchain has no history of its own.
        every { indexTable.history() } returns flowOf(HistoryState.Empty)

        // Act
        val scope = CoroutineScope(StandardTestDispatcher(testScheduler))
        val states = getEmittedValues(createManager(scope).state)
        advanceUntilIdle()

        // Assert
        assertThat(states.last()).isEqualTo(HistoryState.Unavailable)
        scope.cancel()
    }

    @Test
    fun `GIVEN bsdk source WHEN backbone is empty THEN Empty`() = runTest {
        // Arrange: the blockchain does have a history, it is simply still empty.
        coEvery { getAccountCurrencyStatusUseCase.invokeSync(any<UserWalletId>(), any<CryptoCurrency>()) } returns
            mockk<AccountCryptoCurrencyStatus>().some()
        every { bsdk.history() } returns flowOf(HistoryState.Empty)

        // Act
        val scope = CoroutineScope(StandardTestDispatcher(testScheduler))
        val states = getEmittedValues(createManager(scope).state)
        advanceUntilIdle()

        // Assert
        assertThat(states.last()).isEqualTo(HistoryState.Empty)
        scope.cancel()
    }

    // endregion

    // region state sequence

    @Test
    fun `GIVEN backbone emits content WHEN loading THEN Loading then Content`() = runTest {
        // Arrange: BSDK source that emits a single content page.
        coEvery { getAccountCurrencyStatusUseCase.invokeSync(any<UserWalletId>(), any<CryptoCurrency>()) } returns
            mockk<AccountCryptoCurrencyStatus>().some()
        every { bsdk.history() } returns flowOf(content())

        // Act
        val scope = CoroutineScope(StandardTestDispatcher(testScheduler))
        val states = getEmittedValues(createManager(scope).state)
        advanceUntilIdle()

        // Assert
        assertThat(states.first()).isEqualTo(HistoryState.Loading)
        assertThat(states.last()).isInstanceOf(HistoryState.Content::class.java)
        scope.cancel()
    }

    @Test
    fun `GIVEN express lookup throws WHEN loading THEN on-chain content still loads and exception reported`() = runTest {
        // Arrange: BSDK source resolves fine, the express asset lookup blows up instead of returning Either.
        coEvery { getAccountCurrencyStatusUseCase.invokeSync(any<UserWalletId>(), any<CryptoCurrency>()) } returns
            mockk<AccountCryptoCurrencyStatus>().some()
        coEvery { expressServiceFetcher.getOrFetch(any(), any()) } throws RuntimeException("express boom")
        every { bsdk.history() } returns flowOf(content())

        // Act
        val scope = CoroutineScope(StandardTestDispatcher(testScheduler))
        val manager = createManager(scope)
        val states = getEmittedValues(manager.state)
        val sources = getEmittedValues(manager.historySources)
        advanceUntilIdle()

        // Assert
        assertThat(states).containsExactly(HistoryState.Loading, content()).inOrder()
        assertThat(sources).containsExactly(
            HistorySources(
                onChainSource = OnChainSource.BSDK,
                isExchangeAvailable = false,
                isOnrampAvailable = false,
            ),
        )
        verify(exactly = 1) { analyticsExceptionHandler.sendException(any()) }
        scope.cancel()
    }

    @Test
    fun `GIVEN load fails WHEN retried from UI THEN Error then Loading then Content`() = runTest {
        // Arrange: first load throws (DataError), retry succeeds with a content page.
        coEvery { getAccountCurrencyStatusUseCase.invokeSync(any<UserWalletId>(), any<CryptoCurrency>()) } returns
            mockk<AccountCryptoCurrencyStatus>().some()
        coEvery { txHistoryItemsCountUseCase(any(), any()) } returnsMany listOf(
            Either.Left(TxHistoryStateError.DataError(RuntimeException("boom"))),
            5.right(),
        )
        every { bsdk.history() } returns flowOf(content())

        val scope = CoroutineScope(StandardTestDispatcher(testScheduler))
        val manager = createManager(scope)
        val states = getEmittedValues(manager.state)
        advanceUntilIdle()

        // Act: retry from the UI layer after the full-screen error.
        manager.reload()
        advanceUntilIdle()

        // Assert
        assertThat(states).containsExactly(
            HistoryState.Loading,
            HistoryState.Error,
            HistoryState.Loading,
            content(),
        ).inOrder()
        scope.cancel()
    }

    @Test
    fun `GIVEN backbone throws unexpectedly WHEN collecting THEN exception reported and pipeline recovers`() = runTest {
        // Arrange: BSDK source; the history flow throws once, then recovers on the retry.
        coEvery { getAccountCurrencyStatusUseCase.invokeSync(any<UserWalletId>(), any<CryptoCurrency>()) } returns
            mockk<AccountCryptoCurrencyStatus>().some()
        every { bsdk.history() } returnsMany listOf(
            flow { throw RuntimeException("stream boom") },
            flowOf(content()),
        )

        // Act
        val scope = CoroutineScope(StandardTestDispatcher(testScheduler))
        val states = getEmittedValues(createManager(scope).state)
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { analyticsExceptionHandler.sendException(any()) }
        assertThat(states.last()).isInstanceOf(HistoryState.Content::class.java)
        scope.cancel()
    }

    // endregion

    // region historySources & action forwarding

    @Test
    fun `GIVEN successful load WHEN observed THEN historySources emitted`() = runTest {
        coEvery { getAccountCurrencyStatusUseCase.invokeSync(any<UserWalletId>(), any<CryptoCurrency>()) } returns
            mockk<AccountCryptoCurrencyStatus>().some()
        coEvery { expressServiceFetcher.getOrFetch(any(), any()) } returns asset(exchange = true, onramp = false).right()
        every { bsdk.history() } returns MutableStateFlow(content())

        val scope = CoroutineScope(StandardTestDispatcher(testScheduler))
        val sources = getEmittedValues(createManager(scope).historySources)
        advanceUntilIdle()

        assertThat(sources).containsExactly(
            HistorySources(onChainSource = OnChainSource.BSDK, isExchangeAvailable = true, isOnrampAvailable = false),
        )
        scope.cancel()
    }

    @Test
    fun `GIVEN loaded backbone WHEN reload and loadMore THEN forwarded to the backbone`() = runTest {
        coEvery { getAccountCurrencyStatusUseCase.invokeSync(any<UserWalletId>(), any<CryptoCurrency>()) } returns
            mockk<AccountCryptoCurrencyStatus>().some()
        // Keep the backbone open so the forwarding collector stays active.
        every { bsdk.history() } returns MutableStateFlow(content())

        val scope = CoroutineScope(StandardTestDispatcher(testScheduler))
        val manager = createManager(scope)
        getEmittedValues(manager.state)
        advanceUntilIdle()

        // Act — the actions channel is rendezvous, so let each action be consumed before sending the next.
        manager.reload()
        advanceUntilIdle()
        manager.loadMore()
        advanceUntilIdle()

        // Assert
        verify { bsdk.sendAction(Action.Reload(shouldRefresh = true)) }
        verify { bsdk.sendAction(Action.LoadMore) }
        scope.cancel()
    }

    // endregion

    // region tx by id

    @Test
    fun `GIVEN opened on-chain row WHEN a joint operation claims it THEN the joint row is emitted`() = runTest {
        // Arrange
        coEvery { getAccountCurrencyStatusUseCase.invokeSync(any<UserWalletId>(), any<CryptoCurrency>()) } returns
            mockk<AccountCryptoCurrencyStatus>().some()
        val leg = mockk<OnChainTx.BSDK> { every { txId } returns "leg" }
        val joint = JointOperationTx.Transfer(
            operation = mockk { every { operationId } returns "op" },
            transfer = mockk(),
            txInfo = leg,
        )
        val history = MutableStateFlow<HistoryState>(content(leg))
        every { bsdk.history() } returns history
        val scope = CoroutineScope(StandardTestDispatcher(testScheduler))
        val manager = createManager(scope)
        getEmittedValues(manager.state)
        advanceUntilIdle()
        val emitted = getEmittedValues(manager.txHistoryItemFlow(txId = "leg"))
        advanceUntilIdle()

        // Act
        history.value = content(joint)
        advanceUntilIdle()

        // Assert
        assertThat(emitted).containsExactly(leg, joint).inOrder()
        scope.cancel()
    }

    // endregion

    private fun TestScope.runManager(shouldUseCacheWhenOffline: Boolean = false): CoroutineScope {
        val scope = CoroutineScope(StandardTestDispatcher(testScheduler))
        val manager = createManager(scope, shouldUseCacheWhenOffline)
        getEmittedValues(manager.state)
        advanceUntilIdle()
        return scope
    }

    private fun TestScope.createManager(
        modelScope: CoroutineScope,
        shouldUseCacheWhenOffline: Boolean = false,
    ) = DefaultHistoryTxListManager(
        dispatchers = testDispatchers(),
        expressServiceFetcher = expressServiceFetcher,
        paymentAccountStatusSupplier = paymentAccountStatusSupplier,
        moneyAccountStatusSupplier = moneyAccountStatusSupplier,
        getAccountCryptoCurrencyStatusUseCase = getAccountCurrencyStatusUseCase,
        txHistoryItemsCountUseCase = txHistoryItemsCountUseCase,
        analyticsExceptionHandler = analyticsExceptionHandler,
        bsdkOnChainHistoryFactory = bsdkFactory,
        tangemPayOnChainHistoryFactory = tangemPayFactory,
        indexTableOnChainHistoryFactory = indexTableFactory,
        txHistoryRepositoryV2 = txHistoryRepositoryV2,
        networkConnectionManager = networkConnectionManager,
        userWalletId = userWalletId,
        currency = currency,
        modelScope = modelScope,
        shouldUseCacheWhenOffline = shouldUseCacheWhenOffline,
    )

    private fun TestScope.testDispatchers(): CoroutineDispatcherProvider {
        val dispatcher: CoroutineDispatcher = StandardTestDispatcher(testScheduler)
        return object : CoroutineDispatcherProvider {
            override val main = dispatcher
            override val mainImmediate = dispatcher
            override val io = dispatcher
            override val default = dispatcher
            override val single = dispatcher
        }
    }

    private fun moneyAccountStatusHoldingCurrency(moneyCurrency: MoneyAccountCurrency) = AccountStatus.Money(
        account = Account.Money(userWalletId = userWalletId, currency = moneyCurrency),
        value = mockk<MoneyAccountStatusValue.Account.Active> {
            every { cryptoCurrency.id } returns currency.id
            every { cryptoCurrencyStatus } returns mockk()
        },
    )

    private fun paymentAccountStatusHoldingCurrency() = AccountStatus.Payment(
        account = Account.Payment(userWalletId = userWalletId),
        value = mockk<PaymentAccountStatusValue.Loaded> {
            every { cryptoCurrencyStatuses } returns listOf(CryptoCurrencyStatus(currency = currency, value = mockk()))
        },
    )

    private fun content(vararg items: TxHistoryInfo) = HistoryState.Content(items = items.toList(), isLoadingMore = false, hasMore = false)

    private fun asset(exchange: Boolean, onramp: Boolean) = ExpressAsset(
        id = ExpressAsset.ID(networkId = "eth", contractAddress = "0"),
        isExchangeAvailable = exchange,
        isOnrampAvailable = onramp,
    )

    internal data class ResolutionModel(
        val name: String,
        val isCryptoPortfolio: Boolean,
        val itemsCount: Either<TxHistoryStateError, Int>? = null,
        val isMoneyAccount: Boolean = false,
        val moneyAccountCurrency: MoneyAccountCurrency = MoneyAccountCurrency.USD,
        val isPayment: Boolean = false,
        val isOnline: Boolean = true,
        val shouldUseCacheWhenOffline: Boolean = false,
        val expected: OnChainSource,
    ) {
        override fun toString(): String = name
    }

    internal data class CacheNotApplicableModel(val isOnline: Boolean, val shouldUseCacheWhenOffline: Boolean)
}