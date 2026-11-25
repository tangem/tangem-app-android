package com.tangem.data.collectibles.store

import com.google.common.truth.Truth.assertThat
import com.tangem.data.collectibles.FakeDataStore
import com.tangem.data.collectibles.InventoryFactory.createAssetDto
import com.tangem.data.collectibles.ImagesFactory
import com.tangem.data.collectibles.converter.CollectibleInventoryItemConverter
import com.tangem.data.collectibles.converter.CollectibleNftConverter
import com.tangem.data.collectibles.store.CollectiblesInventoryDTO.BuybackOfferDTO
import com.tangem.data.collectibles.store.CollectiblesInventoryDTO.ItemDTO
import com.tangem.domain.collectibles.models.CollectibleBuybackOffer
import com.tangem.domain.collectibles.models.CollectibleInventoryItem
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.test.core.getEmittedValues
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.time.Instant

internal class CollectiblesInventoryStoreTest {

    private val nftConverter = CollectibleNftConverter(ImagesFactory.imagesFactory)

    @Test
    fun `GIVEN cards and offers WHEN store THEN each card is read back with its offer`() = runTest {
        // Arrange
        val store = createStore(FakeDataStore(CollectiblesInventoryDTO()))
        val offered = createAssetDto(nftAddress = "offered")
        val collected = createAssetDto(nftAddress = "collected")
        val offer = CollectibleBuybackOffer(amount = BigDecimal("11.05"), expiresAt = EXPIRES_AT)

        // Act
        store.store(WALLET_ID, assets = listOf(offered, collected), offers = mapOf("offered" to offer))

        // Assert
        val expected = listOf(
            CollectibleInventoryItem(nft = nftConverter.convert(offered), buybackOffer = offer),
            CollectibleInventoryItem(nft = nftConverter.convert(collected), buybackOffer = null),
        )
        assertThat(getEmittedValues(store.observe(WALLET_ID))).containsExactly(expected)
    }

    @Test
    fun `GIVEN nothing stored WHEN observe THEN emits null`() = runTest {
        // Arrange
        val store = createStore(FakeDataStore(CollectiblesInventoryDTO()))

        // Act
        val actual = getEmittedValues(store.observe(WALLET_ID))

        // Assert
        assertThat(actual).containsExactly(null)
    }

    @Test
    fun `GIVEN a malformed offer amount WHEN observe THEN only that offer is dropped`() = runTest {
        // Arrange
        val card = createAssetDto()
        val dto = CollectiblesInventoryDTO(
            itemsByWallet = mapOf(
                WALLET_ID.stringValue to listOf(ItemDTO(asset = card, buybackOffer = BuybackOfferDTO(amount = "n/a"))),
            ),
        )
        val store = createStore(FakeDataStore(dto))

        // Act
        val actual = getEmittedValues(store.observe(WALLET_ID))

        // Assert
        val expected =
            listOf(CollectibleInventoryItem(nft = nftConverter.convert(card), buybackOffer = null))
        assertThat(actual).containsExactly(expected)
    }

    @Test
    fun `GIVEN stored inventories of two wallets WHEN clear one THEN the other keeps its inventory`() = runTest {
        // Arrange
        val otherWalletId = UserWalletId("022")
        val card = createAssetDto()
        val store = createStore(FakeDataStore(CollectiblesInventoryDTO()))
        store.store(WALLET_ID, assets = listOf(card), offers = emptyMap())
        store.store(otherWalletId, assets = listOf(card), offers = emptyMap())

        // Act
        store.clear(listOf(WALLET_ID))

        // Assert
        assertThat(getEmittedValues(store.observe(WALLET_ID))).containsExactly(null)
        assertThat(getEmittedValues(store.observe(otherWalletId))).containsExactly(
            listOf(CollectibleInventoryItem(nft = nftConverter.convert(card), buybackOffer = null)),
        )
    }

    @Test
    fun `GIVEN a stored inventory WHEN remove a card THEN only that card leaves it`() = runTest {
        // Arrange
        val sold = createAssetDto(nftAddress = "sold")
        val kept = createAssetDto(nftAddress = "kept")
        val store = createStore(FakeDataStore(CollectiblesInventoryDTO()))
        store.store(WALLET_ID, assets = listOf(sold, kept), offers = emptyMap())

        // Act
        store.remove(WALLET_ID, nftAddress = "sold")

        // Assert
        assertThat(getEmittedValues(store.observe(WALLET_ID))).containsExactly(
            listOf(CollectibleInventoryItem(nft = nftConverter.convert(kept), buybackOffer = null)),
        )
    }

    @Test
    fun `GIVEN nothing stored WHEN remove a card THEN the inventory stays not loaded`() = runTest {
        // Arrange
        val store = createStore(FakeDataStore(CollectiblesInventoryDTO()))

        // Act
        store.remove(WALLET_ID, nftAddress = "sold")

        // Assert
        assertThat(getEmittedValues(store.observe(WALLET_ID))).containsExactly(null)
    }

    private companion object {
        val WALLET_ID = UserWalletId("011")
        val EXPIRES_AT: Instant = Instant.parse("2026-11-20T10:00:00Z")
    }

    private fun createStore(dataStore: FakeDataStore<CollectiblesInventoryDTO>) = CollectiblesInventoryStore(
        dataStore = dataStore,
        itemConverter = CollectibleInventoryItemConverter(nftConverter),
    )
}