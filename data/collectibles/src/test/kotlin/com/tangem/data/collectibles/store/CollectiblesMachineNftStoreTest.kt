package com.tangem.data.collectibles.store

import com.google.common.truth.Truth.assertThat
import com.tangem.core.local.datastore.RuntimeSharedStore
import com.tangem.data.collectibles.MachineFactory
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

internal class CollectiblesMachineNftStoreTest {

    private val store = CollectiblesMachineNftStore(store = RuntimeSharedStore())

    private val first = MachineFactory.createNft(nftAddress = "mint_1")
    private val second = MachineFactory.createNft(nftAddress = "mint_2")

    @Test
    fun `GIVEN nothing stored WHEN getSyncOrNull THEN returns null`() = runTest {
        // Act
        val actual = store.getSyncOrNull("mint_1")

        // Assert
        assertThat(actual).isNull()
    }

    @Test
    fun `GIVEN a first page WHEN the next page stored THEN both are kept`() = runTest {
        // Arrange
        store.store(externalId = "pokemon_50", nfts = listOf(first), isFirstPage = true)

        // Act
        store.store(externalId = "pokemon_50", nfts = listOf(second), isFirstPage = false)

        // Assert
        assertThat(store.getSyncOrNull("mint_1")).isEqualTo(first)
        assertThat(store.getSyncOrNull("mint_2")).isEqualTo(second)
    }

    @Test
    fun `GIVEN a paged machine WHEN its first page stored again THEN cards no longer served drop out`() = runTest {
        // Arrange
        store.store(externalId = "pokemon_50", nfts = listOf(first), isFirstPage = true)
        store.store(externalId = "pokemon_50", nfts = listOf(second), isFirstPage = false)

        // Act
        store.store(externalId = "pokemon_50", nfts = listOf(second), isFirstPage = true)

        // Assert
        assertThat(store.getSyncOrNull("mint_1")).isNull()
        assertThat(store.getSyncOrNull("mint_2")).isEqualTo(second)
    }

    @Test
    fun `GIVEN a paged machine WHEN another machine stored THEN only the other one is kept`() = runTest {
        // Arrange
        store.store(externalId = "pokemon_50", nfts = listOf(first), isFirstPage = true)

        // Act
        store.store(externalId = "sports_25", nfts = listOf(second), isFirstPage = false)

        // Assert
        assertThat(store.getSyncOrNull("mint_1")).isNull()
        assertThat(store.getSyncOrNull("mint_2")).isEqualTo(second)
    }
}