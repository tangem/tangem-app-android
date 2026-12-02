package com.tangem.features.polymarket.impl.main.model

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.approval.PolymarketContracts
import com.tangem.domain.polymarket.model.PolymarketChainFamily
import com.tangem.domain.polymarket.model.PolymarketDepositNetwork
import com.tangem.domain.polymarket.model.PolymarketDepositTarget
import com.tangem.domain.polymarket.model.PolymarketDepositToken
import com.tangem.domain.polymarket.usecase.CheckPredictionWithdrawAvailabilityUseCase
import com.tangem.features.polymarket.impl.common.funding.RequisitesState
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
    private val requisites = MutableStateFlow<RequisitesState>(RequisitesState.Loading)
    private val hasDepositAddress = MutableStateFlow(value = true)

    @BeforeEach
    fun resetMocks() {
        clearMocks(checkAvailability)
        requisites.value = RequisitesState.Loading
        hasDepositAddress.value = true
        coEvery { checkAvailability(USER_WALLET_ID) } returns true
    }

    @Test
    fun `GIVEN requisites loading WHEN observed THEN withdraw is loading`() = runTest {
        // Arrange
        val availability = createAvailability()

        // Act
        runCurrent()

        // Assert
        assertThat(availability.state.value).isEqualTo(PredictionWithdrawAvailability.State.LOADING)
    }

    @Test
    fun `GIVEN requisites ready WHEN observed THEN withdraw is available unchecked`() = runTest {
        // Arrange
        val availability = createAvailability()

        // Act
        requisites.value = READY
        runCurrent()

        // Assert
        assertThat(availability.state.value).isEqualTo(PredictionWithdrawAvailability.State.AVAILABLE)
        coVerify(exactly = 0) { checkAvailability(any()) }
    }

    @Test
    fun `GIVEN requisites failed and the bridge allows withdraw WHEN observed THEN withdraw is available`() = runTest {
        // Arrange
        val availability = createAvailability()

        // Act
        requisites.value = RequisitesState.Failed
        runCurrent()

        // Assert
        assertThat(availability.state.value).isEqualTo(PredictionWithdrawAvailability.State.AVAILABLE)
    }

    @Test
    fun `GIVEN requisites failed and the bridge refuses withdraw WHEN observed THEN withdraw is unavailable`() =
        runTest {
            // Arrange
            coEvery { checkAvailability(USER_WALLET_ID) } returns false
            val availability = createAvailability()

            // Act
            requisites.value = RequisitesState.Failed
            runCurrent()

            // Assert
            assertThat(availability.state.value).isEqualTo(PredictionWithdrawAvailability.State.UNAVAILABLE)
        }

    @Test
    fun `GIVEN requisites failed and no deposit address WHEN observed THEN withdraw is unavailable unchecked`() =
        runTest {
            // Arrange
            hasDepositAddress.value = false
            val availability = createAvailability()

            // Act
            requisites.value = RequisitesState.Failed
            runCurrent()

            // Assert
            assertThat(availability.state.value).isEqualTo(PredictionWithdrawAvailability.State.UNAVAILABLE)
            coVerify(exactly = 0) { checkAvailability(any()) }
        }

    @Test
    fun `GIVEN no deposit address WHEN the address becomes known THEN withdraw is checked`() = runTest {
        // Arrange
        hasDepositAddress.value = false
        val availability = createAvailability()
        requisites.value = RequisitesState.Failed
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
        requisites.value = RequisitesState.Failed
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
            requisites.value = RequisitesState.Failed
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
    fun `GIVEN requisites ready WHEN rechecked THEN withdraw stays available unchecked`() = runTest {
        // Arrange
        val availability = createAvailability()
        requisites.value = READY
        runCurrent()

        // Act
        availability.recheck()
        runCurrent()

        // Assert
        coVerify(exactly = 0) { checkAvailability(any()) }
        assertThat(availability.state.value).isEqualTo(PredictionWithdrawAvailability.State.AVAILABLE)
    }

    @Test
    fun `GIVEN a check in flight WHEN requisites become ready THEN the late refusal is dropped`() = runTest {
        // Arrange
        val checkResult = CompletableDeferred<Boolean>()
        coEvery { checkAvailability(USER_WALLET_ID) } coAnswers { checkResult.await() }
        val availability = createAvailability()
        requisites.value = RequisitesState.Failed
        runCurrent()

        // Act
        requisites.value = READY
        runCurrent()
        checkResult.complete(false)
        runCurrent()

        // Assert
        assertThat(availability.state.value).isEqualTo(PredictionWithdrawAvailability.State.AVAILABLE)
    }

    @Test
    fun `GIVEN withdraw available WHEN a recheck is in flight THEN withdraw stays available`() = runTest {
        // Arrange
        val availability = createAvailability()
        requisites.value = RequisitesState.Failed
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
        requisites.value = RequisitesState.Failed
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
            requisites.value = RequisitesState.Failed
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
        requisites.value = RequisitesState.Failed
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
        requisites = requisites,
        hasDepositAddress = hasDepositAddress,
        scope = backgroundScope,
    )

    private companion object {
        val USER_WALLET_ID = UserWalletId(stringValue = "011")

        val READY = RequisitesState.Ready(
            target = PolymarketDepositTarget(
                network = PolymarketDepositNetwork(
                    chainId = PolymarketContracts.CHAIN_ID.toString(),
                    chainName = "Polygon",
                    family = PolymarketChainFamily.EVM,
                    address = "0xrequisites",
                    tokens = emptyList(),
                ),
                token = PolymarketDepositToken(
                    symbol = "USDC",
                    address = PolymarketContracts.USDC_TOKEN_ADDRESS,
                    decimals = 6,
                    minCheckoutUsd = BigDecimal(2),
                ),
            ),
            options = emptyList(),
        )
    }
}