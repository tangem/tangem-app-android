package com.tangem.domain.hotwallet

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.hotwallet.repository.HotWalletRepository
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class MarkMobileWalletCreatedUseCaseTest {

    private val hotWalletRepository: HotWalletRepository = mockk()
    private val userWalletsListRepository: UserWalletsListRepository = mockk()

    private val useCase = MarkMobileWalletCreatedUseCase(hotWalletRepository, userWalletsListRepository)

    @BeforeEach
    fun resetMocks() {
        clearMocks(hotWalletRepository, userWalletsListRepository)
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN creation history and saved wallets WHEN invoke THEN tells whether the wallet is the first`(
        model: FirstWalletModel,
    ) = runTest {
        // Arrange
        coEvery { hotWalletRepository.markMobileWalletCreated() } returns model.wasCreatedBefore
        coEvery { userWalletsListRepository.userWalletsSync() } returns model.userWallets

        // Act
        val actual = useCase()

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    @Test
    fun `GIVEN the store fails WHEN invoke THEN the wallet is not reported as the first`() = runTest {
        // Arrange
        coEvery { hotWalletRepository.markMobileWalletCreated() } throws IllegalStateException("corrupt store")

        // Act
        val actual = useCase()

        // Assert
        assertThat(actual).isFalse()
    }

    private fun provideTestModels() = listOf(
        FirstWalletModel(
            name = "never created, only this mobile wallet",
            wasCreatedBefore = false,
            userWallets = listOf(mockk<UserWallet.Cold>(), mockk<UserWallet.Hot>()),
            expected = true,
        ),
        FirstWalletModel(
            name = "created before and deleted since",
            wasCreatedBefore = true,
            userWallets = listOf(mockk<UserWallet.Hot>()),
            expected = false,
        ),
        FirstWalletModel(
            name = "created before the flag existed",
            wasCreatedBefore = false,
            userWallets = listOf(mockk<UserWallet.Hot>(), mockk<UserWallet.Hot>()),
            expected = false,
        ),
    )

    internal data class FirstWalletModel(
        val name: String,
        val wasCreatedBefore: Boolean,
        val userWallets: List<UserWallet>,
        val expected: Boolean,
    ) {
        override fun toString(): String = name
    }
}