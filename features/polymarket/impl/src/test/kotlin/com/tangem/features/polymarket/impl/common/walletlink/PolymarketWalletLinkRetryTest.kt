package com.tangem.features.polymarket.impl.common.walletlink

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.wallets.models.errors.GetUserWalletError
import com.tangem.domain.wallets.registration.WalletLinkRequester
import com.tangem.domain.wallets.usecase.GetUserWalletUseCase
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

internal class PolymarketWalletLinkRetryTest {

    private val getUserWalletUseCase: GetUserWalletUseCase = mockk()
    private val walletLinkRequester: WalletLinkRequester = mockk()
    private val userWallet: UserWallet = mockk()
    private val otherUserWallet: UserWallet = mockk()

    private lateinit var retry: PolymarketWalletLinkRetry

    @BeforeEach
    fun setUp() {
        clearMocks(getUserWalletUseCase, walletLinkRequester)
        every { getUserWalletUseCase(WALLET_ID) } returns userWallet.right()
        every { getUserWalletUseCase(OTHER_WALLET_ID) } returns otherUserWallet.right()
        retry = PolymarketWalletLinkRetry(
            getUserWalletUseCase = getUserWalletUseCase,
            walletLinkRequester = walletLinkRequester,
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
        coVerify(exactly = 0) { walletLinkRequester.requestLink(any()) }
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
        coVerify(exactly = 0) { walletLinkRequester.requestLink(any()) }
    }

    @Test
    fun `GIVEN not authorized and the user links WHEN retryOnceLinked THEN returns the second result`() = runTest {
        // Arrange
        coEvery { walletLinkRequester.requestLink(userWallet) } returns WalletLinkRequester.Result.Linked
        val action = RecordingAction(NOT_AUTHORIZED, SUCCESS)

        // Act
        val actual = retry.retryOnceLinked(WALLET_ID, ::isNotAuthorized, action::invoke)

        // Assert
        assertThat(actual).isEqualTo(SUCCESS)
        assertThat(action.calls).isEqualTo(2)
        coVerify(exactly = 1) { walletLinkRequester.requestLink(userWallet) }
    }

    @Test
    fun `GIVEN the retry after linking fails again WHEN retryOnceLinked THEN returns it without a second sheet`() =
        runTest {
            // Arrange
            coEvery { walletLinkRequester.requestLink(userWallet) } returns WalletLinkRequester.Result.Linked
            val action = RecordingAction(NOT_AUTHORIZED, NOT_AUTHORIZED)

            // Act
            val actual = retry.retryOnceLinked(WALLET_ID, ::isNotAuthorized, action::invoke)

            // Assert
            assertThat(actual).isEqualTo(NOT_AUTHORIZED)
            assertThat(action.calls).isEqualTo(2)
            coVerify(exactly = 1) { walletLinkRequester.requestLink(userWallet) }
        }

    @Test
    fun `GIVEN the user dismisses the sheet WHEN retryOnceLinked twice THEN returns the error and asks once`() =
        runTest {
            // Arrange
            coEvery { walletLinkRequester.requestLink(userWallet) } returns WalletLinkRequester.Result.Dismissed
            val action = RecordingAction(NOT_AUTHORIZED)

            // Act
            val first = retry.retryOnceLinked(WALLET_ID, ::isNotAuthorized, action::invoke)
            val second = retry.retryOnceLinked(WALLET_ID, ::isNotAuthorized, action::invoke)

            // Assert
            assertThat(first).isEqualTo(NOT_AUTHORIZED)
            assertThat(second).isEqualTo(NOT_AUTHORIZED)
            assertThat(action.calls).isEqualTo(2)
            coVerify(exactly = 1) { walletLinkRequester.requestLink(userWallet) }
        }

    @Test
    fun `GIVEN one wallet was declined WHEN retryOnceLinked for another wallet THEN shows the sheet`() = runTest {
        // Arrange
        coEvery { walletLinkRequester.requestLink(userWallet) } returns WalletLinkRequester.Result.Dismissed
        coEvery { walletLinkRequester.requestLink(otherUserWallet) } returns WalletLinkRequester.Result.Linked
        retry.retryOnceLinked(WALLET_ID, ::isNotAuthorized, RecordingAction(NOT_AUTHORIZED)::invoke)
        val action = RecordingAction(NOT_AUTHORIZED, SUCCESS)

        // Act
        val actual = retry.retryOnceLinked(OTHER_WALLET_ID, ::isNotAuthorized, action::invoke)

        // Assert
        assertThat(actual).isEqualTo(SUCCESS)
        coVerify(exactly = 1) { walletLinkRequester.requestLink(otherUserWallet) }
    }

    @Test
    fun `GIVEN the sheet never appears WHEN retryOnceLinked twice THEN returns the error and asks again`() = runTest {
        // Arrange
        coEvery { walletLinkRequester.requestLink(userWallet) } coAnswers {
            withTimeout(timeMillis = 1_000) { awaitCancellation() }
        }
        val action = RecordingAction(NOT_AUTHORIZED)

        // Act
        val first = retry.retryOnceLinked(WALLET_ID, ::isNotAuthorized, action::invoke)
        val second = retry.retryOnceLinked(WALLET_ID, ::isNotAuthorized, action::invoke)

        // Assert
        assertThat(first).isEqualTo(NOT_AUTHORIZED)
        assertThat(second).isEqualTo(NOT_AUTHORIZED)
        assertThat(action.calls).isEqualTo(2)
        coVerify(exactly = 2) { walletLinkRequester.requestLink(userWallet) }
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
        coVerify(exactly = 0) { walletLinkRequester.requestLink(any()) }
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