package com.tangem.domain.collectibles.usecase

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.collectibles.CollectiblesModelFactory.userWalletId
import com.tangem.domain.collectibles.models.CollectiblesError
import com.tangem.domain.collectibles.repository.CollectiblesInventoryRepository
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

internal class RemoveCollectibleFromInventoryUseCaseTest {

    private val repository: CollectiblesInventoryRepository = mockk()

    private val useCase = RemoveCollectibleFromInventoryUseCase(repository)

    @BeforeEach
    fun resetMocks() {
        clearMocks(repository)
    }

    @Test
    fun `GIVEN the repository removes the card WHEN invoke THEN returns right`() = runTest {
        // Arrange
        coEvery { repository.remove(userWalletId, NFT_ADDRESS) } returns Unit.right()

        // Act
        val actual = useCase(userWalletId, NFT_ADDRESS)

        // Assert
        assertThat(actual).isEqualTo(Unit.right())
        coVerify(exactly = 1) { repository.remove(userWalletId, NFT_ADDRESS) }
    }

    @Test
    fun `GIVEN the repository fails WHEN invoke THEN returns its error`() = runTest {
        // Arrange
        val error = CollectiblesError.Unknown(IllegalStateException())
        coEvery { repository.remove(userWalletId, NFT_ADDRESS) } returns error.left()

        // Act
        val actual = useCase(userWalletId, NFT_ADDRESS)

        // Assert
        assertThat(actual).isEqualTo(error.left())
    }

    private companion object {
        const val NFT_ADDRESS = "nft_1"
    }
}