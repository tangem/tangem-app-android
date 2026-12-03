package com.tangem.domain.polymarket.interactor

import arrow.core.left
import arrow.core.right
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.PolymarketActivityRepository
import com.tangem.domain.polymarket.model.PolymarketActivityError
import com.tangem.domain.polymarket.model.PolymarketAddresses
import com.tangem.domain.polymarket.model.PolymarketAuthError
import com.tangem.domain.polymarket.model.PolymarketGeoblock
import com.tangem.domain.polymarket.model.PolymarketOnboardingError
import com.tangem.domain.polymarket.usecase.CheckPolymarketGeoblockUseCase
import com.tangem.domain.polymarket.usecase.DerivePolymarketAddressesUseCase
import com.tangem.test.core.TestAppCoroutineScope
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import kotlin.time.Duration.Companion.seconds

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class ReconcilePredictionDepositsInteractorTest {

    private val activityRepository: PolymarketActivityRepository = mockk()
    private val deriveAddresses: DerivePolymarketAddressesUseCase = mockk()
    private val checkGeoblock: CheckPolymarketGeoblockUseCase = mockk()

    @BeforeEach
    fun resetMocks() {
        clearMocks(activityRepository, deriveAddresses, checkGeoblock)
        coEvery { checkGeoblock() } returns PolymarketGeoblock.ALLOWED.right()
        coEvery { activityRepository.reconcileDeposits(any()) } returns 30.seconds.right()
    }

    @Test
    fun `GIVEN a wallet WHEN reconciled on launch twice THEN the scan is asked for once`() = runTest {
        // Arrange
        val interactor = createInteractor()

        // Act
        interactor.reconcileOncePerLaunch(ADDRESSES, balanceError = null)
        runCurrent()
        interactor.reconcileOncePerLaunch(ADDRESSES, balanceError = null)
        runCurrent()

        // Assert
        coVerify(exactly = 1) { activityRepository.reconcileDeposits(ADDRESSES) }
    }

    @Test
    fun `GIVEN two wallets WHEN each is reconciled on launch THEN the scan is asked for each`() = runTest {
        // Arrange
        val interactor = createInteractor()

        // Act
        interactor.reconcileOncePerLaunch(ADDRESSES, balanceError = null)
        interactor.reconcileOncePerLaunch(OTHER_ADDRESSES, balanceError = null)
        runCurrent()

        // Assert
        coVerify(exactly = 1) { activityRepository.reconcileDeposits(ADDRESSES) }
        coVerify(exactly = 1) { activityRepository.reconcileDeposits(OTHER_ADDRESSES) }
    }

    @Test
    fun `GIVEN the scan fails WHEN reconciled on launch again THEN it is not repeated and other wallets proceed`() =
        runTest {
            // Arrange
            coEvery { activityRepository.reconcileDeposits(ADDRESSES) } returns PolymarketActivityError.Network.left()
            val interactor = createInteractor()

            // Act
            interactor.reconcileOncePerLaunch(ADDRESSES, balanceError = null)
            runCurrent()
            interactor.reconcileOncePerLaunch(ADDRESSES, balanceError = null)
            interactor.reconcileOncePerLaunch(OTHER_ADDRESSES, balanceError = null)
            runCurrent()

            // Assert
            coVerify(exactly = 1) { activityRepository.reconcileDeposits(ADDRESSES) }
            coVerify(exactly = 1) { activityRepository.reconcileDeposits(OTHER_ADDRESSES) }
        }

    @ParameterizedTest
    @MethodSource("provideBalanceErrors")
    fun `GIVEN a balance error WHEN reconciled on launch THEN the scan follows the error`(
        model: BalanceErrorModel,
    ) = runTest {
        // Arrange
        val interactor = createInteractor()

        // Act
        interactor.reconcileOncePerLaunch(ADDRESSES, balanceError = model.error)
        runCurrent()

        // Assert
        coVerify(exactly = model.expectedScans) { activityRepository.reconcileDeposits(ADDRESSES) }
    }

    @ParameterizedTest
    @MethodSource("provideTransientBalanceErrors")
    fun `GIVEN a transient balance error WHEN reconciled on launch again THEN the scan is still asked for`(
        error: PolymarketAuthError,
    ) = runTest {
        // Arrange
        val interactor = createInteractor()
        interactor.reconcileOncePerLaunch(ADDRESSES, balanceError = error)
        runCurrent()

        // Act
        interactor.reconcileOncePerLaunch(ADDRESSES, balanceError = null)
        runCurrent()

        // Assert
        coVerify(exactly = 1) { activityRepository.reconcileDeposits(ADDRESSES) }
    }

    @Test
    fun `GIVEN a blocked region WHEN reconciled on launch THEN no scan is asked for`() = runTest {
        // Arrange
        coEvery { checkGeoblock() } returns PolymarketGeoblock.BLOCKED.right()
        val interactor = createInteractor()

        // Act
        interactor.reconcileOncePerLaunch(ADDRESSES, balanceError = null)
        runCurrent()

        // Assert
        coVerify(exactly = 0) { activityRepository.reconcileDeposits(any()) }
    }

    @Test
    fun `GIVEN an unreadable region WHEN reconciled on launch THEN the scan is asked for`() = runTest {
        // Arrange
        coEvery { checkGeoblock() } returns PolymarketOnboardingError.Unknown.left()
        val interactor = createInteractor()

        // Act
        interactor.reconcileOncePerLaunch(ADDRESSES, balanceError = null)
        runCurrent()

        // Assert
        coVerify(exactly = 1) { activityRepository.reconcileDeposits(ADDRESSES) }
    }

    @Test
    fun `GIVEN a wallet reconciled on launch WHEN a deposit lands THEN the scan is asked for again`() = runTest {
        // Arrange
        coEvery { deriveAddresses.stored(WALLET) } returns ADDRESSES
        val interactor = createInteractor()
        interactor.reconcileOncePerLaunch(ADDRESSES, balanceError = null)
        runCurrent()

        // Act
        interactor.reconcileAfterDeposit(WALLET)
        runCurrent()

        // Assert
        coVerify(exactly = 2) { activityRepository.reconcileDeposits(ADDRESSES) }
    }

    @Test
    fun `GIVEN no stored addresses WHEN a deposit lands THEN no scan is asked for`() = runTest {
        // Arrange
        coEvery { deriveAddresses.stored(WALLET) } returns null
        val interactor = createInteractor()

        // Act
        interactor.reconcileAfterDeposit(WALLET)
        runCurrent()

        // Assert
        coVerify(exactly = 0) { activityRepository.reconcileDeposits(any()) }
    }

    @Test
    fun `GIVEN the scan after a deposit fails WHEN another deposit lands THEN the scan is asked for again`() =
        runTest {
            // Arrange
            coEvery { deriveAddresses.stored(WALLET) } returns ADDRESSES
            coEvery { activityRepository.reconcileDeposits(ADDRESSES) } returns
                PolymarketActivityError.Unknown(httpCode = 403, detail = null).left()
            val interactor = createInteractor()

            // Act
            interactor.reconcileAfterDeposit(WALLET)
            runCurrent()
            interactor.reconcileAfterDeposit(WALLET)
            runCurrent()

            // Assert
            coVerify(exactly = 2) { activityRepository.reconcileDeposits(ADDRESSES) }
        }

    private fun TestScope.createInteractor() = ReconcilePredictionDepositsInteractor(
        activityRepository = activityRepository,
        deriveAddresses = deriveAddresses,
        checkGeoblock = checkGeoblock,
        appScope = TestAppCoroutineScope(testScope = this),
    )

    private fun provideBalanceErrors() = listOf(
        BalanceErrorModel(error = PolymarketAuthError.Network, expectedScans = 0),
        BalanceErrorModel(error = PolymarketAuthError.RateLimited, expectedScans = 0),
        BalanceErrorModel(error = PolymarketAuthError.Unknown(httpCode = 500, detail = null), expectedScans = 1),
        BalanceErrorModel(error = PolymarketAuthError.Unknown(httpCode = null, detail = null), expectedScans = 1),
    )

    private fun provideTransientBalanceErrors() = listOf(
        PolymarketAuthError.Network,
        PolymarketAuthError.RateLimited,
    )

    internal data class BalanceErrorModel(val error: PolymarketAuthError, val expectedScans: Int)

    private companion object {
        val WALLET = UserWalletId("011")
        val OTHER_WALLET = UserWalletId("022")

        val ADDRESSES = PolymarketAddresses(
            ownerAddress = "0xowner0000000000000000000000000000000001",
            depositWalletAddress = "0xdeposit000000000000000000000000000000001",
            userWalletId = WALLET,
        )

        val OTHER_ADDRESSES = PolymarketAddresses(
            ownerAddress = "0xowner0000000000000000000000000000000002",
            depositWalletAddress = "0xdeposit000000000000000000000000000000002",
            userWalletId = OTHER_WALLET,
        )
    }
}