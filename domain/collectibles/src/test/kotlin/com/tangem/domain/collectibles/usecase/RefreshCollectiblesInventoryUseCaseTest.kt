package com.tangem.domain.collectibles.usecase

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.collectibles.CollectiblesModelFactory.userWalletId
import com.tangem.domain.collectibles.models.CollectiblesError
import com.tangem.domain.collectibles.repository.CollectiblesInventoryRepository
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

internal class RefreshCollectiblesInventoryUseCaseTest {

    private val repository: CollectiblesInventoryRepository = mockk()

    private val useCase = RefreshCollectiblesInventoryUseCase(repository)

    @BeforeEach
    fun resetMocks() {
        clearMocks(repository)
    }

    @Test
    fun `GIVEN refresh succeeds WHEN invoke THEN returns right`() = runTest {
        // Arrange
        coEvery { repository.refresh(userWalletId) } returns Unit.right()

        // Act
        val actual = useCase(userWalletId)

        // Assert
        assertThat(actual).isEqualTo(Unit.right())
    }

    @Test
    fun `GIVEN refresh fails WHEN invoke THEN the error is returned`() = runTest {
        // Arrange
        val error = CollectiblesError.Api(IllegalStateException("backend is down"))
        coEvery { repository.refresh(userWalletId) } returns error.left()

        // Act
        val actual = useCase(userWalletId)

        // Assert
        assertThat(actual).isEqualTo(error.left())
    }
}