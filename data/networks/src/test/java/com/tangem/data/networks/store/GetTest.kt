package com.tangem.data.networks.store

import app.cash.turbine.test
import com.google.common.truth.Truth
import com.tangem.blockchain.common.Blockchain
import com.tangem.test.core.TestAppCoroutineScope
import com.tangem.test.core.datastore.MockStateDataStore
import com.tangem.common.test.domain.network.MockNetworkStatusFactory
import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.tangem.data.networks.models.SimpleNetworkStatus
import com.tangem.data.networks.toSimple
import com.tangem.core.local.datastore.RuntimeSharedStore
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.test.core.getEmittedValues
import io.mockk.mockk
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

/**
[REDACTED_AUTHOR]
 */
internal class GetTest {

    private val runtimeStore = RuntimeSharedStore<WalletIdWithSimpleStatus>()
    private val persistenceStore = MockStateDataStore<WalletIdWithStatusDM>(default = emptyMap())

    private val store = DefaultNetworksStatusesStore(
        context = mockk(),
        runtimeStore = runtimeStore,
        persistenceDataStore = persistenceStore,
        scope = TestAppCoroutineScope(),
    )

    @Test
    fun `get if runtime store is empty`() = runTest {
        val actual = store.get(userWalletId = userWalletId)

        val values = getEmittedValues(flow = actual)

        Truth.assertThat(values).isEqualTo(emptyList<Set<SimpleNetworkStatus>>())
    }

    @Test
    fun `get if runtime store contains empty map`() = runTest {
        runtimeStore.store(value = emptyMap())

        val actual = store.get(userWalletId = userWalletId)

        val values = getEmittedValues(flow = actual)

        Truth.assertThat(values).isEqualTo(emptyList<Set<SimpleNetworkStatus>>())
    }

    @Test
    fun `get if runtime store contains portfolio with empty statuses`() = runTest {
        runtimeStore.store(
            value = mapOf(userWalletId.stringValue to emptySet()),
        )

        val actual = store.get(userWalletId = userWalletId)

        val values = getEmittedValues(flow = actual)

        Truth.assertThat(values.size).isEqualTo(1)
        Truth.assertThat(values).isEqualTo(listOf(emptySet<SimpleNetworkStatus>()))
    }

    @Test
    fun `get if runtime store is not empty`() = runTest {
        val status = MockNetworkStatusFactory.createVerified()

        runtimeStore.store(
            value = mapOf(userWalletId.stringValue to setOf(status.toSimple())),
        )

        val actual = store.get(userWalletId = userWalletId)

        val values = getEmittedValues(flow = actual)

        Truth.assertThat(values.size).isEqualTo(1)
        Truth.assertThat(values).isEqualTo(listOf(setOf(status.toSimple())))
    }

    @Test
    fun `GIVEN networks are refreshing WHEN the last one finishes THEN statuses are emitted without delay`() = runTest {
        // Arrange
        val ethereum = MockCryptoCurrencyFactory().createCoin(Blockchain.Ethereum).network
        val bitcoin = MockCryptoCurrencyFactory().createCoin(Blockchain.Bitcoin).network
        val refreshing = setOf(
            MockNetworkStatusFactory.createVerified(network = ethereum, source = StatusSource.CACHE).toSimple(),
            MockNetworkStatusFactory.createVerified(network = bitcoin, source = StatusSource.CACHE).toSimple(),
        )
        val finished = setOf(
            MockNetworkStatusFactory.createVerified(network = ethereum).toSimple(),
            MockNetworkStatusFactory.createVerified(network = bitcoin).toSimple(),
        )
        runtimeStore.store(value = mapOf(userWalletId.stringValue to refreshing))

        store.get(userWalletId = userWalletId).test {
            awaitItem()

            // Act
            runtimeStore.store(value = mapOf(userWalletId.stringValue to finished))

            // Assert
            Truth.assertThat(awaitItem()).isEqualTo(finished)
            Truth.assertThat(currentTime).isEqualTo(0)
        }
    }

    @Test
    fun `GIVEN statuses of two wallets WHEN another wallet updates THEN unchanged statuses are not re-emitted`() =
        runTest {
            // Arrange
            val otherUserWalletId = UserWalletId(stringValue = "022")
            val statuses = setOf(MockNetworkStatusFactory.createVerified().toSimple())
            val otherStatuses = setOf(
                MockNetworkStatusFactory.createVerified(source = StatusSource.CACHE).toSimple(),
            )
            runtimeStore.store(
                value = mapOf(userWalletId.stringValue to statuses, otherUserWalletId.stringValue to otherStatuses),
            )

            store.get(userWalletId = userWalletId).test {
                awaitItem()

                // Act
                runtimeStore.store(
                    value = mapOf(
                        userWalletId.stringValue to statuses,
                        otherUserWalletId.stringValue to setOf(MockNetworkStatusFactory.createVerified().toSimple()),
                    ),
                )
                advanceUntilIdle()

                // Assert
                expectNoEvents()
            }
        }

    @Test
    fun `getSyncOrNull if runtime store is empty`() = runTest {
        val network = MockNetworkStatusFactory.createVerified().network

        val actual = store.getSyncOrNull(userWalletId = userWalletId, network = network)

        Truth.assertThat(actual).isEqualTo(null)
    }

    @Test
    fun `getSyncOrNull if runtime store contains empty map`() = runTest {
        val network = MockNetworkStatusFactory.createVerified().network

        runtimeStore.store(value = emptyMap())

        val actual = store.getSyncOrNull(userWalletId = userWalletId, network = network)

        Truth.assertThat(actual).isEqualTo(null)
    }

    @Test
    fun `getSyncOrNull if runtime store contains portfolio with empty statuses`() = runTest {
        val network = MockNetworkStatusFactory.createVerified().network

        runtimeStore.store(
            value = mapOf(userWalletId.stringValue to emptySet()),
        )

        val actual = store.getSyncOrNull(userWalletId = userWalletId, network = network)

        Truth.assertThat(actual).isEqualTo(null)
    }

    @Test
    fun `getSyncOrNull if runtime store is not empty`() = runTest {
        val unreachableStatus = MockNetworkStatusFactory.createUnreachable(
            network = MockCryptoCurrencyFactory().createCoin(Blockchain.Ethereum).network,
        )
        val missedDerivationStatus = MockNetworkStatusFactory.createMissedDerivation(
            network = MockCryptoCurrencyFactory().createCoin(Blockchain.Bitcoin).network,
        )
        val noAccountStatus = MockNetworkStatusFactory.createNoAccount(
            network = MockCryptoCurrencyFactory().createCoin(Blockchain.Solana).network,
        )
        val verifiedStatus = MockNetworkStatusFactory.createVerified(
            network = MockCryptoCurrencyFactory().createCoin(Blockchain.Stellar).network,
        )

        runtimeStore.store(
            value = mapOf(
                userWalletId.stringValue to setOf(
                    unreachableStatus.toSimple(),
                    missedDerivationStatus.toSimple(),
                    noAccountStatus.toSimple(),
                    verifiedStatus.toSimple(),
                ),
            ),
        )

        val actual = listOf(unreachableStatus, missedDerivationStatus, noAccountStatus, verifiedStatus).map {
            store.getSyncOrNull(userWalletId = userWalletId, network = it.network)
        }

        val expected = listOf(
            unreachableStatus.toSimple(),
            missedDerivationStatus.toSimple(),
            noAccountStatus.toSimple(),
            verifiedStatus.toSimple(),
        )

        Truth.assertThat(actual).isEqualTo(expected)
    }

    private companion object {

        val userWalletId = UserWalletId(stringValue = "011")
    }
}