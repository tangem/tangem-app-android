package com.tangem.domain.wallets.usecase

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.wallets.registration.WalletDeviceLinkRepository
import com.tangem.domain.wallets.registration.WalletLinkRequester
import com.tangem.domain.wallets.usecase.EnsureWalletLinkedUseCase.Outcome
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

internal class EnsureWalletLinkedUseCaseTest {

    private val walletDeviceLinkRepository: WalletDeviceLinkRepository = mockk()
    private val walletLinkRequester: WalletLinkRequester = mockk()
    private val userWallet: UserWallet = mockk()

    private val useCase = EnsureWalletLinkedUseCase(walletDeviceLinkRepository, walletLinkRequester)

    @BeforeEach
    fun setup() {
        clearMocks(walletDeviceLinkRepository, walletLinkRequester)
        every { walletDeviceLinkRepository.canBeLinked(userWallet) } returns true
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Invoke {

        @Test
        fun `GIVEN linked wallet WHEN invoke THEN returns true without asking the user`() = runTest {
            // Arrange
            every { walletDeviceLinkRepository.isLinked(userWallet) } returns flowOf(true)

            // Act
            val actual = useCase(userWallet)

            // Assert
            assertThat(actual).isTrue()
            coVerify(exactly = 0) { walletLinkRequester.requestLink(any()) }
        }

        @Test
        fun `GIVEN link status unknown WHEN invoke THEN returns true without asking the user`() = runTest {
            // Arrange
            every { walletDeviceLinkRepository.isLinked(userWallet) } returns emptyFlow()

            // Act
            val actual = useCase(userWallet)

            // Assert
            assertThat(actual).isTrue()
            coVerify(exactly = 0) { walletLinkRequester.requestLink(any()) }
        }

        @Test
        fun `GIVEN wallet that can not be linked WHEN invoke THEN returns true without asking the user`() = runTest {
            // Arrange
            every { walletDeviceLinkRepository.canBeLinked(userWallet) } returns false

            // Act
            val actual = useCase(userWallet)

            // Assert
            assertThat(actual).isTrue()
            coVerify(exactly = 0) { walletLinkRequester.requestLink(any()) }
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN not linked wallet WHEN invoke THEN asks the user and returns whether it got linked`(
            model: RequestModel,
        ) = runTest {
            // Arrange
            every { walletDeviceLinkRepository.isLinked(userWallet) } returns flowOf(false)
            coEvery { walletLinkRequester.requestLink(userWallet) } returns model.result

            // Act
            val actual = useCase(userWallet)

            // Assert
            assertThat(actual).isEqualTo(model.expected)
            coVerify(exactly = 1) { walletLinkRequester.requestLink(userWallet) }
        }

        private fun provideTestModels() = listOf(
            RequestModel(result = WalletLinkRequester.Result.Linked, expected = true),
            RequestModel(result = WalletLinkRequester.Result.Dismissed, expected = false),
            RequestModel(result = WalletLinkRequester.Result.Unavailable, expected = false),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class RequestIfNeeded {

        @Test
        fun `GIVEN wallet that can not be linked WHEN requestIfNeeded THEN returns NotSupported`() = runTest {
            // Arrange
            every { walletDeviceLinkRepository.canBeLinked(userWallet) } returns false

            // Act
            val actual = useCase.requestIfNeeded(userWallet)

            // Assert
            assertThat(actual).isEqualTo(Outcome.NotSupported)
            coVerify(exactly = 0) { walletLinkRequester.requestLink(any()) }
        }

        @Test
        fun `GIVEN linked wallet WHEN requestIfNeeded THEN returns Linked`() = runTest {
            // Arrange
            every { walletDeviceLinkRepository.isLinked(userWallet) } returns flowOf(true)

            // Act
            val actual = useCase.requestIfNeeded(userWallet)

            // Assert
            assertThat(actual).isEqualTo(Outcome.Linked)
            coVerify(exactly = 0) { walletLinkRequester.requestLink(any()) }
        }

        @Test
        fun `GIVEN link status unknown WHEN requestIfNeeded THEN returns StatusUnknown`() = runTest {
            // Arrange
            every { walletDeviceLinkRepository.isLinked(userWallet) } returns emptyFlow()

            // Act
            val actual = useCase.requestIfNeeded(userWallet)

            // Assert
            assertThat(actual).isEqualTo(Outcome.StatusUnknown)
            coVerify(exactly = 0) { walletLinkRequester.requestLink(any()) }
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN not linked wallet WHEN requestIfNeeded THEN returns the sheet result`(model: OutcomeModel) =
            runTest {
                // Arrange
                every { walletDeviceLinkRepository.isLinked(userWallet) } returns flowOf(false)
                coEvery { walletLinkRequester.requestLink(userWallet) } returns model.result

                // Act
                val actual = useCase.requestIfNeeded(userWallet)

                // Assert
                assertThat(actual).isEqualTo(model.expected)
                coVerify(exactly = 1) { walletLinkRequester.requestLink(userWallet) }
            }

        private fun provideTestModels() = listOf(
            OutcomeModel(result = WalletLinkRequester.Result.Linked, expected = Outcome.Linked),
            OutcomeModel(result = WalletLinkRequester.Result.Dismissed, expected = Outcome.Dismissed),
            OutcomeModel(result = WalletLinkRequester.Result.Unavailable, expected = Outcome.Unavailable),
        )
    }

    data class RequestModel(val result: WalletLinkRequester.Result, val expected: Boolean)

    data class OutcomeModel(val result: WalletLinkRequester.Result, val expected: Outcome)
}