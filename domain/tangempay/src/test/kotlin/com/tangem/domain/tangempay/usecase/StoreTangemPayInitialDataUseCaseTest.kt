package com.tangem.domain.tangempay.usecase

import arrow.core.Either
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.model.TangemPayInitialData
import com.tangem.domain.tangempay.repository.OnboardingRepository
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

internal class StoreTangemPayInitialDataUseCaseTest {

    private val repository: OnboardingRepository = mockk()
    private val initialData: TangemPayInitialData = mockk()

    private val useCase = StoreTangemPayInitialDataUseCase(repository = repository)

    @BeforeEach
    fun resetMocks() {
        clearMocks(repository)
    }

    @Test
    fun `GIVEN initial data WHEN invoke THEN stored`() = runTest {
        // Arrange
        coEvery { repository.storeInitialData(USER_WALLET_ID, initialData) } returns Unit

        // Act
        val actual = useCase(USER_WALLET_ID, initialData)

        // Assert
        assertThat(actual).isEqualTo(Either.Right(Unit))
        coVerify(exactly = 1) { repository.storeInitialData(USER_WALLET_ID, initialData) }
    }

    @Test
    fun `GIVEN storing throws WHEN invoke THEN error returned`() = runTest {
        // Arrange
        val error = IllegalStateException("storage")
        coEvery { repository.storeInitialData(USER_WALLET_ID, initialData) } throws error

        // Act
        val actual = useCase(USER_WALLET_ID, initialData)

        // Assert
        assertThat(actual).isEqualTo(Either.Left(error))
    }

    private companion object {
        val USER_WALLET_ID = UserWalletId("011")
    }
}