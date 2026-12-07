package com.tangem.features.earn.vault.impl.product

import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Blockchain
import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.tangem.common.test.domain.wallet.MockUserWalletFactory
import com.tangem.core.ui.extensions.stringReference
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.earn.EarnProductId
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.features.earn.api.EarnFeatureToggles
import com.tangem.features.earn.api.overview.EarnProductRate
import com.tangem.features.earn.api.overview.EarnRateType
import com.tangem.features.earn.product.api.analytics.EarnProductAnalytics
import com.tangem.features.earn.product.api.navigation.EarnFlowRoute
import com.tangem.features.earn.product.api.navigation.EarnInfoRoute
import com.tangem.features.earn.product.api.navigation.EarnNavigationAction
import com.tangem.features.earn.product.api.navigation.EarnNavigator
import com.tangem.features.earn.product.api.navigation.EarnPickerRoute
import com.tangem.features.earn.product.api.navigation.EarnRoute
import com.tangem.features.earn.product.api.product.EarnActionItem
import com.tangem.features.earn.product.api.product.EarnApyHistory
import com.tangem.features.earn.product.api.product.EarnApyPoint
import com.tangem.features.earn.product.api.product.EarnLegal
import com.tangem.features.earn.product.api.product.EarnLimits
import com.tangem.features.earn.product.api.product.EarnPeriod
import com.tangem.features.earn.product.api.product.EarnPositionState
import com.tangem.features.earn.product.api.product.EarnProduct
import com.tangem.features.earn.product.api.product.EarnProductState
import com.tangem.features.earn.product.api.product.EarnProductSummary
import com.tangem.features.earn.product.api.product.EarnSummaries
import com.tangem.features.earn.product.api.session.Deposit
import com.tangem.features.earn.product.api.session.EarnAction
import com.tangem.features.earn.vault.impl.apy.VaultApyHistoryLoader
import com.tangem.features.earn.vault.impl.supplier.VaultFetcher
import com.tangem.features.earn.vault.impl.supplier.VaultMarketKey
import com.tangem.features.earn.vault.impl.supplier.VaultMarketState
import com.tangem.features.earn.vault.impl.supplier.VaultPositionState
import com.tangem.features.earn.vault.impl.supplier.VaultSnapshot
import com.tangem.features.earn.vault.impl.supplier.VaultSupplier
import com.tangem.features.earn.vault.impl.supplier.VaultTestFactory
import com.tangem.features.earn.vault.impl.session.VaultUnwrap
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.assertEither
import com.tangem.test.core.assertEitherLeft
import com.tangem.test.core.assertEitherRight
import com.tangem.test.core.getEmittedValues
import com.tangem.test.mock.earn.MockEarnVault
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.Instant
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class VaultEarnProductTest {

    private val userWalletId = MockUserWalletFactory.create().walletId
    private val eth = MockCryptoCurrencyFactory().createCoin(Blockchain.Ethereum)

    private val vaultSupplier: VaultSupplier = mockk()
    private val vaultFetcher: VaultFetcher = mockk()
    private val apyHistoryLoader: VaultApyHistoryLoader = mockk()
    private val minDeposit: VaultMinDeposit = mockk()
    private val toggles: EarnFeatureToggles = mockk()
    private val navigator: EarnNavigator = mockk(relaxed = true)

    private val stateMapper: VaultStateMapper = mockk()
    private val summaryConverter: VaultSummaryConverter = mockk()
    private var clockMillis: () -> Long = { START.toEpochMilliseconds() }

    private val product = VaultEarnProduct(
        vaultSupplier = vaultSupplier,
        vaultFetcher = vaultFetcher,
        apyHistoryLoader = apyHistoryLoader,
        minDeposit = minDeposit,
        toggles = toggles,
        stateMapper = stateMapper,
        summaryConverter = summaryConverter,
        lockTicks = VaultLockTicks(timeProvider = { clockMillis() }),
    )

    private val marketA = marketState(vaultId = "a", performanceFee = BigDecimal("0.1"))
    private val marketB = marketState(vaultId = "b", performanceFee = BigDecimal("0.2"))
    private val snapshot = snapshotOf(marketA, marketB)

    @BeforeEach
    fun resetMocks() {
        clearMocks(
            vaultSupplier,
            vaultFetcher,
            apyHistoryLoader,
            minDeposit,
            toggles,
            navigator,
            stateMapper,
            summaryConverter,
        )
        clockMillis = { START.toEpochMilliseconds() }
        every { toggles.isGauntletVaultEnabled } returns true
        every { vaultSupplier(userWalletId) } returns flowOf(snapshot)
        coEvery { minDeposit.of(userWalletId, eth) } returns MIN_DEPOSIT
        every { stateMapper.map(any(), any()) } answers { mappedState(firstArg(), secondArg()) }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Identity {

        @Test
        fun `GIVEN product WHEN analytics requested THEN category and product follow the spec`() {
            // Act
            val actual = product.analytics

            // Assert
            assertThat(actual).isEqualTo(EarnProductAnalytics(category = "Vault", product = "Vault"))
        }

        @Test
        fun `GIVEN vault offer WHEN offer analytics requested THEN Vault and Network added`() {
            // Act
            val actual = product.analytics(paramsOf(vaultOfferId("a")))

            // Assert
            assertThat(actual).isEqualTo(
                EarnProductAnalytics(
                    category = "Vault",
                    product = "Vault",
                    params = mapOf("Vault" to "a", "Network" to "ethereum"),
                ),
            )
        }

        @Test
        fun `GIVEN bare vault id WHEN offer analytics requested THEN no vault params`() {
            // Act
            val actual = product.analytics(paramsOf(VaultEarnProduct.ID))

            // Assert
            assertThat(actual).isEqualTo(EarnProductAnalytics(category = "Vault", product = "Vault"))
        }

        @Test
        fun `GIVEN product WHEN id requested THEN plain vault key`() {
            // Act
            val actual = product.id

            // Assert
            assertThat(actual).isEqualTo(EarnProductId("vault"))
        }

        @Test
        fun `GIVEN product WHEN provider requested THEN Gauntlet`() {
            // Act
            val actual = product.provider.title

            // Assert
            assertThat(actual).isEqualTo(stringReference("Gauntlet"))
        }

        @Test
        fun `GIVEN product WHEN legal requested THEN Gauntlet and Tangem terms`() {
            // Act
            val actual = product.legal

            // Assert
            assertThat(actual).isEqualTo(
                EarnLegal.CuratorTerms(
                    curatorName = "Gauntlet",
                    curatorTermsUrl = "https://www.gauntlet.xyz/tos",
                    tangemTermsUrl = "https://tangem.com/tangem_tos.html",
                ),
            )
        }

        @Test
        fun `GIVEN unwrap action id WHEN flowAction THEN vault unwrap`() {
            // Act
            val actual = product.flowAction(VaultUnwrap.id)

            // Assert
            assertThat(actual).isEqualTo(VaultUnwrap)
        }

        @Test
        fun `GIVEN unknown action id WHEN flowAction THEN null`() {
            // Act
            val actual = product.flowAction("deposit")

            // Assert
            assertThat(actual).isNull()
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ToggleOff {

        @BeforeEach
        fun disableVaults() {
            every { toggles.isGauntletVaultEnabled } returns false
        }

        @Test
        fun `GIVEN toggle off WHEN summaries THEN empty`() = runTest {
            // Act
            val actual = product.summaries(userWalletId).first()

            // Assert
            assertThat(actual).isEqualTo(EarnSummaries(byCurrency = emptyMap()))
            verify(exactly = 0) { vaultSupplier(any<UserWalletId>()) }
        }

        @Test
        fun `GIVEN toggle off WHEN state THEN Unavailable`() = runTest {
            // Act
            val actual = product.state(paramsOf(vaultOfferId("a"))).first()

            // Assert
            assertThat(actual).isEqualTo(EarnProductState.Unavailable)
        }

        @Test
        fun `GIVEN toggle off WHEN apyHistory THEN empty history`() = runTest {
            // Act
            val actual = product.apyHistory(paramsOf(vaultOfferId("a")), PERIOD)

            // Assert
            assertEither(actual, NO_HISTORY.right())
            coVerify(exactly = 0) { apyHistoryLoader.load(any(), any(), any(), any()) }
        }

        @Test
        fun `GIVEN toggle off WHEN refresh THEN fetcher not called`() = runTest {
            // Act
            val actual = product.refresh(paramsOf(VaultEarnProduct.ID))

            // Assert
            assertEitherRight(actual)
            coVerify(exactly = 0) { vaultFetcher(any()) }
        }

        @Test
        fun `GIVEN toggle off WHEN flowAction for unwrap THEN null`() {
            // Act
            val actual = product.flowAction(VaultUnwrap.id)

            // Assert
            assertThat(actual).isNull()
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Summaries {

        @Test
        fun `GIVEN snapshot WHEN summaries THEN summaries and loading currencies of the snapshot`() = runTest {
            // Arrange
            val summaries = mapOf(eth.id to listOf(mockk<EarnProductSummary>()))
            every { summaryConverter.convert(snapshot) } returns summaries
            every { summaryConverter.loadingCurrencies(snapshot) } returns setOf(eth.id)

            // Act
            val actual = product.summaries(userWalletId).first()

            // Assert
            assertThat(actual).isEqualTo(EarnSummaries(byCurrency = summaries, loadingCurrencies = setOf(eth.id)))
        }

        @Test
        fun `GIVEN market list still loading WHEN summaries THEN loading snapshot is not emitted`() = runTest {
            // Arrange
            every { vaultSupplier(userWalletId) } returns flowOf(VaultSnapshot.Loading, snapshot)
            every { summaryConverter.convert(snapshot) } returns emptyMap()
            every { summaryConverter.loadingCurrencies(snapshot) } returns emptySet()

            // Act
            val actual = product.summaries(userWalletId).toList()

            // Assert
            assertThat(actual).containsExactly(EarnSummaries(byCurrency = emptyMap()))
            verify(exactly = 0) { summaryConverter.convert(VaultSnapshot.Loading) }
        }

        @Test
        fun `GIVEN failed snapshot WHEN summaries THEN flow fails`() = runTest {
            // Arrange
            every { vaultSupplier(userWalletId) } returns flowOf(VaultSnapshot.Failed)

            // Act
            val actual = runCatching { product.summaries(userWalletId).first() }.exceptionOrNull()

            // Assert
            assertThat(actual).isInstanceOf(IllegalStateException::class.java)
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class State {

        @Test
        fun `GIVEN two markets WHEN state with offer b THEN the first Ready is market b with its minimum`() = runTest {
            // Act
            val actual = getEmittedValues(product.state(paramsOf(vaultOfferId("b"))))

            // Assert
            assertThat(actual.filterIsInstance<EarnProductState.Ready>())
                .containsExactly(mappedState(marketB, minDeposit = MIN_DEPOSIT))
        }

        @Test
        fun `GIVEN units locked for 2 min 30 s WHEN state THEN mapped again on each minute boundary until unlock`() =
            runTest {
                // Arrange
                clockMillis = { START.toEpochMilliseconds() + currentTime }
                val locked = VaultTestFactory.createMarketState(
                    currency = eth,
                    market = MockEarnVault.createMarket(vaultId = "a"),
                    position = VaultPositionState.Loaded(
                        VaultTestFactory.createPosition(unitsLockedUntil = START + 2.minutes + 30.seconds),
                    ),
                )
                every { vaultSupplier(userWalletId) } returns flowOf(snapshotOf(locked))

                // Act
                getEmittedValues(product.state(paramsOf(vaultOfferId("a"))))
                advanceTimeBy(10.minutes)
                runCurrent()

                // Assert
                verify(exactly = 4) { stateMapper.map(locked, MIN_DEPOSIT) }
            }

        @Test
        fun `GIVEN loading snapshot WHEN state THEN Loading`() = runTest {
            // Arrange
            every { vaultSupplier(userWalletId) } returns flowOf(VaultSnapshot.Loading)

            // Act
            val actual = getEmittedValues(product.state(paramsOf(vaultOfferId("a"))))

            // Assert
            assertThat(actual).containsExactly(EarnProductState.Loading)
            coVerify(exactly = 0) { minDeposit.of(any(), any()) }
        }

        @Test
        fun `GIVEN minimum still computing WHEN state THEN Loading until it answers and then Ready with it`() =
            runTest {
                // Arrange
                coEvery { minDeposit.of(userWalletId, eth) } coAnswers {
                    delay(5_000)
                    MIN_DEPOSIT
                }

                // Act
                val actual = getEmittedValues(product.state(paramsOf(vaultOfferId("a"))))
                advanceTimeBy(4_999)
                val beforeAnswer = actual.toList()
                advanceTimeBy(2)

                // Assert
                assertThat(beforeAnswer).containsExactly(EarnProductState.Loading)
                assertThat(actual).containsExactly(
                    EarnProductState.Loading,
                    mappedState(marketA, minDeposit = MIN_DEPOSIT),
                ).inOrder()
            }

        @Test
        fun `GIVEN minimum without an answer until the timeout WHEN state THEN Ready with zero minimum after it`() =
            runTest {
                // Arrange
                coEvery { minDeposit.of(userWalletId, eth) } coAnswers {
                    delay(10_000)
                    null
                }

                // Act
                val actual = getEmittedValues(product.state(paramsOf(vaultOfferId("a"))))
                advanceTimeBy(9_999)
                val beforeTimeout = actual.toList()
                advanceTimeBy(2)

                // Assert
                assertThat(beforeTimeout).containsExactly(EarnProductState.Loading)
                assertThat(actual).containsExactly(
                    EarnProductState.Loading,
                    mappedState(marketA, minDeposit = BigDecimal.ZERO),
                ).inOrder()
            }

        @Test
        fun `GIVEN minimum deposit throws WHEN state THEN Ready without minimum`() = runTest {
            // Arrange
            coEvery { minDeposit.of(userWalletId, eth) } throws IllegalStateException("min deposit")

            // Act
            val actual = getEmittedValues(product.state(paramsOf(vaultOfferId("a"))))

            // Assert
            assertThat(actual.filterIsInstance<EarnProductState.Ready>())
                .containsExactly(mappedState(marketA, minDeposit = null))
        }

        @Test
        fun `GIVEN minimum unknown WHEN a later snapshot arrives THEN minimum requested again`() = runTest {
            // Arrange
            val updatedA = marketA.copy(hasPendingTx = true)
            val snapshots = MutableStateFlow(snapshot)
            every { vaultSupplier(userWalletId) } returns snapshots
            coEvery { minDeposit.of(userWalletId, eth) } returnsMany listOf(null, MIN_DEPOSIT)

            // Act
            val actual = getEmittedValues(product.state(paramsOf(vaultOfferId("a"))))
            snapshots.value = snapshotOf(updatedA, marketB)
            runCurrent()

            // Assert
            assertThat(actual.last()).isEqualTo(mappedState(updatedA, minDeposit = MIN_DEPOSIT))
            coVerify(exactly = 2) { minDeposit.of(userWalletId, eth) }
        }

        @Test
        fun `GIVEN minimum known WHEN a later snapshot arrives THEN minimum not requested again`() = runTest {
            // Arrange
            val updatedA = marketA.copy(hasPendingTx = true)
            val snapshots = MutableStateFlow(snapshot)
            every { vaultSupplier(userWalletId) } returns snapshots

            // Act
            val actual = getEmittedValues(product.state(paramsOf(vaultOfferId("a"))))
            snapshots.value = snapshotOf(updatedA, marketB)
            runCurrent()

            // Assert
            assertThat(actual.last()).isEqualTo(mappedState(updatedA, minDeposit = MIN_DEPOSIT))
            coVerify(exactly = 1) { minDeposit.of(userWalletId, eth) }
            verify(exactly = 1) { vaultSupplier(userWalletId) }
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN offer without market WHEN state THEN Unavailable`(productId: String) = runTest {
            // Act
            val actual = getEmittedValues(product.state(paramsOf(EarnProductId(productId))))

            // Assert
            assertThat(actual).containsExactly(EarnProductState.Unavailable)
            coVerify(exactly = 0) { minDeposit.of(any(), any()) }
        }

        private fun provideTestModels() = listOf(
            "vault:unknown",
            "vault",
            "lending:a",
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ApyHistory {

        @Test
        fun `GIVEN offer a WHEN apyHistory THEN loader called with market a and its fee`() = runTest {
            // Arrange
            val history = EarnApyHistory(
                points = listOf(
                    EarnApyPoint(
                        at = Instant.parse("2026-11-25T10:00:00Z"),
                        rate = EarnProductRate(BigDecimal.ONE, EarnRateType.APY),
                    ),
                ),
                average = BigDecimal.ONE,
            )
            coEvery { apyHistoryLoader.load(marketA.market.id, PERIOD, BigDecimal("0.1"), any()) } returns
                history.right()

            // Act
            val actual = product.apyHistory(paramsOf(vaultOfferId("a")), PERIOD)

            // Assert
            assertEither(actual, history.right())
        }

        @Test
        fun `GIVEN plain product id WHEN apyHistory THEN empty history`() = runTest {
            // Act
            val actual = product.apyHistory(paramsOf(VaultEarnProduct.ID), PERIOD)

            // Assert
            assertEither(actual, NO_HISTORY.right())
            coVerify(exactly = 0) { apyHistoryLoader.load(any(), any(), any(), any()) }
        }

        @Test
        fun `GIVEN failed snapshot WHEN apyHistory THEN left`() = runTest {
            // Arrange
            every { vaultSupplier(userWalletId) } returns flowOf(VaultSnapshot.Failed)

            // Act
            val actual = product.apyHistory(paramsOf(vaultOfferId("a")), PERIOD)

            // Assert
            assertEitherLeft(actual, IllegalStateException("Vault snapshot failed"))
        }

        @Test
        fun `GIVEN snapshot never leaves loading WHEN apyHistory THEN left after timeout`() = runTest {
            // Arrange
            every { vaultSupplier(userWalletId) } returns flow {
                emit(VaultSnapshot.Loading)
                awaitCancellation()
            }

            // Act
            val actual = product.apyHistory(paramsOf(vaultOfferId("a")), PERIOD)

            // Assert
            assertEitherLeft(actual, IllegalStateException("Vault snapshot timed out"))
            assertThat(currentTime).isEqualTo(10_000L)
            coVerify(exactly = 0) { apyHistoryLoader.load(any(), any(), any(), any()) }
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Refresh {

        @Test
        fun `GIVEN plain product id WHEN refresh THEN wallet vault data refreshed`() = runTest {
            // Arrange
            coEvery { vaultFetcher(any()) } returns Unit.right()

            // Act
            val actual = product.refresh(paramsOf(VaultEarnProduct.ID))

            // Assert
            assertEitherRight(actual)
            coVerify(exactly = 1) { vaultFetcher(VaultFetcher.Params(userWalletId, eth)) }
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Actions {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN action WHEN handler clicked THEN route for the offer`(model: RouteModel) {
            // Arrange
            val params = paramsOf(OFFER)

            // Act
            product.actionHandler(params, navigator).onActionClick(model.action)

            // Assert
            verify(exactly = 1) { navigator.navigate(model.expected) }
        }

        private fun provideTestModels() = listOf(
            RouteModel(action = Deposit(), expected = EarnFlowRoute(productId = OFFER, action = Deposit())),
            RouteModel(action = EarnNavigationAction.OpenPosition, expected = EarnInfoRoute(productId = OFFER)),
            RouteModel(action = EarnNavigationAction.OpenPicker, expected = EarnPickerRoute(preselected = OFFER)),
        )
    }

    data class RouteModel(val action: EarnAction, val expected: EarnRoute)

    private fun mappedState(state: VaultMarketState?, minDeposit: BigDecimal?): EarnProductState {
        if (state == null) return EarnProductState.Unavailable
        return EarnProductState.Ready(
            rate = null,
            description = stringReference("${state.market.id.vaultId}, pending tx: ${state.hasPendingTx}"),
            projection = null,
            benefits = emptyList(),
            details = emptyList(),
            limits = EarnLimits(minDeposit = minDeposit ?: BigDecimal.ZERO, remainingCap = null),
            apyPeriods = emptyList(),
            primary = EarnActionItem(Deposit()),
            freshness = null,
            position = EarnPositionState.None,
        )
    }

    private fun paramsOf(productId: EarnProductId) =
        EarnProduct.Params(userWalletId = userWalletId, currency = eth, productId = productId)

    private fun snapshotOf(vararg states: VaultMarketState) = VaultSnapshot(
        markets = states.associateBy { VaultMarketKey(eth.id, it.market.id.vaultId) },
        source = StatusSource.ACTUAL,
    )

    private fun marketState(vaultId: String, performanceFee: BigDecimal): VaultMarketState =
        VaultTestFactory.createMarketState(
            currency = eth,
            market = MockEarnVault.createMarket(vaultId = vaultId, performanceFee = performanceFee),
        )

    private companion object {
        val MIN_DEPOSIT = BigDecimal("0.01")
        val START: Instant = Instant.parse("2026-11-25T12:00:00Z")
        val OFFER = EarnProductId("vault:a")
        val PERIOD = EarnPeriod(id = "1M", label = stringReference("1M"))
        val NO_HISTORY = EarnApyHistory(points = emptyList(), average = null)
    }
}