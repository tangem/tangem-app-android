package com.tangem.domain.collectibles.usecase

import arrow.core.getOrElse
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

internal class GetCollectibleRecentOpeningsUseCaseTest {

    private val useCase = GetCollectibleRecentOpeningsUseCase()

    @Test
    fun `GIVEN a machine WHEN invoke THEN returns openings`() = runTest {
        // Act
        val actual = useCase(externalId = "pokemon_50")

        // Assert
        assertThat(actual.getOrElse { error("Expected openings") }).isNotEmpty()
    }
}