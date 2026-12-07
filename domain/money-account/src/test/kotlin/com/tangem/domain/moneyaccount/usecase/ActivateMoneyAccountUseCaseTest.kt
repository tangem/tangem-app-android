package com.tangem.domain.moneyaccount.usecase

import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.crypto.hdWallet.DerivationPath
import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.moneyaccount.repository.MoneyAccountActivationRepository
import com.tangem.domain.tangempay.model.MoneyAccountDepositCredentials
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class ActivateMoneyAccountUseCaseTest {

    private val repository: MoneyAccountActivationRepository = mockk()

    private val useCase = ActivateMoneyAccountUseCase(repository = repository)

    @BeforeEach
    fun resetMocks() {
        clearMocks(repository)
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN currency WHEN invoke THEN activates money account at currency derivation path`(model: CurrencyModel) =
        runTest {
            // Arrange
            coEvery { repository.activateMoneyAccount(USER_WALLET_ID, model.expectedPath) } returns CREDENTIALS.right()

            // Act
            val actual = useCase(userWalletId = USER_WALLET_ID, currency = model.currency)

            // Assert
            assertThat(actual).isEqualTo(CREDENTIALS.right())
        }

    private fun provideTestModels() = listOf(
        CurrencyModel(currency = MoneyAccountCurrency.USD, expectedPath = DerivationPath("m/44'/60'/999998'/0/0")),
        CurrencyModel(currency = MoneyAccountCurrency.EUR, expectedPath = DerivationPath("m/44'/60'/999997'/0/0")),
    )

    data class CurrencyModel(val currency: MoneyAccountCurrency, val expectedPath: DerivationPath)

    private companion object {
        val USER_WALLET_ID = UserWalletId("011")
        val CREDENTIALS = MoneyAccountDepositCredentials(address = "0xVA", signature = "0xSIG")
    }
}