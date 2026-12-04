package com.tangem.domain.polymarket.usecase

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.account.PredictionAccountStatusValue
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.model.PolymarketAddresses
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import java.math.BigDecimal

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class GetPredictionWithdrawSourceStatusUseCaseTest {

    private val deriveAddresses: DerivePolymarketAddressesUseCase = mockk()

    private val useCase = GetPredictionWithdrawSourceStatusUseCase(deriveAddresses = deriveAddresses)

    @BeforeEach
    fun resetMocks() {
        clearMocks(deriveAddresses)
        coEvery { deriveAddresses.stored(userWalletId = USER_WALLET_ID) } returns POLYMARKET_ADDRESSES
    }

    @ParameterizedTest
    @MethodSource("provideBridgeAddresses")
    fun `GIVEN an active account and a stored deposit wallet WHEN resolved THEN the source is at the deposit wallet`(
        bridgeAddress: String?,
    ) = runTest {
        // Arrange
        val status = activeStatus(depositAddress = bridgeAddress)

        // Act
        val actual = useCase(userWalletId = USER_WALLET_ID, accountStatus = status)

        // Assert
        assertThat(actual?.currency).isSameInstanceAs(DEPOSIT_CURRENCY)
        assertThat(actual?.value?.networkAddress?.defaultAddress?.value).isEqualTo(DEPOSIT_WALLET_ADDRESS)
        assertThat(actual?.value?.amount).isEqualTo(BigDecimal.TEN)
    }

    @Test
    fun `GIVEN no stored deposit wallet WHEN resolved THEN there is no source`() = runTest {
        // Arrange
        coEvery { deriveAddresses.stored(userWalletId = USER_WALLET_ID) } returns null

        // Act
        val actual = useCase(userWalletId = USER_WALLET_ID, accountStatus = activeStatus(depositAddress = null))

        // Assert
        assertThat(actual).isNull()
    }

    @ParameterizedTest
    @MethodSource("provideInactiveStatuses")
    fun `GIVEN an account that is not active WHEN resolved THEN there is no source`(
        status: PredictionAccountStatusValue,
    ) = runTest {
        // Act
        val actual = useCase(userWalletId = USER_WALLET_ID, accountStatus = status)

        // Assert
        assertThat(actual).isNull()
    }

    private fun provideBridgeAddresses() = listOf(BRIDGE_ADDRESS, null)

    private fun provideInactiveStatuses() = listOf(
        PredictionAccountStatusValue.Loading,
        PredictionAccountStatusValue.NotOnboarded,
        PredictionAccountStatusValue.Onboarded(source = StatusSource.ACTUAL),
        PredictionAccountStatusValue.Onboarding(
            source = StatusSource.ACTUAL,
            stage = PredictionAccountStatusValue.Onboarding.Stage.APPROVING,
        ),
        PredictionAccountStatusValue.Error.OnboardingFailed,
        PredictionAccountStatusValue.Error.Unavailable,
    )

    private companion object {
        val USER_WALLET_ID = UserWalletId(stringValue = "011")
        const val BRIDGE_ADDRESS = "0xbridge0000000000000000000000000000000001"
        const val DEPOSIT_WALLET_ADDRESS = "0x2222222222222222222222222222222222222222"

        val DEPOSIT_CURRENCY = mockk<CryptoCurrency.Token>(relaxed = true)

        val POLYMARKET_ADDRESSES = PolymarketAddresses(
            ownerAddress = "0x1111111111111111111111111111111111111111",
            depositWalletAddress = DEPOSIT_WALLET_ADDRESS,
            userWalletId = USER_WALLET_ID,
        )

        fun activeStatus(depositAddress: String?) = PredictionAccountStatusValue.Active(
            source = StatusSource.ACTUAL,
            balance = BigDecimal.TEN,
            fiatRate = BigDecimal.ONE,
            depositCurrency = DEPOSIT_CURRENCY,
            depositAddress = depositAddress,
        )
    }
}