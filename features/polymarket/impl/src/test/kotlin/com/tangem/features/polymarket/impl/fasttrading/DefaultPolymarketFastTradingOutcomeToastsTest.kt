package com.tangem.features.polymarket.impl.fasttrading

import arrow.core.left
import com.google.common.truth.Truth.assertThat
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.SnackbarMessage
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.model.PolymarketSessionKeyError
import com.tangem.domain.polymarket.model.PolymarketSessionKeyLifecycleError
import com.tangem.domain.polymarket.model.PolymarketSigningError
import com.tangem.domain.polymarket.sessionkey.operation.PolymarketSessionKeyOperationFailure
import com.tangem.domain.polymarket.sessionkey.operation.PolymarketSessionKeyOperationOutcome
import com.tangem.domain.polymarket.sessionkey.operation.PolymarketSessionKeyOperationRequest
import com.tangem.domain.polymarket.sessionkey.operation.PolymarketSessionKeyOperationState
import com.tangem.domain.polymarket.usecase.AcknowledgePolymarketSessionKeyOutcomeUseCase
import com.tangem.domain.polymarket.usecase.ObservePolymarketSessionKeyOperationStateUseCase
import com.tangem.domain.polymarket.usecase.StartPolymarketSessionKeyOperationUseCase
import com.tangem.features.polymarket.api.PolymarketFeatureToggles
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
internal class DefaultPolymarketFastTradingOutcomeToastsTest {

    private val featureToggles: PolymarketFeatureToggles = mockk()
    private val userWalletsListRepository: UserWalletsListRepository = mockk()
    private val observeOperationState: ObservePolymarketSessionKeyOperationStateUseCase = mockk()
    private val acknowledgeOutcome: AcknowledgePolymarketSessionKeyOutcomeUseCase = mockk()
    private val startSessionKeyOperation: StartPolymarketSessionKeyOperationUseCase = mockk()
    private val selectedWallet = MutableStateFlow<UserWallet?>(null)
    private val wallets = MutableStateFlow<List<UserWallet>?>(null)
    private val states = mapOf(
        USER_WALLET_ID to MutableStateFlow(PolymarketSessionKeyOperationState.IDLE),
        OTHER_WALLET_ID to MutableStateFlow(PolymarketSessionKeyOperationState.IDLE),
    )
    private var presentedWallets = PolymarketPresentedWallets()
    private var onboardingFastTrading = PolymarketOnboardingFastTradingHandover(startSessionKeyOperation)
    private val sent = mutableListOf<SnackbarMessage>()

    @BeforeEach
    fun setup() {
        clearMocks(featureToggles, userWalletsListRepository, observeOperationState, acknowledgeOutcome)
        every { featureToggles.isPolymarketFastOrdersEnabled } returns true
        every { userWalletsListRepository.selectedUserWallet } returns selectedWallet
        every { userWalletsListRepository.userWallets } returns wallets
        wallets.value = listOf(walletOf(USER_WALLET_ID), walletOf(OTHER_WALLET_ID))
        selectedWallet.value = null
        presentedWallets = PolymarketPresentedWallets()
        onboardingFastTrading = PolymarketOnboardingFastTradingHandover(startSessionKeyOperation)
        sent.clear()
        states.forEach { (walletId, state) ->
            state.value = PolymarketSessionKeyOperationState.IDLE
            every { observeOperationState(walletId) } returns state
            every { acknowledgeOutcome(walletId, any()) } answers {
                val isAcknowledged = state.value.finished?.id == secondArg<Long>()
                if (isAcknowledged) state.value = state.value.copy(finished = null)
                isAcknowledged
            }
        }
    }

    @Test
    fun `GIVEN selected wallet and no Predictions WHEN an outcome finishes THEN it is toasted and acknowledged`() =
        runTest {
            // Arrange
            selectedWallet.value = walletOf(USER_WALLET_ID)
            startToasts()

            // Act
            finish(USER_WALLET_ID, REVOKE_FAILED)

            // Assert
            assertThat(sent.map { it.message })
                .containsExactly(resourceReference(R.string.prediction_session_key_toast_revocation_failed))
            verify(exactly = 1) { acknowledgeOutcome(USER_WALLET_ID, REVOKE_FAILED.id) }
        }

    @Test
    fun `GIVEN an outcome held for another wallet WHEN that wallet is selected THEN it stays held`() = runTest {
        // Arrange
        selectedWallet.value = walletOf(OTHER_WALLET_ID)
        startToasts()
        finish(USER_WALLET_ID, REVOKE_FAILED)

        // Act
        selectedWallet.value = walletOf(USER_WALLET_ID)
        advanceUntilIdle()

        // Assert
        assertThat(sent).isEmpty()
        verify(exactly = 0) { acknowledgeOutcome(any(), any()) }
    }

    @Test
    fun `GIVEN an outcome held for another wallet WHEN Predictions open for it THEN it is toasted`() = runTest {
        // Arrange
        selectedWallet.value = walletOf(OTHER_WALLET_ID)
        startToasts()
        finish(USER_WALLET_ID, REVOKE_FAILED)

        // Act
        presentedWallets.update(owner = HOST, userWalletId = USER_WALLET_ID, isShown = false)
        advanceUntilIdle()

        // Assert
        assertThat(sent).hasSize(1)
        verify(exactly = 1) { acknowledgeOutcome(USER_WALLET_ID, REVOKE_FAILED.id) }
    }

    @Test
    fun `GIVEN a wallet just selected WHEN its new outcome finishes THEN it is toasted`() = runTest {
        // Arrange
        selectedWallet.value = walletOf(OTHER_WALLET_ID)
        startToasts()
        selectedWallet.value = walletOf(USER_WALLET_ID)
        advanceUntilIdle()

        // Act
        finish(USER_WALLET_ID, REVOKE_FAILED)

        // Assert
        assertThat(sent).hasSize(1)
    }

    @Test
    fun `GIVEN the selected wallet is locked WHEN an outcome finishes THEN nothing is toasted`() = runTest {
        // Arrange
        lock(USER_WALLET_ID, isLocked = true)
        startToasts()

        // Act
        finish(USER_WALLET_ID, REVOKE_FAILED)

        // Assert
        assertThat(sent).isEmpty()
        verify(exactly = 0) { acknowledgeOutcome(any(), any()) }
    }

    @Test
    fun `GIVEN an outcome finished while the selected wallet was locked WHEN it is unlocked THEN it is toasted`() =
        runTest {
            // Arrange
            lock(USER_WALLET_ID, isLocked = true)
            startToasts()
            finish(USER_WALLET_ID, REVOKE_FAILED)

            // Act
            lock(USER_WALLET_ID, isLocked = false)

            // Assert
            assertThat(sent).hasSize(1)
            verify(exactly = 1) { acknowledgeOutcome(USER_WALLET_ID, REVOKE_FAILED.id) }
        }

    @Test
    fun `GIVEN an outcome held before the selected wallet was locked WHEN it is unlocked THEN it stays held`() =
        runTest {
            // Arrange
            selectedWallet.value = walletOf(OTHER_WALLET_ID)
            startToasts()
            finish(USER_WALLET_ID, REVOKE_FAILED)
            selectedWallet.value = walletOf(USER_WALLET_ID)
            lock(USER_WALLET_ID, isLocked = true)

            // Act
            lock(USER_WALLET_ID, isLocked = false)

            // Assert
            assertThat(sent).isEmpty()
            verify(exactly = 0) { acknowledgeOutcome(any(), any()) }
        }

    @Test
    fun `GIVEN a toasted outcome WHEN the wallet is locked and unlocked THEN it is not toasted again`() = runTest {
        // Arrange
        selectedWallet.value = walletOf(USER_WALLET_ID)
        startToasts()
        finish(USER_WALLET_ID, REVOKE_FAILED)
        lock(USER_WALLET_ID, isLocked = true)
        advanceUntilIdle()

        // Act
        lock(USER_WALLET_ID, isLocked = false)

        // Assert
        assertThat(sent).hasSize(1)
    }

    @Test
    fun `GIVEN Predictions open for a locked wallet WHEN another selected wallet is unlocked THEN its outcome waits`() =
        runTest {
            // Arrange
            selectedWallet.value = walletOf(OTHER_WALLET_ID)
            lock(USER_WALLET_ID, isLocked = true)
            presentedWallets.update(owner = HOST, userWalletId = USER_WALLET_ID, isShown = false)
            startToasts()

            // Act
            finish(USER_WALLET_ID, REVOKE_FAILED)

            // Assert
            assertThat(sent).isEmpty()
            verify(exactly = 0) { acknowledgeOutcome(any(), any()) }
        }

    @Test
    fun `GIVEN Predictions open for an unlocked wallet WHEN the selected wallet is locked THEN its outcome is toasted`() =
        runTest {
            // Arrange
            lock(OTHER_WALLET_ID, isLocked = true)
            presentedWallets.update(owner = HOST, userWalletId = USER_WALLET_ID, isShown = false)
            startToasts()

            // Act
            finish(USER_WALLET_ID, REVOKE_FAILED)

            // Assert
            assertThat(sent).hasSize(1)
        }

    @Test
    fun `GIVEN the host acknowledged the outcome first WHEN the observer sees it THEN nothing is toasted`() = runTest {
        // Arrange
        selectedWallet.value = walletOf(USER_WALLET_ID)
        every { acknowledgeOutcome(USER_WALLET_ID, REVOKE_FAILED.id) } returns false
        startToasts()

        // Act
        finish(USER_WALLET_ID, REVOKE_FAILED)

        // Assert
        assertThat(sent).isEmpty()
    }

    @Test
    fun `GIVEN Predictions shown WHEN an outcome finishes THEN the host is left to toast it`() = runTest {
        // Arrange
        selectedWallet.value = walletOf(USER_WALLET_ID)
        presentedWallets.update(owner = HOST, userWalletId = USER_WALLET_ID, isShown = true)
        startToasts()

        // Act
        finish(USER_WALLET_ID, REVOKE_FAILED)

        // Assert
        assertThat(sent).isEmpty()
        verify(exactly = 0) { acknowledgeOutcome(any(), any()) }
    }

    @Test
    fun `GIVEN Predictions open for a wallet but hidden WHEN its outcome finishes THEN it is toasted`() = runTest {
        // Arrange
        selectedWallet.value = walletOf(OTHER_WALLET_ID)
        presentedWallets.update(owner = HOST, userWalletId = USER_WALLET_ID, isShown = false)
        startToasts()

        // Act
        finish(USER_WALLET_ID, REVOKE_FAILED)
        finish(OTHER_WALLET_ID, OTHER_REVOKE_FAILED)

        // Assert
        assertThat(sent).hasSize(1)
        verify(exactly = 1) { acknowledgeOutcome(USER_WALLET_ID, REVOKE_FAILED.id) }
        verify(exactly = 0) { acknowledgeOutcome(OTHER_WALLET_ID, any()) }
    }

    @Test
    fun `GIVEN an outcome held while Predictions were open for another wallet WHEN they close THEN it stays held`() =
        runTest {
            // Arrange
            selectedWallet.value = walletOf(USER_WALLET_ID)
            presentedWallets.update(owner = HOST, userWalletId = OTHER_WALLET_ID, isShown = false)
            startToasts()
            finish(USER_WALLET_ID, REVOKE_FAILED)

            // Act
            presentedWallets.remove(owner = HOST)
            advanceUntilIdle()

            // Assert
            assertThat(sent).isEmpty()
            verify(exactly = 0) { acknowledgeOutcome(any(), any()) }
        }

    @Test
    fun `GIVEN an outcome without a toast WHEN it finishes THEN nothing is sent and it is acknowledged`() = runTest {
        // Arrange
        selectedWallet.value = walletOf(USER_WALLET_ID)
        startToasts()

        // Act
        finish(USER_WALLET_ID, ACTIVATE_CANCELLED)

        // Assert
        assertThat(sent).isEmpty()
        verify(exactly = 1) { acknowledgeOutcome(USER_WALLET_ID, ACTIVATE_CANCELLED.id) }
    }

    @Test
    fun `GIVEN an activation signed at onboarding WHEN it fails THEN the failure waits for Predictions`() = runTest {
        // Arrange
        selectedWallet.value = walletOf(USER_WALLET_ID)
        startToasts()

        // Act
        finish(USER_WALLET_ID, SIGNED_ACTIVATION_FAILED)

        // Assert
        assertThat(sent).isEmpty()
        assertThat(onboardingFastTrading.observeFailure(USER_WALLET_ID).first()).isTrue()
        verify(exactly = 1) { acknowledgeOutcome(USER_WALLET_ID, SIGNED_ACTIVATION_FAILED.id) }
    }

    @Test
    fun `GIVEN toggle off WHEN an outcome finishes THEN nothing is observed or sent`() = runTest {
        // Arrange
        every { featureToggles.isPolymarketFastOrdersEnabled } returns false
        selectedWallet.value = walletOf(USER_WALLET_ID)
        startToasts()

        // Act
        finish(USER_WALLET_ID, REVOKE_FAILED)

        // Assert
        assertThat(sent).isEmpty()
        verify(exactly = 0) { observeOperationState(any()) }
    }

    private fun TestScope.lock(walletId: UserWalletId, isLocked: Boolean) {
        val wallet = walletOf(walletId, isLocked)
        wallets.value = wallets.value.orEmpty().map { if (it.walletId == walletId) wallet else it }
        if (selectedWallet.value == null || selectedWallet.value?.walletId == walletId) selectedWallet.value = wallet
        advanceUntilIdle()
    }

    private fun TestScope.startToasts() {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            createToasts().observe().collect { sent += it }
        }
        advanceUntilIdle()
    }

    private fun TestScope.finish(walletId: UserWalletId, outcome: PolymarketSessionKeyOperationOutcome) {
        states.getValue(walletId).value = PolymarketSessionKeyOperationState(running = null, finished = outcome)
        advanceUntilIdle()
    }

    private fun createToasts() = DefaultPolymarketFastTradingOutcomeToasts(
        featureToggles = featureToggles,
        presentedWallets = presentedWallets,
        userWalletsListRepository = userWalletsListRepository,
        observeOperationState = observeOperationState,
        acknowledgeOutcome = acknowledgeOutcome,
        onboardingFastTrading = onboardingFastTrading,
    )

    private companion object {
        val USER_WALLET_ID = UserWalletId("011")
        val OTHER_WALLET_ID = UserWalletId("022")
        val HOST = Any()
        val REVOKE_FAILED = revokeFailed(id = 5L)
        val OTHER_REVOKE_FAILED = revokeFailed(id = 7L)
        val ACTIVATE_CANCELLED = PolymarketSessionKeyOperationOutcome(
            id = 6L,
            request = PolymarketSessionKeyOperationRequest.Activate,
            result = PolymarketSessionKeyOperationFailure(
                error = PolymarketSessionKeyLifecycleError.Failed(
                    PolymarketSessionKeyError.SigningFailed(PolymarketSigningError.UserCancelled),
                ),
                isAfterRevocation = false,
            ).left(),
        )
        val SIGNED_ACTIVATION_FAILED = PolymarketSessionKeyOperationOutcome(
            id = 13L,
            request = PolymarketSessionKeyOperationRequest.ActivateSigned(mockk(relaxed = true)),
            result = PolymarketSessionKeyOperationFailure(
                error = PolymarketSessionKeyLifecycleError.StaleSignature(cause = null),
                isAfterRevocation = false,
            ).left(),
        )

        fun walletOf(walletId: UserWalletId, isLocked: Boolean = false): UserWallet = mockk<UserWallet.Hot> {
            every { this@mockk.walletId } returns walletId
            every { this@mockk.isLocked } returns isLocked
        }

        fun revokeFailed(id: Long) = PolymarketSessionKeyOperationOutcome(
            id = id,
            request = PolymarketSessionKeyOperationRequest.Revoke(sessionKeyAddress = "0x1"),
            result = PolymarketSessionKeyOperationFailure(
                error = PolymarketSessionKeyLifecycleError.RevocationFailed(sessionKey = mockk()),
                isAfterRevocation = false,
            ).left(),
        )
    }
}