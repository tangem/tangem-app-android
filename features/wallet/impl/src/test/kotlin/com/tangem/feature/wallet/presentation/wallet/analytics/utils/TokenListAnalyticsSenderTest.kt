package com.tangem.feature.wallet.presentation.wallet.analytics.utils

import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.api.PerformanceTrace
import com.tangem.core.analytics.api.PerformanceTracer
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.analytics.models.Basic
import com.tangem.core.ui.components.containers.pullToRefresh.PullToRefreshConfig
import com.tangem.domain.wallets.usecase.CheckIsWalletToppedUpUseCase
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.TotalFiatBalance
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.feature.wallet.presentation.wallet.state.model.WalletState
import com.tangem.feature.wallet.presentation.wallet.utils.ScreenLifecycleProvider
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal

internal class TokenListAnalyticsSenderTest {

    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxed = true)
    private val checkIsWalletToppedUpUseCase: CheckIsWalletToppedUpUseCase = mockk()
    private val sentEvents = mutableListOf<AnalyticsEvent>()

    private val displayedState: WalletState = mockk {
        every { pullToRefreshConfig } returns PullToRefreshConfig(isRefreshing = false, onRefresh = {})
    }

    @BeforeEach
    fun setUp() {
        clearMocks(analyticsEventHandler, checkIsWalletToppedUpUseCase)
        sentEvents.clear()
        every { analyticsEventHandler.send(capture(sentEvents)) } returns Unit
        coEvery { checkIsWalletToppedUpUseCase(any(), any()) } returns false.right()
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class BalanceLoaded {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN balance updates WHEN send THEN Balance Loaded is sent only when its params change`(
            model: BalanceLoadedModel,
        ) = runTest {
            // Arrange
            val sender = createSender()
            val wallet = createWallet(id = "01")

            // Act
            model.updates.forEach { (balance, tokensCount) ->
                sender.send(wallet = wallet, balance = balance, tokensCount = tokensCount)
            }

            // Assert
            assertThat(sentBalanceLoadedParams()).containsExactlyElementsIn(model.expected).inOrder()
        }

        @Test
        fun `GIVEN two wallets with the same balance WHEN send THEN Balance Loaded is sent for each`() = runTest {
            // Arrange
            val sender = createSender()
            val balance = TotalFiatBalance.Loaded(amount = BigDecimal.ONE, source = StatusSource.ACTUAL)

            // Act
            sender.send(wallet = createWallet(id = "01"), balance = balance, tokensCount = 2)
            sender.send(wallet = createWallet(id = "02"), balance = balance, tokensCount = 2)

            // Assert
            assertThat(sentBalanceLoadedParams()).containsExactly(params(full, 2), params(full, 2))
        }

        private fun provideTestModels() = listOf(
            BalanceLoadedModel(
                updates = listOf(loaded(BigDecimal.ZERO, StatusSource.ACTUAL) to 2),
                expected = listOf(params(empty, 2)),
            ),
            BalanceLoadedModel(
                updates = listOf(
                    loaded(BigDecimal.ZERO, StatusSource.ACTUAL) to 2,
                    loaded(BigDecimal.ZERO, StatusSource.ONLY_CACHE) to 2,
                ),
                expected = listOf(params(empty, 2)),
            ),
            BalanceLoadedModel(
                updates = listOf(
                    loaded(BigDecimal.ONE, StatusSource.ACTUAL) to 3,
                    loaded(BigDecimal.TEN, StatusSource.ACTUAL) to 3,
                ),
                expected = listOf(params(full, 3)),
            ),
            BalanceLoadedModel(
                updates = listOf(
                    loaded(BigDecimal.ZERO, StatusSource.ACTUAL) to 2,
                    loaded(BigDecimal.ONE, StatusSource.ACTUAL) to 2,
                ),
                expected = listOf(params(empty, 2), params(full, 2)),
            ),
            BalanceLoadedModel(
                updates = listOf(
                    loaded(BigDecimal.ONE, StatusSource.ACTUAL) to 2,
                    loaded(BigDecimal.ONE, StatusSource.ACTUAL) to 3,
                ),
                expected = listOf(params(full, 2), params(full, 3)),
            ),
            BalanceLoadedModel(
                updates = listOf(
                    TotalFiatBalance.Failed to 2,
                    loaded(BigDecimal.ONE, StatusSource.ACTUAL) to 2,
                    TotalFiatBalance.Failed to 2,
                ),
                expected = listOf(params(blockchainError, 2), params(full, 2), params(blockchainError, 2)),
            ),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class BalanceLoadingTrace {

        private val ethereum: Network = mockk()
        private val bitcoin: Network = mockk()
        private val traces = mutableListOf<FakeTrace>()
        private val performanceTracer = object : PerformanceTracer {
            override fun start(name: String): PerformanceTrace = FakeTrace(name).also(traces::add)
        }

        @BeforeEach
        fun resetTraces() {
            traces.clear()
        }

        @Test
        fun `GIVEN loading balance WHEN trackBalanceLoading THEN trace starts with tokens and networks count`() =
            runTest {
                // Arrange
                val sender = createSender(performanceTracer)
                val statuses = listOf(
                    createStatus(value = CryptoCurrencyStatus.Loading, network = ethereum),
                    createStatus(value = CryptoCurrencyStatus.Loading, network = ethereum),
                    createStatus(value = CryptoCurrencyStatus.Loading, network = bitcoin),
                )

                // Act
                sender.trackBalanceLoading(balance = TotalFiatBalance.Loading, statuses = statuses)

                // Assert
                val expected = TokenListAnalyticsSender.BALANCE_LOADED_TRACE_NAME to mapOf(
                    TokenListAnalyticsSender.TOKENS_COUNT to "3",
                    TokenListAnalyticsSender.NETWORKS_COUNT to "2",
                )
                assertThat(traces.map { it.name to it.attributes }).containsExactly(expected)
            }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN loading started WHEN balance updates THEN trace stops only when every status is final`(
            model: TraceStopModel,
        ) = runTest {
            // Arrange
            val sender = createSender(performanceTracer)
            sender.trackBalanceLoading(
                balance = TotalFiatBalance.Loading,
                statuses = listOf(createStatus(value = CryptoCurrencyStatus.Loading)),
            )

            // Act
            sender.trackBalanceLoading(balance = model.balance, statuses = model.values.map { createStatus(it) })

            // Assert
            val trace = traces.single()
            assertThat(trace.isStopped to trace.attributes[TokenListAnalyticsSender.HAS_ERROR])
                .isEqualTo(model.expectedStop to model.expectedHasError)
        }

        private fun provideTestModels() = listOf(
            // a token without a quote fails the total while another network is still loading
            TraceStopModel(
                balance = TotalFiatBalance.Failed,
                values = listOf(loadedValue(), CryptoCurrencyStatus.Loading),
                expectedStop = false,
                expectedHasError = null,
            ),
            // one currency is cache-only, so the total is ONLY_CACHE while another currency is still from cache
            TraceStopModel(
                balance = loaded(BigDecimal.ONE, StatusSource.ONLY_CACHE),
                values = listOf(loadedValue(StatusSource.ONLY_CACHE), loadedValue(StatusSource.CACHE)),
                expectedStop = false,
                expectedHasError = null,
            ),
            TraceStopModel(
                balance = loaded(BigDecimal.ONE, StatusSource.CACHE),
                values = listOf(loadedValue()),
                expectedStop = false,
                expectedHasError = null,
            ),
            TraceStopModel(
                balance = TotalFiatBalance.Failed,
                values = listOf(loadedValue(), loadedValue()),
                expectedStop = true,
                expectedHasError = "Yes",
            ),
            TraceStopModel(
                balance = loaded(BigDecimal.ONE, StatusSource.ACTUAL),
                values = listOf(loadedValue(), loadedValue()),
                expectedStop = true,
                expectedHasError = "No",
            ),
            TraceStopModel(
                balance = loaded(BigDecimal.ONE, StatusSource.ONLY_CACHE),
                values = listOf(loadedValue(StatusSource.ONLY_CACHE), loadedValue()),
                expectedStop = true,
                expectedHasError = "No",
            ),
        )

        private suspend fun TokenListAnalyticsSender.trackBalanceLoading(
            balance: TotalFiatBalance,
            statuses: List<CryptoCurrencyStatus>,
        ) {
            trackBalanceLoading(
                displayedUiState = displayedState,
                userWalletId = UserWalletId("01"),
                totalFiatBalance = balance,
                flattenCurrencies = statuses,
            )
        }

        private fun createStatus(
            value: CryptoCurrencyStatus.Value,
            network: Network = ethereum,
        ): CryptoCurrencyStatus = mockk {
            every { this@mockk.value } returns value
            every { currency.network } returns network
        }

        private fun loadedValue(source: StatusSource = StatusSource.ACTUAL): CryptoCurrencyStatus.Value =
            mockk<CryptoCurrencyStatus.Loaded> {
                every { sources } returns CryptoCurrencyStatus.Sources(networkSource = source)
            }
    }

    private fun createSender(performanceTracer: PerformanceTracer = mockk(relaxed = true)) = TokenListAnalyticsSender(
        analyticsEventHandler = analyticsEventHandler,
        checkIsWalletToppedUpUseCase = checkIsWalletToppedUpUseCase,
        screenLifecycleProvider = ScreenLifecycleProvider(),
        performanceTracer = performanceTracer,
    )

    private suspend fun TokenListAnalyticsSender.send(wallet: UserWallet, balance: TotalFiatBalance, tokensCount: Int) {
        send(
            displayedUiState = displayedState,
            userWallet = wallet,
            totalFiatBalance = balance,
            flattenCurrencies = createStatuses(count = tokensCount),
        )
    }

    private fun createWallet(id: String): UserWallet = mockk {
        every { walletId } returns UserWalletId(id)
    }

    private fun createStatuses(count: Int): List<CryptoCurrencyStatus> = List(count) {
        mockk { every { value } returns CryptoCurrencyStatus.Loading }
    }

    private fun sentBalanceLoadedParams(): List<Map<String, String>> {
        return sentEvents.filterIsInstance<Basic.BalanceLoaded>().map { it.params }
    }

    private fun loaded(amount: BigDecimal, source: StatusSource) = TotalFiatBalance.Loaded(amount, source)

    private fun params(balance: AnalyticsParam.CardBalanceState, tokensCount: Int) = mapOf(
        AnalyticsParam.BALANCE to balance.value,
        AnalyticsParam.TOKENS_COUNT to tokensCount.toString(),
    )

    data class BalanceLoadedModel(
        val updates: List<Pair<TotalFiatBalance, Int>>,
        val expected: List<Map<String, String>>,
    )

    data class TraceStopModel(
        val balance: TotalFiatBalance,
        val values: List<CryptoCurrencyStatus.Value>,
        val expectedStop: Boolean,
        val expectedHasError: String?,
    )

    private class FakeTrace(val name: String) : PerformanceTrace {

        val attributes = mutableMapOf<String, String>()
        var isStopped = false

        override fun putAttribute(name: String, value: String) {
            attributes[name] = value
        }

        override fun stop() {
            isStopped = true
        }
    }

    private companion object {
        val empty = AnalyticsParam.CardBalanceState.Empty
        val full = AnalyticsParam.CardBalanceState.Full
        val blockchainError = AnalyticsParam.CardBalanceState.BlockchainError
    }
}