package com.tangem.feature.swap.domain.account

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.account.PaymentAccountStatusValue
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.flow.PaymentAccountStatusSupplier
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class PaymentAccountUnderlyingCurrenciesTest {

    private val paymentAccountStatusSupplier: PaymentAccountStatusSupplier = mockk()
    private val sut = PaymentAccountUnderlyingCurrencies(paymentAccountStatusSupplier)

    private val walletId = UserWalletId("011")

    @BeforeEach
    fun reset() = clearMocks(paymentAccountStatusSupplier)

    @Test
    fun `GIVEN account holds several currencies WHEN get THEN returns all of them`() = runTest {
        // Arrange
        val usdcPolygon = paymentCurrencyStatus()
        val usdcTron = paymentCurrencyStatus()
        coEvery { paymentAccountStatusSupplier.getSyncOrNull(walletId) } returns loadedStatus(usdcPolygon, usdcTron)

        // Act
        val result = sut.get(walletId)

        // Assert
        assertThat(result).containsExactly(usdcPolygon, usdcTron).inOrder()
    }

    @Test
    fun `GIVEN no payment account WHEN get THEN returns empty`() = runTest {
        // Arrange
        coEvery { paymentAccountStatusSupplier.getSyncOrNull(walletId) } returns null

        // Act
        val result = sut.get(walletId)

        // Assert
        assertThat(result).isEmpty()
    }

    private fun paymentCurrencyStatus(): CryptoCurrencyStatus = mockk()

    private fun loadedStatus(vararg statuses: CryptoCurrencyStatus) = AccountStatus.Payment(
        account = Account.Payment(userWalletId = walletId),
        value = mockk<PaymentAccountStatusValue.Loaded> {
            every { cryptoCurrencyStatuses } returns statuses.toList()
        },
    )
}