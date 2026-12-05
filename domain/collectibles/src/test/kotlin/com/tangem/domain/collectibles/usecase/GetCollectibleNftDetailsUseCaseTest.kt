package com.tangem.domain.collectibles.usecase

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.collectibles.CollectiblesModelFactory.createInventoryItem
import com.tangem.domain.collectibles.CollectiblesModelFactory.userWalletId
import com.tangem.domain.collectibles.models.CollectibleBuybackOffer
import com.tangem.domain.collectibles.models.CollectibleInventoryItem
import com.tangem.domain.collectibles.models.CollectibleNftOwnership
import com.tangem.domain.collectibles.models.CollectiblesError
import com.tangem.domain.collectibles.repository.CollectiblesInventoryRepository
import com.tangem.domain.collectibles.repository.CollectiblesRepository
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.math.BigDecimal

internal class GetCollectibleNftDetailsUseCaseTest {

    private val inventoryRepository: CollectiblesInventoryRepository = mockk()
    private val collectiblesRepository: CollectiblesRepository = mockk()

    private val useCase = GetCollectibleNftDetailsUseCase(inventoryRepository, collectiblesRepository)

    private val nft = createInventoryItem(nftAddress = NFT_ADDRESS, cardName = "Tom Brady").nft
    private val offer = CollectibleBuybackOffer(amount = BigDecimal("11.05"), expiresAt = null)

    @BeforeEach
    fun resetMocks() {
        clearMocks(inventoryRepository, collectiblesRepository)
    }

    @Test
    fun `GIVEN an owned card in the inventory WHEN invoke THEN returns it without a request`() = runTest {
        // Arrange
        val item = createInventoryItem(nftAddress = NFT_ADDRESS, hasBuyback = true)
        coEvery { inventoryRepository.getByAddress(userWalletId, NFT_ADDRESS) } returns item

        // Act
        val actual = invoke(CollectibleNftOwnership.Owned)

        // Assert
        assertThat(actual).isEqualTo(item.right())
        coVerify(exactly = 0) { collectiblesRepository.getNftMetadata(any(), any()) }
        coVerify(exactly = 0) { collectiblesRepository.getBuybackOffer(any(), any()) }
    }

    @Test
    fun `GIVEN an owned card missing from the inventory WHEN invoke THEN its metadata and offer are read`() =
        runTest {
            // Arrange
            coEvery { inventoryRepository.getByAddress(userWalletId, NFT_ADDRESS) } returns null
            coEvery { collectiblesRepository.getNftMetadata(userWalletId, NFT_ADDRESS) } returns nft
            coEvery { collectiblesRepository.getBuybackOffer(userWalletId, NFT_ADDRESS) } returns offer

            // Act
            val actual = invoke(CollectibleNftOwnership.Owned)

            // Assert
            assertThat(actual).isEqualTo(CollectibleInventoryItem(nft = nft, buybackOffer = offer).right())
            coVerify(exactly = 0) { collectiblesRepository.getPrizePoolNft(any()) }
        }

    @Test
    fun `GIVEN the offer of an owned card cannot be read WHEN invoke THEN the card opens without one`() = runTest {
        // Arrange
        coEvery { inventoryRepository.getByAddress(any(), any()) } returns null
        coEvery { collectiblesRepository.getNftMetadata(userWalletId, NFT_ADDRESS) } returns nft
        coEvery { collectiblesRepository.getBuybackOffer(any(), any()) } throws IllegalStateException()

        // Act
        val actual = invoke(CollectibleNftOwnership.Owned)

        // Assert
        assertThat(actual).isEqualTo(CollectibleInventoryItem(nft = nft, buybackOffer = null).right())
    }

    @Test
    fun `GIVEN a prize in the prize pool WHEN invoke THEN returns it without a request`() = runTest {
        // Arrange
        coEvery { collectiblesRepository.getPrizePoolNft(NFT_ADDRESS) } returns nft

        // Act
        val actual = invoke(CollectibleNftOwnership.NotOwned)

        // Assert
        assertThat(actual).isEqualTo(CollectibleInventoryItem(nft = nft, buybackOffer = null).right())
        coVerify(exactly = 0) { inventoryRepository.getByAddress(any(), any()) }
        coVerify(exactly = 0) { collectiblesRepository.getNftMetadata(any(), any()) }
    }

    @Test
    fun `GIVEN a prize missing from the prize pool WHEN invoke THEN its metadata is read without an offer`() =
        runTest {
            // Arrange
            coEvery { collectiblesRepository.getPrizePoolNft(NFT_ADDRESS) } returns null
            coEvery { collectiblesRepository.getNftMetadata(userWalletId, NFT_ADDRESS) } returns nft

            // Act
            val actual = invoke(CollectibleNftOwnership.NotOwned)

            // Assert
            assertThat(actual).isEqualTo(CollectibleInventoryItem(nft = nft, buybackOffer = null).right())
            coVerify(exactly = 0) { collectiblesRepository.getBuybackOffer(any(), any()) }
        }

    @Test
    fun `GIVEN the metadata cannot be read WHEN invoke THEN returns an Api error carrying the cause`() = runTest {
        // Arrange
        val cause = IllegalStateException("no such collectible")
        coEvery { collectiblesRepository.getPrizePoolNft(any()) } returns null
        coEvery { collectiblesRepository.getNftMetadata(any(), any()) } throws cause

        // Act
        val actual = invoke(CollectibleNftOwnership.NotOwned)

        // Assert
        assertThat(actual).isEqualTo(CollectiblesError.Api(cause).left())
    }

    private suspend fun invoke(ownership: CollectibleNftOwnership) =
        useCase(userWalletId = userWalletId, nftAddress = NFT_ADDRESS, ownership = ownership)

    private companion object {
        const val NFT_ADDRESS = "nft_1"
    }
}