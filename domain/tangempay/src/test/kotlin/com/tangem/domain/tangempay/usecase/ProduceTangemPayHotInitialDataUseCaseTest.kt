package com.tangem.domain.tangempay.usecase

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.tangempay.repository.OnboardingRepository
import com.tangem.hot.sdk.model.UnlockHotWallet
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

internal class ProduceTangemPayHotInitialDataUseCaseTest {

    private val repository: OnboardingRepository = mockk()
    private val hotWallet: UserWallet.Hot = mockk()
    private val unlockHotWallet: UnlockHotWallet = mockk()

    private val useCase = ProduceTangemPayHotInitialDataUseCase(repository = repository)

    @BeforeEach
    fun resetMocks() {
        clearMocks(repository)
    }

    @Test
    fun `GIVEN repository produces data with the given unlock WHEN invoke THEN Right`() = runTest {
        // Arrange
        coEvery { repository.produceHotInitialData(hotWallet, unlockHotWallet) } returns Unit.right()

        // Act
        val actual = useCase(hotWallet, unlockHotWallet)

        // Assert
        assertThat(actual).isEqualTo(Unit.right())
    }

    @Test
    fun `GIVEN repository fails WHEN invoke THEN error returned`() = runTest {
        // Arrange
        val error = IllegalStateException("unlock")
        coEvery { repository.produceHotInitialData(hotWallet, unlockHotWallet) } returns error.left()

        // Act
        val actual = useCase(hotWallet, unlockHotWallet)

        // Assert
        assertThat(actual).isEqualTo(error.left())
    }
}