package com.tangem.features.polymarket.impl.main.model

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.usecase.CheckPredictionWithdrawAvailabilityUseCase
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance

@OptIn(ExperimentalCoroutinesApi::class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class PredictionWithdrawAvailabilityTest {

    private val checkAvailability: CheckPredictionWithdrawAvailabilityUseCase = mockk()
    private val hasDepositAddress = MutableStateFlow<Boolean?>(value = true)

    @BeforeEach
    fun resetMocks() {
        clearMocks(checkAvailability)
        hasDepositAddress.value = true
        coEvery { checkAvailability(USER_WALLET_ID) } returns true
    }

    @Test
    fun `GIVEN the account status unknown WHEN observed THEN withdraw is loading unchecked`() = runTest {
        // Arrange
        hasDepositAddress.value = null
        val availability = createAvailability()

        // Act
        runCurrent()

        // Assert
        assertThat(availability.state.value).isEqualTo(PredictionWithdrawAvailability.State.LOADING)
        coVerify(exactly = 0) { checkAvailability(any()) }
    }

    @Test
    fun `GIVEN a deposit address and the bridge allows withdraw WHEN observed THEN withdraw is available`() = runTest {
        // Arrange
        val availability = createAvailability()

        // Act
        runCurrent()

        // Assert
        assertThat(availability.state.value).isEqualTo(PredictionWithdrawAvailability.State.AVAILABLE)
        coVerify(exactly = 1) { checkAvailability(USER_WALLET_ID) }
    }

    @Test
    fun `GIVEN a deposit address and the bridge refuses withdraw WHEN observed THEN withdraw is unavailable`() =
        runTest {
            // Arrange
            coEvery { checkAvailability(USER_WALLET_ID) } returns false
            val availability = createAvailability()

            // Act
            runCurrent()

            // Assert
            assertThat(availability.state.value).isEqualTo(PredictionWithdrawAvailability.State.UNAVAILABLE)
        }

    @Test
    fun `GIVEN no deposit address WHEN observed THEN withdraw is unavailable unchecked`() = runTest {
        // Arrange
        hasDepositAddress.value = false
        val availability = createAvailability()

        // Act
        runCurrent()

        // Assert
        assertThat(availability.state.value).isEqualTo(PredictionWithdrawAvailability.State.UNAVAILABLE)
        coVerify(exactly = 0) { checkAvailability(any()) }
    }

    @Test
    fun `GIVEN the account status unknown WHEN the address becomes known THEN withdraw is checked`() = runTest {
        // Arrange
        hasDepositAddress.value = null
        val availability = createAvailability()
        runCurrent()

        // Act
        hasDepositAddress.value = true
        runCurrent()

        // Assert
        assertThat(availability.state.value).isEqualTo(PredictionWithdrawAvailability.State.AVAILABLE)
        coVerify(exactly = 1) { checkAvailability(USER_WALLET_ID) }
    }

    @Test
    fun `GIVEN withdraw unavailable WHEN rechecked THEN withdraw is checked again`() = runTest {
        // Arrange
        coEvery { checkAvailability(USER_WALLET_ID) } returns false
        val availability = createAvailability()
        runCurrent()
        coEvery { checkAvailability(USER_WALLET_ID) } returns true

        // Act
        availability.recheck()
        runCurrent()

        // Assert
        coVerify(exactly = 2) { checkAvailability(USER_WALLET_ID) }
        assertThat(availability.state.value).isEqualTo(PredictionWithdrawAvailability.State.AVAILABLE)
    }

    @Test
    fun `GIVEN withdraw available WHEN rechecked and the bridge now refuses THEN withdraw becomes unavailable`() =
        runTest {
            // Arrange
            val availability = createAvailability()
            runCurrent()
            coEvery { checkAvailability(USER_WALLET_ID) } returns false

            // Act
            availability.recheck()
            runCurrent()

            // Assert
            coVerify(exactly = 2) { checkAvailability(USER_WALLET_ID) }
            assertThat(availability.state.value).isEqualTo(PredictionWithdrawAvailability.State.UNAVAILABLE)
        }

    @Test
    fun `GIVEN withdraw available WHEN a recheck is in flight THEN withdraw stays available`() = runTest {
        // Arrange
        val availability = createAvailability()
        runCurrent()
        val checkResult = CompletableDeferred<Boolean>()
        coEvery { checkAvailability(USER_WALLET_ID) } coAnswers { checkResult.await() }

        // Act
        availability.recheck()
        runCurrent()

        // Assert
        assertThat(availability.state.value).isEqualTo(PredictionWithdrawAvailability.State.AVAILABLE)
        checkResult.complete(false)
        runCurrent()
        assertThat(availability.state.value).isEqualTo(PredictionWithdrawAvailability.State.UNAVAILABLE)
    }

    @Test
    fun `GIVEN the first check in flight WHEN observed THEN withdraw is loading`() = runTest {
        // Arrange
        coEvery { checkAvailability(USER_WALLET_ID) } coAnswers { CompletableDeferred<Boolean>().await() }
        val availability = createAvailability()

        // Act
        runCurrent()

        // Assert
        assertThat(availability.state.value).isEqualTo(PredictionWithdrawAvailability.State.LOADING)
    }

    @Test
    fun `GIVEN unavailable for lack of an address WHEN the address appears THEN withdraw loads until the check ends`() =
        runTest {
            // Arrange
            hasDepositAddress.value = false
            val availability = createAvailability()
            runCurrent()
            val checkResult = CompletableDeferred<Boolean>()
            coEvery { checkAvailability(USER_WALLET_ID) } coAnswers { checkResult.await() }

            // Act
            hasDepositAddress.value = true
            runCurrent()

            // Assert
            assertThat(availability.state.value).isEqualTo(PredictionWithdrawAvailability.State.LOADING)
            checkResult.complete(true)
            runCurrent()
            assertThat(availability.state.value).isEqualTo(PredictionWithdrawAvailability.State.AVAILABLE)
        }

    @Test
    fun `GIVEN a recheck in flight WHEN the deposit address is lost THEN withdraw is unavailable at once`() = runTest {
        // Arrange
        val availability = createAvailability()
        runCurrent()
        coEvery { checkAvailability(USER_WALLET_ID) } coAnswers { CompletableDeferred<Boolean>().await() }
        availability.recheck()
        runCurrent()

        // Act
        hasDepositAddress.value = false
        runCurrent()

        // Assert
        assertThat(availability.state.value).isEqualTo(PredictionWithdrawAvailability.State.UNAVAILABLE)
    }

    private fun TestScope.createAvailability() = PredictionWithdrawAvailability(
        checkAvailability = checkAvailability,
        userWalletId = USER_WALLET_ID,
        hasDepositAddress = hasDepositAddress,
        scope = backgroundScope,
    )

    private companion object {
        val USER_WALLET_ID = UserWalletId(stringValue = "011")
    }
}