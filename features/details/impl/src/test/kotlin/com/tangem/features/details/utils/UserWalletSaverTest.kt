package com.tangem.features.details.utils

import arrow.core.Either
import com.tangem.common.core.TangemError
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.message.DialogMessage
import com.tangem.core.ui.message.SnackbarMessage
import com.tangem.domain.card.ScanCardProcessor
import com.tangem.domain.card.models.ScanConfig
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.common.wallets.error.SaveWalletError
import com.tangem.domain.common.wallets.error.UnlockWalletError
import com.tangem.domain.models.scan.ScanResponse
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.wallets.builder.ColdUserWalletBuilder
import com.tangem.domain.wallets.usecase.SaveWalletUseCase
import com.tangem.features.details.impl.R
import com.tangem.features.onboarding.v2.addresssync.AddressSyncAvailability
import com.tangem.features.onboarding.v2.entry.OnboardingFeatureEntry
import com.tangem.features.wallet.WalletFeatureEntry
import com.tangem.test.core.ProvideTestModels
import io.mockk.*
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest

internal class UserWalletSaverTest {

    private val scanCardProcessor: ScanCardProcessor = mockk()
    private val saveWalletUseCase: SaveWalletUseCase = mockk()
    private val userWalletsListRepository: UserWalletsListRepository = mockk()
    private val coldUserWalletBuilderFactory: ColdUserWalletBuilder.Factory = mockk()
    private val messageSender: UiMessageSender = mockk(relaxUnitFun = true)
    private val router: Router = mockk(relaxUnitFun = true)
    private val addressSyncAvailability: AddressSyncAvailability = mockk()

    private val scanResponse: ScanResponse = mockk()
    private val userWalletId: UserWalletId = UserWalletId("011")
    private val userWallet: UserWallet.Cold = mockk {
        every { walletId } returns userWalletId
    }

    @BeforeEach
    fun setUp() {
        every { addressSyncAvailability.isAvailable(any()) } returns false
    }

    @Test
    fun `GIVEN onWalletNotCreated WHEN scanAndSaveUserWallet THEN no message AND no save`() = runTest {
        mockScanCallback(callbackName = ON_ONBOARDING_REQUIRED)

        createSaver().scanAndSaveUserWallet(this)

        verify(exactly = 0) { messageSender.send(any()) }
        coVerify(exactly = 0) { saveWalletUseCase.invoke(any(), any(), any()) }
    }

    @Test
    fun `GIVEN onCancel WHEN scanAndSaveUserWallet THEN no message AND no save`() = runTest {
        mockScanCallback(callbackName = ON_CARD_VERIFICATION_FAILED)

        createSaver().scanAndSaveUserWallet(this)

        verify(exactly = 0) { messageSender.send(any()) }
        coVerify(exactly = 0) { saveWalletUseCase.invoke(any(), any(), any()) }
    }

    @Test
    fun `GIVEN onFailure with messageResId WHEN scanAndSaveUserWallet THEN SnackbarMessage with resource is sent`() =
        runTest {
            val tangemError = mockk<TangemError> {
                every { silent } returns false
                every { messageResId } returns R.string.common_unknown_error
                every { customMessage } returns "any"
            }
            mockScanFailure(tangemError)

            createSaver().scanAndSaveUserWallet(this)

            verify {
                messageSender.send(
                    message = SnackbarMessage(message = resourceReference(R.string.common_unknown_error)),
                )
            }
            coVerify(exactly = 0) { saveWalletUseCase.invoke(any(), any(), any()) }
        }

    @Test
    fun `GIVEN onFailure without messageResId WHEN scanAndSaveUserWallet THEN SnackbarMessage with custom message`() =
        runTest {
            val tangemError = mockk<TangemError> {
                every { silent } returns false
                every { messageResId } returns null
                every { customMessage } returns "Custom error"
            }
            mockScanFailure(tangemError)

            createSaver().scanAndSaveUserWallet(this)

            verify {
                messageSender.send(
                    message = SnackbarMessage(message = stringReference("Custom error")),
                )
            }
            coVerify(exactly = 0) { saveWalletUseCase.invoke(any(), any(), any()) }
        }

    @Test
    fun `GIVEN onFailure silent WHEN scanAndSaveUserWallet THEN no message is sent`() = runTest {
        val tangemError = mockk<TangemError> {
            every { silent } returns true
            every { messageResId } returns null
            every { customMessage } returns "any"
        }
        mockScanFailure(tangemError)

        createSaver().scanAndSaveUserWallet(this)

        verify(exactly = 0) { messageSender.send(any()) }
        coVerify(exactly = 0) { saveWalletUseCase.invoke(any(), any(), any()) }
    }

    @Test
    fun `GIVEN onSuccess AND save success AND address sync unavailable WHEN scanAndSaveUserWallet THEN popTo Wallet`() =
        runTest {
            every { addressSyncAvailability.isAvailable(any()) } returns false
            mockScanSuccess(scanResponse)
            mockBuilderReturns(userWallet)
            coEvery { saveWalletUseCase.invoke(userWallet, false, any()) } returns Either.Right(Unit)

            createSaver().scanAndSaveUserWallet(this)

            verify { router.popTo(routeClass = WalletFeatureEntry::class, onComplete = any()) }
            verify(exactly = 0) { router.push(route = any(), onComplete = any()) }
            verify(exactly = 0) { messageSender.send(any()) }
        }

    @Test
    fun `GIVEN onSuccess AND save success AND address sync available WHEN scanAndSaveUserWallet THEN push Onboarding`() =
        runTest {
            every { addressSyncAvailability.isAvailable(any()) } returns true
            mockScanSuccess(scanResponse)
            mockBuilderReturns(userWallet)
            coEvery { saveWalletUseCase.invoke(userWallet, false, any()) } returns Either.Right(Unit)

            createSaver().scanAndSaveUserWallet(this)

            verify {
                router.push(
                    route = OnboardingFeatureEntry(
                        scanResponse = scanResponse,
                        mode = OnboardingFeatureEntry.Mode.AddressSync(
                            userWalletId = userWalletId,
                            isWalletStarted = true,
                        ),
                    ),
                    onComplete = any(),
                )
            }
            verify(exactly = 0) { router.popTo(routeClass = any(), onComplete = any()) }
        }

    @Test
    fun `GIVEN onSuccess AND createUserWallet returns null WHEN scanAndSaveUserWallet THEN unknown error message`() =
        runTest {
            mockScanSuccess(scanResponse)
            mockBuilderReturns(null)

            createSaver().scanAndSaveUserWallet(this)

            verify {
                messageSender.send(
                    message = SnackbarMessage(message = resourceReference(R.string.common_unknown_error)),
                )
            }
            coVerify(exactly = 0) { saveWalletUseCase.invoke(any(), any(), any()) }
        }

    @Test
    fun `GIVEN WalletAlreadySaved AND unlock succeeds WHEN scanAndSaveUserWallet THEN select AND popTo Wallet`() =
        runTest {
            // Arrange
            mockScanSuccess(scanResponse)
            mockBuilderReturns(userWallet)
            mockWalletAlreadySaved()
            coEvery { userWalletsListRepository.unlock(userWalletId, any()) } returns Either.Right(Unit)
            coEvery { userWalletsListRepository.select(userWalletId) } returns Either.Right(userWallet)

            // Act
            createSaver().scanAndSaveUserWallet(this)

            // Assert
            coVerifyOrder {
                userWalletsListRepository.unlock(
                    userWalletId = userWalletId,
                    unlockMethod = UserWalletsListRepository.UnlockMethod.Scan(
                        scanResponse = scanResponse,
                        source = AnalyticsParam.ScreensSources.Settings,
                    ),
                )
                userWalletsListRepository.select(userWalletId)
                router.popTo(routeClass = WalletFeatureEntry::class, onComplete = any())
            }
            verify(exactly = 0) { messageSender.send(any()) }
        }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN WalletAlreadySaved AND unlock fails WHEN scanAndSaveUserWallet THEN DialogMessage is sent`(
        unlockError: UnlockWalletError,
    ) = runTest {
        // Arrange
        mockScanSuccess(scanResponse)
        mockBuilderReturns(userWallet)
        mockWalletAlreadySaved()
        coEvery { userWalletsListRepository.unlock(userWalletId, any()) } returns Either.Left(unlockError)

        // Act
        createSaver().scanAndSaveUserWallet(this)

        // Assert
        verify {
            messageSender.send(
                message = DialogMessage(
                    message = resourceReference(R.string.user_wallet_list_error_wallet_already_saved),
                ),
            )
        }
        coVerify(exactly = 0) { userWalletsListRepository.select(any()) }
        verify(exactly = 0) { router.popTo(routeClass = any(), onComplete = any()) }
        verify(exactly = 0) { router.push(route = any(), onComplete = any()) }
    }

    @Test
    fun `GIVEN onSuccess AND save DataError with messageId WHEN scanAndSaveUserWallet THEN snackbar with resource`() =
        runTest {
            mockScanSuccess(scanResponse)
            mockBuilderReturns(userWallet)
            coEvery { saveWalletUseCase.invoke(userWallet, false, any()) } returns Either.Left(
                SaveWalletError.DataError(messageId = R.string.common_unknown_error),
            )

            createSaver().scanAndSaveUserWallet(this)

            verify {
                messageSender.send(
                    message = SnackbarMessage(message = resourceReference(R.string.common_unknown_error)),
                )
            }
            verify(exactly = 0) { router.popTo(routeClass = any(), onComplete = any()) }
        }

    @Test
    fun `GIVEN onSuccess AND save DataError without messageId WHEN scanAndSaveUserWallet THEN unknown error snackbar`() =
        runTest {
            mockScanSuccess(scanResponse)
            mockBuilderReturns(userWallet)
            coEvery { saveWalletUseCase.invoke(userWallet, false, any()) } returns Either.Left(
                SaveWalletError.DataError(messageId = null),
            )

            createSaver().scanAndSaveUserWallet(this)

            verify {
                messageSender.send(
                    message = SnackbarMessage(message = resourceReference(R.string.common_unknown_error)),
                )
            }
            verify(exactly = 0) { router.popTo(routeClass = any(), onComplete = any()) }
        }

    private fun mockScanCallback(callbackName: String) {
        coEvery {
            scanCardProcessor.scan(config = any())
        } coAnswers {
            when (callbackName) {
                ON_ONBOARDING_REQUIRED -> firstArg<ScanConfig>().callback.onOnboardingRequired()
                ON_CARD_VERIFICATION_FAILED -> firstArg<ScanConfig>().callback.onCardVerificationFailed()
            }
        }
    }

    private fun mockScanFailure(tangemError: TangemError) {
        coEvery {
            scanCardProcessor.scan(config = any())
        } coAnswers {
            firstArg<ScanConfig>().callback.onFailure(tangemError)
        }
    }

    private fun mockScanSuccess(scanResponse: ScanResponse) {
        coEvery {
            scanCardProcessor.scan(config = any())
        } coAnswers {
            firstArg<ScanConfig>().callback.onSuccess(scanResponse)
        }
    }

    private fun mockWalletAlreadySaved() {
        coEvery { saveWalletUseCase.invoke(userWallet, false, any()) } returns Either.Left(
            SaveWalletError.WalletAlreadySaved(messageId = R.string.user_wallet_list_error_wallet_already_saved),
        )
    }

    private fun mockBuilderReturns(userWallet: UserWallet.Cold?) {
        val builder: ColdUserWalletBuilder = mockk {
            coEvery { build() } returns userWallet
        }
        every { coldUserWalletBuilderFactory.create(scanResponse = any()) } returns builder
    }

    private fun createSaver(): UserWalletSaver {
        return UserWalletSaver(
            scanCardProcessor = scanCardProcessor,
            saveWalletUseCase = saveWalletUseCase,
            userWalletsListRepository = userWalletsListRepository,
            coldUserWalletBuilderFactory = coldUserWalletBuilderFactory,
            messageSender = messageSender,
            router = router,
            addressSyncAvailability = addressSyncAvailability,
        )
    }

    companion object {
        private const val ON_ONBOARDING_REQUIRED = "onOnboardingRequired"
        private const val ON_CARD_VERIFICATION_FAILED = "onCardVerificationFailed"

        @JvmStatic
        fun provideTestModels() = listOf(
            UnlockWalletError.AlreadyUnlocked,
            UnlockWalletError.ScannedCardWalletNotMatched,
            UnlockWalletError.UnableToUnlock.Empty,
        )
    }
}