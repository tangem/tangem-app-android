package com.tangem.domain.collectibles.usecase

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.collectibles.CollectiblesModelFactory.createInventoryItem
import com.tangem.domain.collectibles.CollectiblesModelFactory.userWalletId
import com.tangem.domain.collectibles.models.CollectiblesError
import com.tangem.domain.collectibles.repository.CollectiblesInventoryRepository
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

internal class GetCollectibleInventoryItemUseCaseTest {

    private val repository: CollectiblesInventoryRepository = mockk()

    private val useCase = GetCollectibleInventoryItemUseCase(repository)

    @BeforeEach
    fun resetMocks() {
        clearMocks(repository)
    }

    @Test
    fun `GIVEN the card is in the inventory WHEN invoke THEN returns it`() = runTest {
        // Arrange
        val item = createInventoryItem(nftAddress = NFT_ADDRESS)
        coEvery { repository.getByAddress(userWalletId, NFT_ADDRESS) } returns item.right()

        // Act
        val actual = useCase(userWalletId, NFT_ADDRESS)

        // Assert
        assertThat(actual).isEqualTo(item.right())
    }

    @Test
    fun `GIVEN the card is not in the inventory WHEN invoke THEN returns an Unknown error`() = runTest {
        // Arrange
        coEvery { repository.getByAddress(userWalletId, NFT_ADDRESS) } returns null.right()

        // Act
        val actual = useCase(userWalletId, NFT_ADDRESS).leftOrNull()

        // Assert
        assertThat(actual).isInstanceOf(CollectiblesError.Unknown::class.java)
        assertThat(actual?.cause).isInstanceOf(NoSuchElementException::class.java)
    }

    @Test
    fun `GIVEN reading the inventory fails WHEN invoke THEN the error is returned`() = runTest {
        // Arrange
        val error = CollectiblesError.Api(IllegalStateException("moralis"))
        coEvery { repository.getByAddress(userWalletId, NFT_ADDRESS) } returns error.left()

        // Act
        val actual = useCase(userWalletId, NFT_ADDRESS)

        // Assert
        assertThat(actual).isEqualTo(error.left())
    }

    private companion object {
        const val NFT_ADDRESS = "nft_1"
    }
}