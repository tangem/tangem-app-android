package com.tangem.features.earn.vault.impl.supplier

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Blockchain
import com.tangem.common.test.domain.network.MockNetworkStatusFactory
import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.tangem.domain.earn.vault.models.EarnVaultError
import com.tangem.domain.models.network.NetworkAddress
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.networks.single.SingleNetworkStatusFetcher
import com.tangem.domain.networks.single.SingleNetworkStatusProducer
import com.tangem.domain.networks.single.SingleNetworkStatusSupplier
import com.tangem.features.earn.api.EarnFeatureToggles
import com.tangem.features.earn.vault.impl.supplier.FakeEarnVaultRepository.PositionsUpdate
import com.tangem.test.core.assertEitherLeft
import com.tangem.test.core.assertEitherRight
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

internal class DefaultVaultFetcherTest {

    private val userWalletId = UserWalletId("011")
    private val eth = MockCryptoCurrencyFactory().createCoin(Blockchain.Ethereum)
    private val params = VaultFetcher.Params(userWalletId, eth)

    private val networkStatusFetcher: SingleNetworkStatusFetcher = mockk()
    private val networkStatusSupplier: SingleNetworkStatusSupplier = mockk()
    private val toggles: EarnFeatureToggles = mockk()
    private var repository = FakeEarnVaultRepository()

    @BeforeEach
    fun setUp() {
        clearMocks(networkStatusFetcher, networkStatusSupplier, toggles)
        repository = FakeEarnVaultRepository()
        every { toggles.isGauntletVaultEnabled } returns true
        coEvery { networkStatusFetcher(any()) } returns Unit.right()
        every {
            networkStatusSupplier(SingleNetworkStatusProducer.Params(userWalletId, eth.network))
        } returns MutableStateFlow(verified())
    }

    @Test
    fun `GIVEN known address WHEN invoke THEN everything refreshed with refresh true`() = runTest {
        // Act
        val actual = createFetcher().invoke(params)

        // Assert
        assertEitherRight(actual)
        assertThat(repository.marketUpdates).hasSize(1)
        assertThat(repository.positionUpdates).containsExactly(
            PositionsUpdate(
                userWalletId = userWalletId,
                networkId = eth.network.rawId,
                address = ADDRESS,
                refresh = true,
            ),
        )
        coVerify(exactly = 1) { networkStatusFetcher(SingleNetworkStatusFetcher.Params(userWalletId, eth.network)) }
    }

    @Test
    fun `GIVEN replayed status without address WHEN refreshed one arrives THEN positions requested`() = runTest {
        // Arrange
        every {
            networkStatusSupplier(SingleNetworkStatusProducer.Params(userWalletId, eth.network))
        } returns flowOf(MockNetworkStatusFactory.createMissedDerivation(eth.network), verified())

        // Act
        val actual = createFetcher().invoke(params)

        // Assert
        assertEitherRight(actual)
        assertThat(repository.positionUpdates).containsExactly(
            PositionsUpdate(
                userWalletId = userWalletId,
                networkId = eth.network.rawId,
                address = ADDRESS,
                refresh = true,
            ),
        )
    }

    @Test
    fun `GIVEN markets update in flight WHEN invoke THEN positions read only after it`() = runTest {
        // Arrange
        val gate = CompletableDeferred<Unit>()
        repository.marketsGate = gate
        val fetch = async { createFetcher().invoke(params) }
        runCurrent()
        val positionsBeforeMarkets = repository.positionUpdates.toList()

        // Act
        gate.complete(Unit)
        fetch.await()

        // Assert
        assertThat(positionsBeforeMarkets).isEmpty()
        assertThat(repository.positionUpdates).hasSize(1)
    }

    @Test
    fun `GIVEN unknown address WHEN invoke THEN positions not requested`() = runTest {
        // Arrange
        every {
            networkStatusSupplier(SingleNetworkStatusProducer.Params(userWalletId, eth.network))
        } returns MutableStateFlow(MockNetworkStatusFactory.createMissedDerivation(eth.network))

        // Act
        val actual = createFetcher().invoke(params)

        // Assert
        assertEitherRight(actual)
        assertThat(repository.positionUpdates).isEmpty()
    }

    @Test
    fun `GIVEN network status never emitted WHEN invoke THEN completes without positions`() = runTest {
        // Arrange
        every {
            networkStatusSupplier(SingleNetworkStatusProducer.Params(userWalletId, eth.network))
        } returns flow { awaitCancellation() }

        // Act
        val actual = createFetcher().invoke(params)

        // Assert
        assertEitherRight(actual)
        assertThat(repository.positionUpdates).isEmpty()
    }

    @Test
    fun `GIVEN markets update fails WHEN invoke THEN Left`() = runTest {
        // Arrange
        repository.marketsError = EarnVaultError.VaultUnavailable

        // Act
        val actual = createFetcher().invoke(params)

        // Assert
        assertThat(actual.leftOrNull()).isInstanceOf(IllegalStateException::class.java)
    }

    @Test
    fun `GIVEN positions update fails WHEN invoke THEN Left`() = runTest {
        // Arrange
        repository.positionsError = EarnVaultError.VaultUnavailable

        // Act
        val actual = createFetcher().invoke(params)

        // Assert
        assertThat(actual.leftOrNull()).isInstanceOf(IllegalStateException::class.java)
    }

    @Test
    fun `GIVEN network fetch fails WHEN invoke THEN Left`() = runTest {
        // Arrange
        val failure = IllegalStateException("offline")
        coEvery { networkStatusFetcher(any()) } returns failure.left()

        // Act
        val actual = createFetcher().invoke(params)

        // Assert
        assertEitherLeft(actual, failure)
    }

    private fun createFetcher() = DefaultVaultFetcher(
        repository = repository,
        networkStatusFetcher = networkStatusFetcher,
        networkStatusSupplier = networkStatusSupplier,
        earnFeatureToggles = toggles,
    )

    private fun verified() = MockNetworkStatusFactory.createVerified(network = eth.network) { verified ->
        verified.copy(
            address = NetworkAddress.Single(NetworkAddress.Address(ADDRESS, NetworkAddress.Address.Type.Primary)),
        )
    }

    private companion object {
        const val ADDRESS = "0x1111111111111111111111111111111111111111"
    }
}