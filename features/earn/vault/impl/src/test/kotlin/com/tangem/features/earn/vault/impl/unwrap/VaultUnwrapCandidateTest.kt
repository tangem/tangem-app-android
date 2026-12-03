package com.tangem.features.earn.vault.impl.unwrap

import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Blockchain
import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.tangem.domain.models.StatusSource
import com.tangem.features.earn.vault.impl.supplier.VaultMarketKey
import com.tangem.features.earn.vault.impl.supplier.VaultMarketState
import com.tangem.features.earn.vault.impl.supplier.VaultPositionState
import com.tangem.features.earn.vault.impl.supplier.VaultSnapshot
import com.tangem.features.earn.vault.impl.supplier.VaultTestFactory
import com.tangem.features.earn.vault.impl.transaction.VaultBatchTestFactory
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal
import java.math.BigInteger

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class VaultUnwrapCandidateTest {

    private val coin = MockCryptoCurrencyFactory().createCoin(Blockchain.Ethereum)
    private val owedState = marketState(vaultId = "gteth", owed = BigDecimal("0.005"))

    @Test
    fun `GIVEN wrapping market with owed position WHEN unwrapCandidate THEN candidate with its wrapping data`() {
        // Act
        val actual = snapshotOf(owedState).unwrapCandidate(coin)

        // Assert
        assertThat(actual).isEqualTo(
            VaultUnwrapCandidate(
                vaultId = "gteth",
                dismissKey = "ethereum:0xaddress:${VaultBatchTestFactory.WETH}",
                owed = BigDecimal("0.005"),
                unwrapGasLimit = BigInteger.valueOf(45_000),
                hasPendingTx = false,
            ),
        )
    }

    @Test
    fun `GIVEN two wrapping markets WHEN unwrapCandidate THEN the one with wrapped coin owed`() {
        // Arrange
        val empty = marketState(vaultId = "first", owed = BigDecimal.ZERO)
        val owed = marketState(vaultId = "second", owed = BigDecimal("0.01"))

        // Act
        val actual = snapshotOf(empty, owed).unwrapCandidate(coin)

        // Assert
        assertThat(actual?.vaultId).isEqualTo("second")
    }

    @Test
    fun `GIVEN two markets owing wrapped coin WHEN unwrapCandidate THEN the one owing the most`() {
        // Arrange
        val dust = marketState(vaultId = "first", owed = BigDecimal("0.0001"))
        val owed = marketState(vaultId = "second", owed = BigDecimal("0.01"))

        // Act
        val actual = snapshotOf(dust, owed).unwrapCandidate(coin)

        // Assert
        assertThat(actual?.vaultId).isEqualTo("second")
    }

    @Test
    fun `GIVEN quote and APY changed WHEN unwrapCandidate THEN the same candidate`() {
        // Arrange
        val market = owedState.market.copy(currentApy = BigDecimal("0.09"), projectionApy = BigDecimal("0.08"))
        val ticked = owedState.copy(fiatRate = BigDecimal("3000"), balance = BigDecimal.ONE, market = market)

        // Act
        val actual = snapshotOf(ticked).unwrapCandidate(coin)

        // Assert
        assertThat(actual).isEqualTo(snapshotOf(owedState).unwrapCandidate(coin))
    }

    @Test
    fun `GIVEN wrapping market with nothing owed WHEN unwrapCandidate THEN candidate owing zero`() {
        // Arrange
        val empty = marketState(vaultId = "gteth", owed = BigDecimal.ZERO)

        // Act
        val actual = snapshotOf(empty).unwrapCandidate(coin)

        // Assert
        assertThat(actual?.owed).isEqualTo(BigDecimal.ZERO)
    }

    @Test
    fun `GIVEN token page WHEN unwrapCandidate THEN null`() {
        // Arrange
        val token = MockCryptoCurrencyFactory().createToken(Blockchain.Ethereum)

        // Act
        val actual = snapshotOf(owedState).unwrapCandidate(token)

        // Assert
        assertThat(actual).isNull()
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN market or position not fit for unwrap WHEN unwrapCandidate THEN null`(model: NoCandidateModel) {
        // Act
        val actual = snapshotOf(model.state).unwrapCandidate(coin)

        // Assert
        assertThat(actual).isNull()
    }

    private fun provideTestModels() = listOf(
        NoCandidateModel("not wrapping", owedState.copy(market = VaultBatchTestFactory.createMarket(isWrapNative = false))),
        NoCandidateModel(
            "no wrapped token",
            owedState.copy(market = VaultBatchTestFactory.createMarket(wrappedTokenAddress = null)),
        ),
        NoCandidateModel(
            "no unwrap gas limit",
            owedState.copy(market = VaultBatchTestFactory.createMarket().copy(unwrapGasLimit = null)),
        ),
        NoCandidateModel("position loading", owedState.copy(position = VaultPositionState.Loading)),
        NoCandidateModel("no position", owedState.copy(position = VaultPositionState.None)),
        NoCandidateModel(
            "stale position",
            owedState.copy(
                position = VaultPositionState.Loaded(
                    VaultTestFactory.createPosition(wrappedOwed = BigDecimal.ONE, isStale = true),
                ),
            ),
        ),
        NoCandidateModel("no address", owedState.copy(address = null)),
    )

    private fun marketState(vaultId: String, owed: BigDecimal): VaultMarketState = VaultTestFactory.createMarketState(
        currency = coin,
        market = VaultBatchTestFactory.createMarket().let { it.copy(id = it.id.copy(vaultId = vaultId)) },
        position = VaultPositionState.Loaded(VaultTestFactory.createPosition(vaultId = vaultId, wrappedOwed = owed)),
    )

    private fun snapshotOf(vararg states: VaultMarketState) = VaultSnapshot(
        markets = states.associateBy { VaultMarketKey(currencyId = it.currency.id, vaultId = it.market.id.vaultId) },
        source = StatusSource.ACTUAL,
    )

    class NoCandidateModel(private val name: String, val state: VaultMarketState) {
        override fun toString(): String = name
    }
}