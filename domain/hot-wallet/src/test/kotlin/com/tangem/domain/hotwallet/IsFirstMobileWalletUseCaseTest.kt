package com.tangem.domain.hotwallet

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.hotwallet.repository.HotWalletRepository
import com.tangem.domain.models.wallet.UserWalletId
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

internal class IsFirstMobileWalletUseCaseTest {

    private val hotWalletRepository: HotWalletRepository = mockk()
    private val useCase = IsFirstMobileWalletUseCase(hotWalletRepository)

    @BeforeEach
    fun resetMocks() {
        clearMocks(hotWalletRepository)
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `GIVEN the stored first wallet WHEN invoke THEN tells whether it is this wallet`(isFirst: Boolean) = runTest {
        // Arrange
        coEvery { hotWalletRepository.isFirstMobileWallet(WALLET_ID) } returns isFirst

        // Act
        val actual = useCase(WALLET_ID)

        // Assert
        assertThat(actual).isEqualTo(isFirst)
    }

    @Test
    fun `GIVEN the store fails WHEN invoke THEN the wallet is not reported as the first`() = runTest {
        // Arrange
        coEvery { hotWalletRepository.isFirstMobileWallet(WALLET_ID) } throws IllegalStateException("corrupt store")

        // Act
        val actual = useCase(WALLET_ID)

        // Assert
        assertThat(actual).isFalse()
    }

    private companion object {
        val WALLET_ID = UserWalletId("011")
    }
}