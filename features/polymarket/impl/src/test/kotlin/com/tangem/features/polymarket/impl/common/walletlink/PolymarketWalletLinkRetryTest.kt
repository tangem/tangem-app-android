package com.tangem.features.polymarket.impl.common.walletlink

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.wallets.models.errors.GetUserWalletError
import com.tangem.domain.wallets.registration.WalletDeviceLinkRepository
import com.tangem.domain.wallets.registration.WalletLinkError
import com.tangem.domain.wallets.usecase.EnsureWalletLinkedUseCase
import com.tangem.domain.wallets.usecase.EnsureWalletLinkedUseCase.Result
import com.tangem.domain.wallets.usecase.GetUserWalletUseCase
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource

internal class PolymarketWalletLinkRetryTest {

    private val getUserWalletUseCase: GetUserWalletUseCase = mockk()
    private val walletDeviceLinkRepository: WalletDeviceLinkRepository = mockk()
    private val ensureWalletLinkedUseCase: EnsureWalletLinkedUseCase = mockk()
    private val userWallet: UserWallet = mockk()
    private val otherUserWallet: UserWallet = mockk()

    private lateinit var retry: PolymarketWalletLinkRetry

    @BeforeEach
    fun setUp() {
        clearMocks(getUserWalletUseCase, walletDeviceLinkRepository, ensureWalletLinkedUseCase)
        every { getUserWalletUseCase(WALLET_ID) } returns userWallet.right()
        every { getUserWalletUseCase(OTHER_WALLET_ID) } returns otherUserWallet.right()
        coEvery { walletDeviceLinkRepository.forgetLink(any()) } returns Unit.right()
        retry = PolymarketWalletLinkRetry(
            getUserWalletUseCase = getUserWalletUseCase,
            walletDeviceLinkRepository = walletDeviceLinkRepository,
            ensureWalletLinkedUseCase = ensureWalletLinkedUseCase,
            declines = PolymarketWalletLinkDeclines(),
        )
    }

    @Test
    fun `GIVEN the action succeeds WHEN retryOnceLinked THEN returns the result without the sheet`() = runTest {
        // Arrange
        val action = RecordingAction(SUCCESS)

        // Act
        val actual = retry.retryOnceLinked(WALLET_ID, ::isNotAuthorized, action::invoke)

        // Assert
        assertThat(actual).isEqualTo(SUCCESS)
        assertThat(action.calls).isEqualTo(1)
        coVerify(exactly = 0) { walletDeviceLinkRepository.forgetLink(any()) }
        coVerify(exactly = 0) { ensureWalletLinkedUseCase.requestIfNeeded(any()) }
    }

    @Test
    fun `GIVEN another error WHEN retryOnceLinked THEN returns it without the sheet`() = runTest {
        // Arrange
        val action = RecordingAction(OTHER_FAILURE)

        // Act
        val actual = retry.retryOnceLinked(WALLET_ID, ::isNotAuthorized, action::invoke)

        // Assert
        assertThat(actual).isEqualTo(OTHER_FAILURE)
        assertThat(action.calls).isEqualTo(1)
        coVerify(exactly = 0) { walletDeviceLinkRepository.forgetLink(any()) }
        coVerify(exactly = 0) { ensureWalletLinkedUseCase.requestIfNeeded(any()) }
    }

    @Test
    fun `GIVEN not authorized and the user links WHEN retryOnceLinked THEN forgets the link and returns the retry`() =
        runTest {
            // Arrange
            coEvery { ensureWalletLinkedUseCase.requestIfNeeded(userWallet) } returns Result.Linked
            val action = RecordingAction(NOT_AUTHORIZED, SUCCESS)

            // Act
            val actual = retry.retryOnceLinked(WALLET_ID, ::isNotAuthorized, action::invoke)

            // Assert
            assertThat(actual).isEqualTo(SUCCESS)
            assertThat(action.calls).isEqualTo(2)
            coVerifyOrder {
                walletDeviceLinkRepository.forgetLink(userWallet)
                ensureWalletLinkedUseCase.requestIfNeeded(userWallet)
            }
        }

    @Test
    fun `GIVEN the retry after linking fails again WHEN retryOnceLinked twice THEN asks once and stops asking`() =
        runTest {
            // Arrange
            coEvery { ensureWalletLinkedUseCase.requestIfNeeded(userWallet) } returns Result.Linked
            val action = RecordingAction(NOT_AUTHORIZED)

            // Act
            val first = retry.retryOnceLinked(WALLET_ID, ::isNotAuthorized, action::invoke)
            val second = retry.retryOnceLinked(WALLET_ID, ::isNotAuthorized, action::invoke)

            // Assert
            assertThat(first).isEqualTo(NOT_AUTHORIZED)
            assertThat(second).isEqualTo(NOT_AUTHORIZED)
            assertThat(action.calls).isEqualTo(3)
            coVerify(exactly = 1) { ensureWalletLinkedUseCase.requestIfNeeded(userWallet) }
        }

    @Test
    fun `GIVEN the wallet cannot be linked WHEN retryOnceLinked twice THEN asks once and stops asking`() = runTest {
        // Arrange
        coEvery { ensureWalletLinkedUseCase.requestIfNeeded(userWallet) } returns Result.NotSupported
        val action = RecordingAction(NOT_AUTHORIZED)

        // Act
        retry.retryOnceLinked(WALLET_ID, ::isNotAuthorized, action::invoke)
        val second = retry.retryOnceLinked(WALLET_ID, ::isNotAuthorized, action::invoke)

        // Assert
        assertThat(second).isEqualTo(NOT_AUTHORIZED)
        assertThat(action.calls).isEqualTo(2)
        coVerify(exactly = 1) { ensureWalletLinkedUseCase.requestIfNeeded(userWallet) }
    }

    @Test
    fun `GIVEN the user links WHEN relink THEN forgets the link and returns true`() = runTest {
        // Arrange
        coEvery { ensureWalletLinkedUseCase.requestIfNeeded(userWallet) } returns Result.Linked

        // Act
        val actual = retry.relink(WALLET_ID)

        // Assert
        assertThat(actual).isTrue()
        coVerifyOrder {
            walletDeviceLinkRepository.forgetLink(userWallet)
            ensureWalletLinkedUseCase.requestIfNeeded(userWallet)
        }
    }

    @Test
    fun `GIVEN asking was stopped for the wallet WHEN relink THEN returns false without the sheet`() = runTest {
        // Arrange
        retry.stopAsking(WALLET_ID)

        // Act
        val actual = retry.relink(WALLET_ID)

        // Assert
        assertThat(actual).isFalse()
        coVerify(exactly = 0) { walletDeviceLinkRepository.forgetLink(any()) }
        coVerify(exactly = 0) { ensureWalletLinkedUseCase.requestIfNeeded(any()) }
    }

    @Test
    fun `GIVEN the user dismisses the sheet WHEN retryOnceLinked twice THEN returns the error and asks once`() =
        runTest {
            // Arrange
            coEvery { ensureWalletLinkedUseCase.requestIfNeeded(userWallet) } returns Result.Dismissed
            val action = RecordingAction(NOT_AUTHORIZED)

            // Act
            val first = retry.retryOnceLinked(WALLET_ID, ::isNotAuthorized, action::invoke)
            val second = retry.retryOnceLinked(WALLET_ID, ::isNotAuthorized, action::invoke)

            // Assert
            assertThat(first).isEqualTo(NOT_AUTHORIZED)
            assertThat(second).isEqualTo(NOT_AUTHORIZED)
            assertThat(action.calls).isEqualTo(2)
            coVerify(exactly = 1) { ensureWalletLinkedUseCase.requestIfNeeded(userWallet) }
        }

    @Test
    fun `GIVEN one wallet was declined WHEN retryOnceLinked for another wallet THEN shows the sheet`() = runTest {
        // Arrange
        coEvery { ensureWalletLinkedUseCase.requestIfNeeded(userWallet) } returns Result.Dismissed
        coEvery { ensureWalletLinkedUseCase.requestIfNeeded(otherUserWallet) } returns Result.Linked
        retry.retryOnceLinked(WALLET_ID, ::isNotAuthorized, RecordingAction(NOT_AUTHORIZED)::invoke)
        val action = RecordingAction(NOT_AUTHORIZED, SUCCESS)

        // Act
        val actual = retry.retryOnceLinked(OTHER_WALLET_ID, ::isNotAuthorized, action::invoke)

        // Assert
        assertThat(actual).isEqualTo(SUCCESS)
        coVerify(exactly = 1) { ensureWalletLinkedUseCase.requestIfNeeded(otherUserWallet) }
    }

    @ParameterizedTest
    @EnumSource(value = Result::class, names = ["StatusUnknown", "Unavailable"])
    fun `GIVEN the wallet was not linked without a decline WHEN retryOnceLinked twice THEN asks again`(
        outcome: Result,
    ) = runTest {
        // Arrange
        coEvery { ensureWalletLinkedUseCase.requestIfNeeded(userWallet) } returns outcome
        val action = RecordingAction(NOT_AUTHORIZED)

        // Act
        val first = retry.retryOnceLinked(WALLET_ID, ::isNotAuthorized, action::invoke)
        val second = retry.retryOnceLinked(WALLET_ID, ::isNotAuthorized, action::invoke)

        // Assert
        assertThat(first).isEqualTo(NOT_AUTHORIZED)
        assertThat(second).isEqualTo(NOT_AUTHORIZED)
        assertThat(action.calls).isEqualTo(2)
        coVerify(exactly = 2) { ensureWalletLinkedUseCase.requestIfNeeded(userWallet) }
    }

    @Test
    fun `GIVEN the link mark could not be forgotten WHEN retryOnceLinked THEN returns the error without the sheet`() =
        runTest {
            // Arrange
            coEvery { walletDeviceLinkRepository.forgetLink(userWallet) } returns
                WalletLinkError.Failed(stage = WalletLinkError.Failed.Stage.Forget, reason = "io").left()
            val action = RecordingAction(NOT_AUTHORIZED)

            // Act
            val actual = retry.retryOnceLinked(WALLET_ID, ::isNotAuthorized, action::invoke)

            // Assert
            assertThat(actual).isEqualTo(NOT_AUTHORIZED)
            assertThat(action.calls).isEqualTo(1)
            coVerify(exactly = 0) { ensureWalletLinkedUseCase.requestIfNeeded(any()) }
        }

    @Test
    fun `GIVEN the wallet is gone WHEN retryOnceLinked THEN returns the error without the sheet`() = runTest {
        // Arrange
        every { getUserWalletUseCase(WALLET_ID) } returns GetUserWalletError.UserWalletNotFound.left()
        val action = RecordingAction(NOT_AUTHORIZED)

        // Act
        val actual = retry.retryOnceLinked(WALLET_ID, ::isNotAuthorized, action::invoke)

        // Assert
        assertThat(actual).isEqualTo(NOT_AUTHORIZED)
        assertThat(action.calls).isEqualTo(1)
        coVerify(exactly = 0) { walletDeviceLinkRepository.forgetLink(any()) }
        coVerify(exactly = 0) { ensureWalletLinkedUseCase.requestIfNeeded(any()) }
    }

    @Test
    fun `GIVEN a refusal and the user links WHEN retryOnceLinked with a result THEN the retry receives the refusal`() =
        runTest {
            // Arrange
            coEvery { ensureWalletLinkedUseCase.requestIfNeeded(userWallet) } returns Result.Linked
            val refusals = mutableListOf<TestError>()

            // Act
            val actual = retry.retryOnceLinked(
                userWalletId = WALLET_ID,
                result = NOT_AUTHORIZED,
                isNotAuthorized = ::isNotAuthorized,
                retry = { refusal ->
                    refusals.add(refusal)
                    SUCCESS
                },
            )

            // Assert
            assertThat(actual).isEqualTo(SUCCESS)
            assertThat(refusals).containsExactly(TestError.NotAuthorized)
        }

    @Test
    fun `GIVEN a result that is not a refusal WHEN retryOnceLinked with a result THEN the retry is not called`() =
        runTest {
            // Arrange
            var retries = 0

            // Act
            val actual = retry.retryOnceLinked(
                userWalletId = WALLET_ID,
                result = OTHER_FAILURE,
                isNotAuthorized = ::isNotAuthorized,
                retry = {
                    retries++
                    SUCCESS
                },
            )

            // Assert
            assertThat(actual).isEqualTo(OTHER_FAILURE)
            assertThat(retries).isEqualTo(0)
            coVerify(exactly = 0) { ensureWalletLinkedUseCase.requestIfNeeded(any()) }
        }

    @Test
    fun `GIVEN a refusal and the wallet is not linked WHEN retryOnceLinked with a result THEN the retry is not called`() =
        runTest {
            // Arrange
            coEvery { ensureWalletLinkedUseCase.requestIfNeeded(userWallet) } returns Result.Dismissed
            var retries = 0

            // Act
            val actual = retry.retryOnceLinked(
                userWalletId = WALLET_ID,
                result = NOT_AUTHORIZED,
                isNotAuthorized = ::isNotAuthorized,
                retry = {
                    retries++
                    SUCCESS
                },
            )

            // Assert
            assertThat(actual).isEqualTo(NOT_AUTHORIZED)
            assertThat(retries).isEqualTo(0)
        }

    @Test
    fun `GIVEN the retry is refused again WHEN retryOnceLinked with a result twice THEN asking stops`() = runTest {
        // Arrange
        coEvery { ensureWalletLinkedUseCase.requestIfNeeded(userWallet) } returns Result.Linked
        var retries = 0

        // Act
        repeat(2) {
            retry.retryOnceLinked(
                userWalletId = WALLET_ID,
                result = NOT_AUTHORIZED,
                isNotAuthorized = ::isNotAuthorized,
                retry = {
                    retries++
                    NOT_AUTHORIZED
                },
            )
        }

        // Assert
        assertThat(retries).isEqualTo(1)
        coVerify(exactly = 1) { ensureWalletLinkedUseCase.requestIfNeeded(userWallet) }
    }

    private fun isNotAuthorized(error: TestError): Boolean = error == TestError.NotAuthorized

    private class RecordingAction(vararg results: Either<TestError, String>) {

        private val results = results.toList()
        var calls = 0
            private set

        suspend fun invoke(): Either<TestError, String> = results[minOf(calls++, results.lastIndex)]
    }

    private enum class TestError { NotAuthorized, Other }

    private companion object {
        val WALLET_ID = UserWalletId("aa")
        val OTHER_WALLET_ID = UserWalletId("bb")
        val SUCCESS: Either<TestError, String> = "ok".right()
        val NOT_AUTHORIZED: Either<TestError, String> = TestError.NotAuthorized.left()
        val OTHER_FAILURE: Either<TestError, String> = TestError.Other.left()
    }
}