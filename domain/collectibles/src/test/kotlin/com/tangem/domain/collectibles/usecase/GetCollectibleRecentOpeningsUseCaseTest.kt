package com.tangem.domain.collectibles.usecase

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.collectibles.models.CollectibleRecentOpening
import com.tangem.domain.collectibles.models.CollectiblesError
import com.tangem.domain.collectibles.repository.CollectiblesRepository
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

internal class GetCollectibleRecentOpeningsUseCaseTest {

    private val repository: CollectiblesRepository = mockk()

    private val useCase = GetCollectibleRecentOpeningsUseCase(repository)

    @BeforeEach
    fun resetMocks() {
        clearMocks(repository)
    }

    @Test
    fun `GIVEN repository returns openings WHEN invoke THEN returns them on the right`() = runTest {
        // Arrange
        val openings = listOf(mockk<CollectibleRecentOpening>())
        coEvery { repository.getRecentOpenings("pokemon_50") } returns openings

        // Act
        val actual = useCase(externalId = "pokemon_50")

        // Assert
        assertThat(actual).isEqualTo(openings.right())
    }

    @Test
    fun `GIVEN repository throws WHEN invoke THEN returns an Api error carrying the cause`() = runTest {
        // Arrange
        val cause = IllegalStateException("no such machine")
        coEvery { repository.getRecentOpenings(any()) } throws cause

        // Act
        val actual = useCase(externalId = "pokemon_50")

        // Assert
        assertThat(actual).isEqualTo(CollectiblesError.Api(cause).left())
    }
}