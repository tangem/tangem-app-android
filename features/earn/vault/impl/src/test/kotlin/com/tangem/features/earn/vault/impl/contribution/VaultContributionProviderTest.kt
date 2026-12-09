package com.tangem.features.earn.vault.impl.contribution

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Blockchain
import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.tangem.common.test.domain.wallet.MockUserWalletFactory
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.features.earn.vault.impl.supplier.VaultMarketKey
import com.tangem.features.earn.vault.impl.supplier.VaultMarketState
import com.tangem.features.earn.vault.impl.supplier.VaultPositionState
import com.tangem.features.earn.vault.impl.supplier.VaultSnapshot
import com.tangem.features.earn.vault.impl.supplier.VaultSupplier
import com.tangem.features.earn.vault.impl.supplier.VaultTestFactory
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import java.math.BigDecimal

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class VaultContributionProviderTest {

    private val userWallet = MockUserWalletFactory.create()
    private val currencies = MockCryptoCurrencyFactory()
    private val eth = currencies.createCoin(Blockchain.Ethereum)
    private val arbitrumEth = currencies.createCoin(Blockchain.Arbitrum)
    private val usdt = currencies.createToken(Blockchain.Ethereum)

    private val vaultSupplier: VaultSupplier = mockk()

    private val provider = VaultContributionProvider(vaultSupplier = vaultSupplier)

    @BeforeEach
    fun setUp() {
        clearMocks(vaultSupplier)
    }

    @Test
    fun `GIVEN snapshot not emitted yet WHEN contributions THEN first frame resolves nothing`() = runTest {
        // Arrange
        every { vaultSupplier(userWallet.walletId) } returns MutableSharedFlow()

        // Act
        val frames = provider.contributions(userWallet)

        // Assert
        frames.test {
            assertThat(awaitItem().resolve(eth, null)).isNull()
        }
    }

    @Test
    fun `GIVEN loaded position WHEN resolve THEN balance and pending withdraw are counted`() = runTest {
        // Arrange
        val position = VaultTestFactory.createPosition(
            balance = BigDecimal("1.5"),
            pendingWithdraw = BigDecimal("0.25"),
        )
        stubSnapshots(snapshot(state(VaultPositionState.Loaded(position))))

        // Act
        val resolver = provider.contributions(userWallet).last()

        // Assert
        assertThat(resolver.resolve(eth, null))
            .isEqualTo(VaultContribution(amount = BigDecimal("1.75"), source = StatusSource.ACTUAL))
    }

    @ParameterizedTest
    @MethodSource("uncountedModels")
    fun `GIVEN no position to count WHEN resolve THEN nothing`(model: UncountedModel) = runTest {
        // Arrange
        stubSnapshots(*model.snapshots.toTypedArray())

        // Act
        val resolver = provider.contributions(userWallet).last()

        // Assert
        assertThat(resolver.resolve(model.currency, null)).isNull()
    }

    @Test
    fun `GIVEN position read failed WHEN resolve THEN last known position is counted`() = runTest {
        // Arrange
        val last = VaultTestFactory.createPosition(balance = BigDecimal.ONE, pendingWithdraw = BigDecimal("0.5"))
        stubSnapshots(snapshot(state(VaultPositionState.Unknown(last), StatusSource.ONLY_CACHE)))

        // Act
        val resolver = provider.contributions(userWallet).last()

        // Assert
        assertThat(resolver.resolve(eth, null))
            .isEqualTo(VaultContribution(amount = BigDecimal("1.5"), source = StatusSource.ONLY_CACHE))
    }

    @Test
    fun `GIVEN position of delisted market WHEN resolve THEN it is counted as stale`() = runTest {
        // Arrange
        val last = VaultTestFactory.createPosition(balance = BigDecimal("3"), isStale = true)
        val delisted = state(VaultPositionState.Unknown(last), StatusSource.ONLY_CACHE)
        stubSnapshots(
            VaultSnapshot(
                markets = emptyMap(),
                source = StatusSource.ACTUAL,
                delisted = mapOf(VaultMarketKey(eth.id, delisted.market.id.vaultId) to delisted),
            ),
        )

        // Act
        val resolver = provider.contributions(userWallet).last()

        // Assert
        assertThat(resolver.resolve(eth, null))
            .isEqualTo(VaultContribution(amount = BigDecimal("3"), source = StatusSource.ONLY_CACHE))
    }

    @ParameterizedTest
    @MethodSource("keptModels")
    fun `GIVEN position seen before WHEN it is no longer known THEN it is kept`(model: KeptModel) = runTest {
        // Arrange
        val position = VaultTestFactory.createPosition(balance = BigDecimal("2"))
        stubSnapshots(snapshot(state(VaultPositionState.Loaded(position))), model.next)

        // Act
        val resolver = provider.contributions(userWallet).last()

        // Assert
        assertThat(resolver.resolve(eth, null))
            .isEqualTo(VaultContribution(amount = BigDecimal("2"), source = model.expectedSource))
    }

    @Test
    fun `GIVEN positions in two vaults WHEN resolve THEN they are summed with the weakest source`() = runTest {
        // Arrange
        val first = VaultTestFactory.createPosition(vaultId = "first", balance = BigDecimal.ONE)
        val second = VaultTestFactory.createPosition(vaultId = "second", balance = BigDecimal("3"))
        stubSnapshots(
            snapshot(
                state(VaultPositionState.Loaded(first), vaultId = "first"),
                state(VaultPositionState.Unknown(second), StatusSource.ONLY_CACHE, vaultId = "second"),
            ),
        )

        // Act
        val resolver = provider.contributions(userWallet).last()

        // Assert
        assertThat(resolver.resolve(eth, null))
            .isEqualTo(VaultContribution(amount = BigDecimal("4"), source = StatusSource.ONLY_CACHE))
    }

    @Test
    fun `GIVEN positions of two currencies WHEN resolve THEN each currency gets only its own`() = runTest {
        // Arrange
        val ethPosition = VaultTestFactory.createPosition(balance = BigDecimal.ONE)
        val arbitrumPosition = VaultTestFactory.createPosition(balance = BigDecimal("3"))
        stubSnapshots(
            snapshot(
                state(VaultPositionState.Loaded(ethPosition)),
                state(VaultPositionState.Loaded(arbitrumPosition), currency = arbitrumEth),
            ),
        )

        // Act
        val resolver = provider.contributions(userWallet).last()

        // Assert
        assertThat(resolver.resolve(arbitrumEth, null))
            .isEqualTo(VaultContribution(amount = BigDecimal("3"), source = StatusSource.ACTUAL))
    }

    private fun stubSnapshots(vararg snapshots: VaultSnapshot) {
        every { vaultSupplier(userWallet.walletId) } returns flowOf(*snapshots)
    }

    private fun snapshot(vararg states: VaultMarketState) = VaultSnapshot(
        markets = states.associateBy { VaultMarketKey(it.currency.id, it.market.id.vaultId) },
        source = StatusSource.ACTUAL,
    )

    private fun state(
        position: VaultPositionState,
        source: StatusSource = StatusSource.ACTUAL,
        vaultId: String = "gteth",
        currency: CryptoCurrency = eth,
    ) = VaultTestFactory.createMarketState(currency = currency, vaultId = vaultId, position = position, source = source)

    private fun uncountedModels(): List<UncountedModel> {
        val loaded = snapshot(state(VaultPositionState.Loaded(VaultTestFactory.createPosition())))
        return listOf(
            UncountedModel(snapshots = listOf(snapshot(state(VaultPositionState.None)))),
            UncountedModel(snapshots = listOf(snapshot(state(VaultPositionState.Loading, StatusSource.CACHE)))),
            UncountedModel(
                snapshots = listOf(snapshot(state(VaultPositionState.Unknown(last = null), StatusSource.ONLY_CACHE))),
            ),
            UncountedModel(
                snapshots = listOf(
                    snapshot(state(VaultPositionState.Loaded(VaultTestFactory.createPosition(balance = BigDecimal.ZERO)))),
                ),
            ),
            UncountedModel(snapshots = listOf(VaultSnapshot.Failed)),
            UncountedModel(snapshots = listOf(loaded, VaultSnapshot.NoMarkets)),
            UncountedModel(snapshots = listOf(loaded), currency = usdt),
        )
    }

    private fun keptModels() = listOf(
        KeptModel(
            next = snapshot(state(VaultPositionState.Loading, StatusSource.CACHE)),
            expectedSource = StatusSource.ACTUAL,
        ),
        KeptModel(
            next = snapshot(state(VaultPositionState.Unknown(last = null), StatusSource.ONLY_CACHE)),
            expectedSource = StatusSource.ONLY_CACHE,
        ),
        KeptModel(next = VaultSnapshot.Loading, expectedSource = StatusSource.ACTUAL),
        KeptModel(next = VaultSnapshot.Failed, expectedSource = StatusSource.ONLY_CACHE),
    )

    inner class UncountedModel(val snapshots: List<VaultSnapshot>, val currency: CryptoCurrency = eth)

    data class KeptModel(val next: VaultSnapshot, val expectedSource: StatusSource)
}