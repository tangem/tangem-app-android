package com.tangem.features.hotwallet.accesscode

import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.common.core.TangemSdkError
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.domain.hotwallet.IsAccessCodeSimpleUseCase
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.settings.CanUseBiometryUseCase
import com.tangem.domain.settings.ShouldShowAskBiometryUseCase
import com.tangem.domain.wallets.hot.HotWalletAccessor
import com.tangem.domain.wallets.usecase.ClearHotWalletContextualUnlockUseCase
import com.tangem.domain.wallets.usecase.GetHotWalletContextualUnlockUseCase
import com.tangem.domain.wallets.usecase.GetUserWalletUseCase
import com.tangem.hot.sdk.TangemHotSdk
import com.tangem.hot.sdk.model.HotAuth
import com.tangem.hot.sdk.model.HotWalletId
import com.tangem.hot.sdk.model.UnlockHotWallet
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * The PIN field keeps invoking the `onAccessCodeChange` it got in the last composition until the model's
 * `onAccessCodeChange = {}` reaches it, so one completed code can arrive several times through the same stale lambda.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal class AccessCodeModelTest {

    private val paramsContainer: ParamsContainer = mockk()
    private val callbacks: AccessCodeComponent.ModelCallbacks = mockk(relaxUnitFun = true)
    private val getUserWalletUseCase: GetUserWalletUseCase = mockk()
    private val canUseBiometryUseCase: CanUseBiometryUseCase = mockk()
    private val shouldShowAskBiometryUseCase: ShouldShowAskBiometryUseCase = mockk()
    private val uiMessageSender: UiMessageSender = mockk(relaxUnitFun = true)
    private val getHotWalletContextualUnlockUseCase: GetHotWalletContextualUnlockUseCase = mockk()
    private val clearHotWalletContextualUnlockUseCase: ClearHotWalletContextualUnlockUseCase = mockk()
    private val hotWalletAccessor: HotWalletAccessor = mockk(relaxed = true)
    private val tangemHotSdk: TangemHotSdk = mockk()

    private val walletId = UserWalletId("011")
    private val passwordHotWalletId = HotWalletId(value = "hot", authType = HotWalletId.AuthType.Password)
    private val biometryHotWalletId = passwordHotWalletId.copy(authType = HotWalletId.AuthType.Biometry)

    @BeforeEach
    fun setUp() {
        clearMocks(
            paramsContainer,
            callbacks,
            getUserWalletUseCase,
            canUseBiometryUseCase,
            shouldShowAskBiometryUseCase,
            uiMessageSender,
            getHotWalletContextualUnlockUseCase,
            clearHotWalletContextualUnlockUseCase,
            hotWalletAccessor,
            tangemHotSdk,
        )
        every { getUserWalletUseCase(walletId) } returns createHotWallet(passwordHotWalletId).right()
        every { getHotWalletContextualUnlockUseCase(any()) } returns null.right()
        every { clearHotWalletContextualUnlockUseCase(any<HotWalletId>()) } returns Unit.right()
        coEvery { canUseBiometryUseCase() } returns true
        coEvery { shouldShowAskBiometryUseCase() } returns true
    }

    @Test
    fun `GIVEN full code entered once WHEN success delay passes THEN onNewAccessCodeInput called with the code`() =
        runTest {
            // Arrange
            val model = createModel(testScope = this, accessCodeToConfirm = null)

            // Act
            model.uiState.value.onAccessCodeChange(NEW_CODE)
            advanceTimeBy(SUCCESS_DELAY_PASSED_MS)
            runCurrent()

            // Assert
            verify(exactly = 1) { callbacks.onNewAccessCodeInput(walletId, NEW_CODE) }
            model.onDestroy()
        }

    @Test
    fun `GIVEN full code delivered 3 times before recomposition WHEN success delay passes THEN onNewAccessCodeInput called once with the code`() =
        runTest {
            // Arrange
            val model = createModel(testScope = this, accessCodeToConfirm = null)
            val staleOnAccessCodeChange = model.uiState.value.onAccessCodeChange

            // Act
            repeat(times = 3) { staleOnAccessCodeChange(NEW_CODE) }
            advanceTimeBy(SUCCESS_DELAY_PASSED_MS)
            runCurrent()

            // Assert
            verify(exactly = 1) { callbacks.onNewAccessCodeInput(walletId, NEW_CODE) }
            verify(exactly = 0) { callbacks.onNewAccessCodeInput(walletId, "") }
            model.onDestroy()
        }

    @Test
    fun `GIVEN simple code delivered twice before recomposition WHEN success delay passes THEN validation dialog shown once`() =
        runTest {
            // Arrange
            val model = createModel(testScope = this, accessCodeToConfirm = null)
            val staleOnAccessCodeChange = model.uiState.value.onAccessCodeChange

            // Act
            repeat(times = 2) { staleOnAccessCodeChange(SIMPLE_CODE) }
            advanceTimeBy(SUCCESS_DELAY_PASSED_MS)
            runCurrent()

            // Assert
            verify(exactly = 1) { uiMessageSender.send(any()) }
            model.onDestroy()
        }

    @Test
    fun `GIVEN confirm code delivered twice before recomposition WHEN biometry prompt pending THEN biometry prompt shown once`() =
        runTest {
            // Arrange
            val model = createModel(testScope = this, accessCodeToConfirm = NEW_CODE)
            val staleOnAccessCodeChange = model.uiState.value.onAccessCodeChange

            // Act
            repeat(times = 2) { staleOnAccessCodeChange(NEW_CODE) }
            runCurrent()

            // Assert
            verify(exactly = 1) { uiMessageSender.send(any()) }
            model.onDestroy()
        }

    @Test
    fun `GIVEN code confirmed WHEN access code set THEN unlocks except the resulting wallet id cleared AND code passed on`() =
        runTest {
            // Arrange
            val originalHotWalletId = HotWalletId(value = "hot", authType = HotWalletId.AuthType.NoPassword)
            val passwordHotWalletId = originalHotWalletId.copy(authType = HotWalletId.AuthType.Password)
            val unlockHotWallet = UnlockHotWallet(walletId = originalHotWalletId, auth = HotAuth.Contextual)
            every { getUserWalletUseCase(walletId) } returns UserWallet.Hot(
                name = "Wallet",
                walletId = walletId,
                hotWalletId = originalHotWalletId,
                wallets = emptyList(),
                isBackedUp = true,
            ).right()
            coEvery { shouldShowAskBiometryUseCase() } returns false
            coEvery { canUseBiometryUseCase.strict() } returns false
            every { getHotWalletContextualUnlockUseCase(originalHotWalletId) } returns unlockHotWallet.right()
            coEvery { tangemHotSdk.changeAuth(unlockHotWallet, any()) } returns passwordHotWalletId
            every { clearHotWalletContextualUnlockUseCase(any<HotWalletId>()) } returns Unit.right()
            val model = createModel(testScope = this, accessCodeToConfirm = NEW_CODE)

            // Act
            model.uiState.value.onAccessCodeChange(NEW_CODE)
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { clearHotWalletContextualUnlockUseCase(originalHotWalletId) }
            verify(exactly = 0) { clearHotWalletContextualUnlockUseCase(passwordHotWalletId) }
            verify(exactly = 0) { clearHotWalletContextualUnlockUseCase(any<UserWalletId>()) }
            verify(exactly = 1) { callbacks.onAccessCodeUpdated(walletId, NEW_CODE) }
            model.onDestroy()
        }

    @Test
    fun `GIVEN unlock stored under password auth and wallet switched to biometry WHEN code confirmed THEN code set with stored unlock`() =
        runTest {
            // Arrange
            val storedUnlock = UnlockHotWallet(walletId = passwordHotWalletId, auth = HotAuth.Contextual)
            givenHotWallet(biometryHotWalletId)
            every { getHotWalletContextualUnlockUseCase(passwordHotWalletId) } returns storedUnlock.right()
            val model = createModel(testScope = this, accessCodeToConfirm = NEW_CODE)

            // Act
            model.uiState.value.onAccessCodeChange(NEW_CODE)
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 1) { tangemHotSdk.changeAuth(storedUnlock, any<HotAuth.Password>()) }
            coVerify(exactly = 0) { hotWalletAccessor.unlockContextual(any<HotWalletId>()) }
            HotWalletId.AuthType.entries.forEach { authType ->
                val hotWalletId = passwordHotWalletId.copy(authType = authType)
                verify(exactly = 1) { clearHotWalletContextualUnlockUseCase(hotWalletId) }
            }
            verify(exactly = 1) { callbacks.onAccessCodeUpdated(walletId, NEW_CODE) }
            model.onDestroy()
        }

    @Test
    fun `GIVEN no stored unlock WHEN code confirmed THEN wallet unlocked again and code set`() = runTest {
        // Arrange
        val newUnlock = UnlockHotWallet(walletId = passwordHotWalletId, auth = HotAuth.Contextual)
        givenHotWallet(passwordHotWalletId)
        coEvery { hotWalletAccessor.unlockContextual(passwordHotWalletId) } returns newUnlock
        val model = createModel(testScope = this, accessCodeToConfirm = NEW_CODE)

        // Act
        model.uiState.value.onAccessCodeChange(NEW_CODE)
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 1) { tangemHotSdk.changeAuth(newUnlock, any<HotAuth.Password>()) }
        verify(exactly = 1) { callbacks.onAccessCodeUpdated(walletId, NEW_CODE) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN no stored unlock WHEN user cancels the unlock THEN update not started and input is reset`() = runTest {
        // Arrange
        givenHotWallet(passwordHotWalletId)
        coEvery { hotWalletAccessor.unlockContextual(passwordHotWalletId) } throws TangemSdkError.UserCancelled()
        val model = createModel(testScope = this, accessCodeToConfirm = NEW_CODE)

        // Act
        model.uiState.value.onAccessCodeChange(NEW_CODE)
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 0) { tangemHotSdk.changeAuth(any(), any()) }
        verify(exactly = 0) { callbacks.onAccessCodeUpdateStarted(any()) }
        verify(exactly = 0) { callbacks.onAccessCodeUpdated(any(), any()) }
        assertThat(model.uiState.value.accessCode).isEmpty()
        model.onDestroy()
    }

    @Test
    fun `GIVEN biometry question pending and no stored unlock WHEN user cancels the unlock THEN biometry question not asked`() =
        runTest {
            // Arrange
            coEvery { hotWalletAccessor.unlockContextual(passwordHotWalletId) } throws TangemSdkError.UserCancelled()
            val model = createModel(testScope = this, accessCodeToConfirm = NEW_CODE)

            // Act
            model.uiState.value.onAccessCodeChange(NEW_CODE)
            advanceUntilIdle()

            // Assert
            verify(exactly = 0) { uiMessageSender.send(any()) }
            verify(exactly = 0) { callbacks.onAccessCodeUpdateStarted(any()) }
            model.onDestroy()
        }

    private fun createHotWallet(hotWalletId: HotWalletId): UserWallet.Hot = mockk(relaxed = true) {
        every { this@mockk.hotWalletId } returns hotWalletId
        every { this@mockk.walletId } returns this@AccessCodeModelTest.walletId
    }

    private fun givenHotWallet(hotWalletId: HotWalletId) {
        every { getUserWalletUseCase(walletId) } returns createHotWallet(hotWalletId).right()
        coEvery { shouldShowAskBiometryUseCase() } returns false
        coEvery { canUseBiometryUseCase.strict() } returns false
        coEvery { tangemHotSdk.changeAuth(any(), any()) } answers {
            firstArg<UnlockHotWallet>().walletId.copy(authType = HotWalletId.AuthType.Password)
        }
    }

    private fun createModel(testScope: TestScope, accessCodeToConfirm: String?): AccessCodeModel {
        every { paramsContainer.require<AccessCodeComponent.Params>() } returns AccessCodeComponent.Params(
            accessCodeToConfirm = accessCodeToConfirm,
            userWalletId = walletId,
            callbacks = callbacks,
        )
        return AccessCodeModel(
            paramsContainer = paramsContainer,
            dispatchers = testScope.createTestingCoroutineDispatcherProvider(),
            getUserWalletUseCase = getUserWalletUseCase,
            getHotWalletContextualUnlockUseCase = getHotWalletContextualUnlockUseCase,
            clearHotWalletContextualUnlockUseCase = clearHotWalletContextualUnlockUseCase,
            hotWalletAccessor = hotWalletAccessor,
            userWalletsListRepository = mockk(relaxed = true),
            walletsRepository = mockk(relaxed = true),
            tangemHotSdk = tangemHotSdk,
            shouldShowAskBiometryUseCase = shouldShowAskBiometryUseCase,
            setAskBiometryShownUseCase = mockk(relaxed = true),
            canUseBiometryUseCase = canUseBiometryUseCase,
            isAccessCodeSimpleUseCase = IsAccessCodeSimpleUseCase(),
            uiMessageSender = uiMessageSender,
        )
    }

    private companion object {
        const val NEW_CODE = "730491"
        const val SIMPLE_CODE = "111111"
        const val SUCCESS_DELAY_PASSED_MS = 401L
    }
}