package com.tangem.features.polymarket.impl.main.model

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.account.PredictionAccountStatusValue
import com.tangem.domain.models.currency.CryptoCurrency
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
import java.math.BigDecimal

@OptIn(ExperimentalCoroutinesApi::class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class PredictionWithdrawAvailabilityTest {

    private val checkAvailability: CheckPredictionWithdrawAvailabilityUseCase = mockk()
    private val accountStatus = MutableStateFlow<PredictionAccountStatusValue>(ACTIVE)

    @BeforeEach
    fun resetMocks() {
        clearMocks(checkAvailability)
        accountStatus.value = ACTIVE
        coEvery { checkAvailability(any()) } returns true
    }

    @Test
    fun `GIVEN the account status unknown WHEN observed THEN withdraw is loading unchecked`() = runTest {
        // Arrange
        accountStatus.value = PredictionAccountStatusValue.Loading
        val availability = createAvailability()

        // Act
        runCurrent()

        // Assert
        assertThat(availability.state.value).isEqualTo(PredictionWithdrawAvailability.State.LOADING)
        coVerify(exactly = 0) { checkAvailability(any()) }
    }

    @Test
    fun `GIVEN the account status known WHEN observed THEN the status is checked`() = runTest {
        // Arrange
        coEvery { checkAvailability(ACTIVE) } returns false
        val availability = createAvailability()

        // Act
        runCurrent()

        // Assert
        assertThat(availability.state.value).isEqualTo(PredictionWithdrawAvailability.State.UNAVAILABLE)
        coVerify(exactly = 1) { checkAvailability(ACTIVE) }
    }

    @Test
    fun `GIVEN the account status unknown WHEN it becomes known THEN withdraw is checked`() = runTest {
        // Arrange
        accountStatus.value = PredictionAccountStatusValue.Loading
        val availability = createAvailability()
        runCurrent()

        // Act
        accountStatus.value = ACTIVE
        runCurrent()

        // Assert
        assertThat(availability.state.value).isEqualTo(PredictionWithdrawAvailability.State.AVAILABLE)
        coVerify(exactly = 1) { checkAvailability(ACTIVE) }
    }

    @Test
    fun `GIVEN a checked status WHEN only the balance changes THEN withdraw is not checked again`() = runTest {
        // Arrange
        val availability = createAvailability()
        runCurrent()

        // Act
        accountStatus.value = ACTIVE.copy(balance = BigDecimal.ONE)
        runCurrent()

        // Assert
        assertThat(availability.state.value).isEqualTo(PredictionWithdrawAvailability.State.AVAILABLE)
        coVerify(exactly = 1) { checkAvailability(any()) }
    }

    @Test
    fun `GIVEN withdraw checked WHEN the status becomes unknown again THEN the last value is kept`() = runTest {
        // Arrange
        val availability = createAvailability()
        runCurrent()

        // Act
        accountStatus.value = PredictionAccountStatusValue.Loading
        runCurrent()

        // Assert
        assertThat(availability.state.value).isEqualTo(PredictionWithdrawAvailability.State.AVAILABLE)
        coVerify(exactly = 1) { checkAvailability(any()) }
    }

    @Test
    fun `GIVEN withdraw unavailable WHEN rechecked THEN withdraw is checked again`() = runTest {
        // Arrange
        coEvery { checkAvailability(ACTIVE) } returns false
        val availability = createAvailability()
        runCurrent()
        coEvery { checkAvailability(ACTIVE) } returns true

        // Act
        availability.recheck()
        runCurrent()

        // Assert
        coVerify(exactly = 2) { checkAvailability(ACTIVE) }
        assertThat(availability.state.value).isEqualTo(PredictionWithdrawAvailability.State.AVAILABLE)
    }

    @Test
    fun `GIVEN withdraw available WHEN a recheck is in flight THEN withdraw stays available`() = runTest {
        // Arrange
        val availability = createAvailability()
        runCurrent()
        val checkResult = CompletableDeferred<Boolean>()
        coEvery { checkAvailability(ACTIVE) } coAnswers { checkResult.await() }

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
        coEvery { checkAvailability(ACTIVE) } coAnswers { CompletableDeferred<Boolean>().await() }
        val availability = createAvailability()

        // Act
        runCurrent()

        // Assert
        assertThat(availability.state.value).isEqualTo(PredictionWithdrawAvailability.State.LOADING)
    }

    @Test
    fun `GIVEN withdraw unavailable WHEN the deposit address appears THEN withdraw loads until the check ends`() =
        runTest {
            // Arrange
            accountStatus.value = WITHOUT_ADDRESS
            coEvery { checkAvailability(WITHOUT_ADDRESS) } returns false
            val availability = createAvailability()
            runCurrent()
            val checkResult = CompletableDeferred<Boolean>()
            coEvery { checkAvailability(ACTIVE) } coAnswers { checkResult.await() }

            // Act
            accountStatus.value = ACTIVE
            runCurrent()

            // Assert
            assertThat(availability.state.value).isEqualTo(PredictionWithdrawAvailability.State.LOADING)
            checkResult.complete(true)
            runCurrent()
            assertThat(availability.state.value).isEqualTo(PredictionWithdrawAvailability.State.AVAILABLE)
        }

    @Test
    fun `GIVEN a recheck in flight WHEN the deposit address is lost THEN the late result is dropped`() = runTest {
        // Arrange
        val availability = createAvailability()
        runCurrent()
        val checkResult = CompletableDeferred<Boolean>()
        coEvery { checkAvailability(ACTIVE) } coAnswers { checkResult.await() }
        coEvery { checkAvailability(WITHOUT_ADDRESS) } returns false
        availability.recheck()
        runCurrent()

        // Act
        accountStatus.value = WITHOUT_ADDRESS
        runCurrent()
        checkResult.complete(true)
        runCurrent()

        // Assert
        assertThat(availability.state.value).isEqualTo(PredictionWithdrawAvailability.State.UNAVAILABLE)
    }

    private fun TestScope.createAvailability() = PredictionWithdrawAvailability(
        checkAvailability = checkAvailability,
        accountStatus = accountStatus,
        scope = backgroundScope,
    )

    private companion object {
        val ACTIVE = PredictionAccountStatusValue.Active(
            source = StatusSource.ACTUAL,
            balance = BigDecimal.TEN,
            fiatRate = BigDecimal.ONE,
            depositCurrency = mockk<CryptoCurrency.Token>(relaxed = true),
            depositAddress = "0xbridge0000000000000000000000000000000001",
        )
        val WITHOUT_ADDRESS = ACTIVE.copy(depositAddress = null)
    }
}