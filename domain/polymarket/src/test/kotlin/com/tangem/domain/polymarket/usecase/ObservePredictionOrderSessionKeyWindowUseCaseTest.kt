package com.tangem.domain.polymarket.usecase

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.sessionkey.operation.PolymarketSessionKeyOperation
import com.tangem.domain.polymarket.sessionkey.operation.PolymarketSessionKeyOperationRequest
import com.tangem.domain.polymarket.sessionkey.operation.PolymarketSessionKeyOperationStage
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.time.Duration

@OptIn(ExperimentalCoroutinesApi::class)
internal class ObservePredictionOrderSessionKeyWindowUseCaseTest {

    private val operation = MutableStateFlow<PolymarketSessionKeyOperation?>(null)
    private val observeOperation: ObservePolymarketSessionKeyOperationUseCase = mockk {
        every { this@mockk(USER_WALLET_ID) } returns operation
    }
    private val getWindow: GetPredictionOrderSessionKeyWindowUseCase = mockk()
    private val useCase = ObservePredictionOrderSessionKeyWindowUseCase(
        observeSessionKeyOperationUseCase = observeOperation,
        getPredictionOrderSessionKeyWindowUseCase = getWindow,
    )

    @BeforeEach
    fun setUp() {
        operation.value = null
        clearMocks(getWindow)
    }

    @Test
    fun `GIVEN no key operation WHEN observed THEN the window is read once`() = runTest {
        // Arrange
        coEvery { getWindow(USER_WALLET_ID) } returns WINDOW

        // Act
        val windows = collect()
        advanceTimeBy(delayTimeMillis = HOUR_MILLIS)
        runCurrent()

        // Assert
        assertThat(windows).containsExactly(WINDOW)
    }

    @Test
    fun `GIVEN a key operation running WHEN it finishes THEN the window is read again`() = runTest {
        // Arrange
        operation.value = REVOKING
        coEvery { getWindow(USER_WALLET_ID) } returnsMany listOf(null, WINDOW)
        val windows = collect()

        // Act
        operation.value = null
        runCurrent()

        // Assert
        assertThat(windows).containsExactly(null, WINDOW).inOrder()
    }

    @Test
    fun `GIVEN no key operation WHEN one starts THEN the window is read again`() = runTest {
        // Arrange
        coEvery { getWindow(USER_WALLET_ID) } returnsMany listOf(WINDOW, null)
        val windows = collect()

        // Act
        operation.value = REVOKING
        runCurrent()

        // Assert
        assertThat(windows).containsExactly(WINDOW, null).inOrder()
    }

    @Test
    fun `GIVEN a key operation running WHEN its stage changes THEN the window is not read again`() = runTest {
        // Arrange
        operation.value = REVOKING
        coEvery { getWindow(USER_WALLET_ID) } returns null
        collect()

        // Act
        operation.value = REVOKING.copy(stage = PolymarketSessionKeyOperationStage.REVOKED, targetAddress = null)
        runCurrent()

        // Assert
        coVerify(exactly = 1) { getWindow(USER_WALLET_ID) }
    }

    @Test
    fun `GIVEN a slow read WHEN the operation ends meanwhile THEN only the latest read is emitted`() = runTest {
        // Arrange
        operation.value = REVOKING
        coEvery { getWindow(USER_WALLET_ID) } coAnswers {
            delay(timeMillis = SLOW_READ_MILLIS)
            null
        } coAndThen { WINDOW }
        val windows = collect()

        // Act
        operation.value = null
        runCurrent()

        // Assert
        assertThat(windows).containsExactly(WINDOW)
    }

    private fun TestScope.collect(): List<Duration?> {
        val windows = mutableListOf<Duration?>()
        backgroundScope.launch { useCase(USER_WALLET_ID).collect(windows::add) }
        runCurrent()
        return windows
    }

    private companion object {
        val USER_WALLET_ID = UserWalletId("011")
        val WINDOW: Duration = Duration.ofMinutes(3)
        const val HOUR_MILLIS = 3_600_000L
        const val SLOW_READ_MILLIS = 5_000L
        val REVOKING = PolymarketSessionKeyOperation(
            id = 1L,
            request = PolymarketSessionKeyOperationRequest.Revoke(sessionKeyAddress = "0xheld"),
            targetAddress = "0xheld",
            stage = PolymarketSessionKeyOperationStage.REVOKING,
        )
    }
}