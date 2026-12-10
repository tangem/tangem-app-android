package com.tangem.domain.collectibles.usecase

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.collectibles.models.CollectiblesRegionStatus
import com.tangem.domain.collectibles.repository.CollectiblesRepository
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import org.junit.jupiter.params.provider.ValueSource

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class GetCollectiblesRegionStatusUseCaseTest {

    private val repository: CollectiblesRepository = mockk()

    private val useCase = GetCollectiblesRegionStatusUseCase(repository)

    @BeforeEach
    fun resetMocks() {
        clearMocks(repository)
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN the backend verdict WHEN invoke THEN it is returned`(status: CollectiblesRegionStatus) = runTest {
        // Arrange
        coEvery { repository.getRegionStatus(WALLET_ID, any()) } returns status

        // Act
        val actual = useCase(WALLET_ID)

        // Assert
        assertThat(actual).isEqualTo(status)
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `GIVEN skip cache WHEN invoke THEN it reaches the repository`(skipCache: Boolean) = runTest {
        // Arrange
        coEvery { repository.getRegionStatus(any(), any()) } returns CollectiblesRegionStatus.Allowed

        // Act
        useCase(WALLET_ID, skipCache = skipCache)

        // Assert
        coVerify(exactly = 1) { repository.getRegionStatus(userWalletId = WALLET_ID, skipCache = skipCache) }
    }

    @ParameterizedTest
    @MethodSource("provideLastKnownVerdicts")
    fun `GIVEN repository throws WHEN invoke THEN the region is unknown with the last known verdict`(
        lastKnown: CollectiblesRegionStatus?,
    ) = runTest {
        // Arrange
        coEvery { repository.getRegionStatus(any(), any()) } throws IllegalStateException("backend is down")
        coEvery { repository.getCachedRegionStatus() } returns lastKnown

        // Act
        val actual = useCase(WALLET_ID, skipCache = true)

        // Assert
        assertThat(actual).isEqualTo(CollectiblesRegionStatus.Unknown(lastKnown = lastKnown))
    }

    private fun provideLastKnownVerdicts() = listOf(
        null,
        CollectiblesRegionStatus.Allowed,
        CollectiblesRegionStatus.Restricted(countryCode = "US"),
    )

    private fun provideTestModels() = listOf(
        CollectiblesRegionStatus.Allowed,
        CollectiblesRegionStatus.Restricted(countryCode = null),
        CollectiblesRegionStatus.Restricted(countryCode = "US"),
    )

    private companion object {

        val WALLET_ID = UserWalletId("aa")
    }
}