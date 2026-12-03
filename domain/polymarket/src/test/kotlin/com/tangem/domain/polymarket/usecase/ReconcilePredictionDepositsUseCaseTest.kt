package com.tangem.domain.polymarket.usecase

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.PolymarketActivityRepository
import com.tangem.domain.polymarket.model.PolymarketActivityError
import com.tangem.domain.polymarket.model.PolymarketAddresses
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import kotlin.time.Duration.Companion.seconds

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class ReconcilePredictionDepositsUseCaseTest {

    private val activityRepository: PolymarketActivityRepository = mockk()
    private val deriveAddresses: DerivePolymarketAddressesUseCase = mockk()

    private lateinit var useCase: ReconcilePredictionDepositsUseCase

    @BeforeEach
    fun setUp() {
        clearMocks(activityRepository, deriveAddresses)
        coEvery { deriveAddresses.stored(WALLET_ID) } returns ADDRESSES
        coEvery { deriveAddresses.stored(OTHER_WALLET_ID) } returns OTHER_ADDRESSES
        coEvery { activityRepository.reconcileDeposits(any()) } returns 5.seconds.right()
        useCase = ReconcilePredictionDepositsUseCase(
            activityRepository = activityRepository,
            deriveAddresses = deriveAddresses,
        )
    }

    @Test
    fun `GIVEN stored addresses WHEN invoked THEN deposits scan is requested and Right returned`() = runTest {
        // Act
        val actual = useCase(WALLET_ID)

        // Assert
        assertThat(actual).isEqualTo(Unit.right())
        coVerify(exactly = 1) { activityRepository.reconcileDeposits(ADDRESSES) }
    }

    @Test
    fun `GIVEN no stored addresses WHEN invoked THEN repository is not called and Right returned`() = runTest {
        // Arrange
        coEvery { deriveAddresses.stored(WALLET_ID) } returns null

        // Act
        val actual = useCase(WALLET_ID)

        // Assert
        assertThat(actual).isEqualTo(Unit.right())
        coVerify(exactly = 0) { activityRepository.reconcileDeposits(any()) }
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN repository fails WHEN invoked THEN error is propagated`(error: PolymarketActivityError) = runTest {
        // Arrange
        coEvery { activityRepository.reconcileDeposits(ADDRESSES) } returns error.left()

        // Act
        val actual = useCase(WALLET_ID)

        // Assert
        assertThat(actual).isEqualTo(error.left())
    }

    @Test
    fun `GIVEN same wallet WHEN onLaunch is called twice THEN one scan is requested`() = runTest {
        // Act
        useCase.onLaunch(WALLET_ID)
        useCase.onLaunch(WALLET_ID)

        // Assert
        coVerify(exactly = 1) { activityRepository.reconcileDeposits(ADDRESSES) }
    }

    @Test
    fun `GIVEN two wallets WHEN onLaunch is called for each THEN one scan per wallet is requested`() = runTest {
        // Act
        useCase.onLaunch(WALLET_ID)
        useCase.onLaunch(OTHER_WALLET_ID)
        useCase.onLaunch(WALLET_ID)
        useCase.onLaunch(OTHER_WALLET_ID)

        // Assert
        coVerify(exactly = 1) { activityRepository.reconcileDeposits(ADDRESSES) }
        coVerify(exactly = 1) { activityRepository.reconcileDeposits(OTHER_ADDRESSES) }
    }

    @Test
    fun `GIVEN launch scan failed WHEN onLaunch is called again THEN scan is requested again`() = runTest {
        // Arrange
        coEvery {
            activityRepository.reconcileDeposits(ADDRESSES)
        } returns PolymarketActivityError.Network.left() andThen 5.seconds.right()

        // Act
        useCase.onLaunch(WALLET_ID)
        useCase.onLaunch(WALLET_ID)
        useCase.onLaunch(WALLET_ID)

        // Assert
        coVerify(exactly = 2) { activityRepository.reconcileDeposits(ADDRESSES) }
    }

    @Test
    fun `GIVEN launch scan cancelled mid-flight WHEN onLaunch is called again THEN scan is requested again`() = runTest {
        // Arrange
        coEvery { activityRepository.reconcileDeposits(ADDRESSES) } coAnswers { awaitCancellation() }
        val interrupted = launch { useCase.onLaunch(WALLET_ID) }
        runCurrent()
        interrupted.cancel()
        runCurrent()
        coEvery { activityRepository.reconcileDeposits(ADDRESSES) } returns 5.seconds.right()

        // Act
        useCase.onLaunch(WALLET_ID)
        useCase.onLaunch(WALLET_ID)

        // Assert
        coVerify(exactly = 2) { activityRepository.reconcileDeposits(ADDRESSES) }
    }

    private fun provideTestModels() = listOf(
        PolymarketActivityError.Network,
        PolymarketActivityError.WalletNotAuthorized,
        PolymarketActivityError.Unknown(httpCode = 500, detail = "boom"),
    )

    private companion object {
        val WALLET_ID = UserWalletId("011")
        val OTHER_WALLET_ID = UserWalletId("022")
        val ADDRESSES = PolymarketAddresses(
            ownerAddress = "0x00000000000000000000000000000000000000aa",
            depositWalletAddress = "0x00000000000000000000000000000000000000bb",
            userWalletId = WALLET_ID,
        )
        val OTHER_ADDRESSES = PolymarketAddresses(
            ownerAddress = "0x00000000000000000000000000000000000000cc",
            depositWalletAddress = "0x00000000000000000000000000000000000000dd",
            userWalletId = OTHER_WALLET_ID,
        )
    }
}