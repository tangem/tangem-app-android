package com.tangem.data.collectibles.store

import androidx.datastore.core.DataStore
import com.google.common.truth.Truth.assertThat
import com.tangem.data.collectibles.store.CollectiblesBuybackOffersDTO.BuybackOfferDTO
import com.tangem.domain.collectibles.models.CollectibleBuybackOffer
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.test.core.getEmittedValues
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.time.Instant

internal class CollectiblesBuybackOffersStoreTest {

    @Test
    fun `GIVEN a malformed amount WHEN observe THEN only that offer is dropped and later writes are seen`() = runTest {
        // Arrange
        val dataStore = FakeDataStore(
            CollectiblesBuybackOffersDTO(
                offersByWallet = mapOf(
                    WALLET_ID.stringValue to listOf(
                        BuybackOfferDTO(nftAddress = "broken", amount = "n/a"),
                        BuybackOfferDTO(nftAddress = "valid", amount = "11.05", expiresAt = EXPIRES_AT.toString()),
                    ),
                ),
            ),
        )
        val store = CollectiblesBuybackOffersStore(dataStore)
        val newOffer = CollectibleBuybackOffer(amount = BigDecimal("42.50"), expiresAt = null)

        val emitted = mutableListOf<Map<String, CollectibleBuybackOffer>>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            store.observe(WALLET_ID).collect { emitted += it }
        }

        // Act
        store.store(WALLET_ID, mapOf("new" to newOffer))

        // Assert
        assertThat(emitted).containsExactly(
            mapOf("valid" to CollectibleBuybackOffer(amount = BigDecimal("11.05"), expiresAt = EXPIRES_AT)),
            mapOf("new" to newOffer),
        ).inOrder()
    }

    @Test
    fun `GIVEN stored offers of two wallets WHEN clear one THEN the other keeps its offers`() = runTest {
        // Arrange
        val otherWalletId = UserWalletId("022")
        val offer = CollectibleBuybackOffer(amount = BigDecimal("1.5"), expiresAt = null)
        val store = CollectiblesBuybackOffersStore(FakeDataStore(CollectiblesBuybackOffersDTO()))
        store.store(WALLET_ID, mapOf("nft" to offer))
        store.store(otherWalletId, mapOf("nft" to offer))

        // Act
        store.clear(listOf(WALLET_ID))

        // Assert
        assertThat(getEmittedValues(store.observe(WALLET_ID))).containsExactly(emptyMap<String, Any>())
        assertThat(getEmittedValues(store.observe(otherWalletId))).containsExactly(mapOf("nft" to offer))
    }

    private class FakeDataStore<T>(initial: T) : DataStore<T> {
        private val state = MutableStateFlow(initial)

        override val data = state

        override suspend fun updateData(transform: suspend (t: T) -> T): T {
            return transform(state.value).also { state.value = it }
        }
    }

    private companion object {
        val WALLET_ID = UserWalletId("011")
        val EXPIRES_AT: Instant = Instant.parse("2026-11-20T10:00:00Z")
    }
}