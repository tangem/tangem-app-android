package com.tangem.domain.tangempay.utils

import arrow.core.None
import arrow.core.Option
import arrow.core.some
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.account.PaymentAccountStatusValue
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.utils.PaymentAccountStatusOperations.getCryptoCurrencyStatus
import com.tangem.domain.tangempay.utils.PaymentAccountStatusOperations.getCryptoCurrencyStatuses
import com.tangem.test.core.ProvideTestModels
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

internal class PaymentAccountStatusOperationsTest {

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class GetCryptoCurrencyStatus {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN payment account status WHEN getCryptoCurrencyStatus THEN returns status of requested currency`(
            model: StatusModel,
        ) {
            // Act
            val actual = model.accountStatus.getCryptoCurrencyStatus(model.currency)

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            StatusModel(
                name = "no account status",
                accountStatus = null,
                currency = POLYGON_USDC,
                expected = None,
            ),
            StatusModel(
                name = "account unavailable",
                accountStatus = paymentStatus(PaymentAccountStatusValue.Error.Unavailable),
                currency = POLYGON_USDC,
                expected = None,
            ),
            StatusModel(
                name = "loaded without available networks",
                accountStatus = loadedStatus(),
                currency = POLYGON_USDC,
                expected = None,
            ),
            StatusModel(
                name = "currency on the first network",
                accountStatus = loadedStatus(POLYGON_USDC_STATUS, TRON_USDC_STATUS),
                currency = POLYGON_USDC,
                expected = POLYGON_USDC_STATUS.some(),
            ),
            StatusModel(
                name = "currency on the second network",
                accountStatus = loadedStatus(POLYGON_USDC_STATUS, TRON_USDC_STATUS),
                currency = TRON_USDC,
                expected = TRON_USDC_STATUS.some(),
            ),
            StatusModel(
                name = "currency the account does not hold",
                accountStatus = loadedStatus(POLYGON_USDC_STATUS, TRON_USDC_STATUS),
                currency = ETHEREUM_USDC,
                expected = None,
            ),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class GetCryptoCurrencyStatuses {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN payment account status WHEN getCryptoCurrencyStatuses THEN returns statuses of every network`(
            model: StatusesModel,
        ) {
            // Act
            val actual = model.accountStatus.getCryptoCurrencyStatuses()

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            StatusesModel(
                name = "no account status",
                accountStatus = null,
                expected = emptyList(),
            ),
            StatusesModel(
                name = "account unavailable",
                accountStatus = paymentStatus(PaymentAccountStatusValue.Error.Unavailable),
                expected = emptyList(),
            ),
            StatusesModel(
                name = "loaded with two networks",
                accountStatus = loadedStatus(POLYGON_USDC_STATUS, TRON_USDC_STATUS),
                expected = listOf(POLYGON_USDC_STATUS, TRON_USDC_STATUS),
            ),
        )
    }

    internal data class StatusModel(
        val name: String,
        val accountStatus: AccountStatus.Payment?,
        val currency: CryptoCurrency,
        val expected: Option<CryptoCurrencyStatus>,
    ) {
        override fun toString(): String = name
    }

    internal data class StatusesModel(
        val name: String,
        val accountStatus: AccountStatus.Payment?,
        val expected: List<CryptoCurrencyStatus>,
    ) {
        override fun toString(): String = name
    }

    private companion object {
        const val USDC_CONTRACT = "0x3c499c542cef5e3811e1192ce70d8cc03d5c3359"

        val USER_WALLET_ID = UserWalletId("011")
        val DERIVATION_PATH = Network.DerivationPath.Custom("m/44'/60'/999999'/0/0")

        val POLYGON_USDC = usdc(rawNetworkId = "polygon-pos")
        val TRON_USDC = usdc(rawNetworkId = "tron")
        val ETHEREUM_USDC = usdc(rawNetworkId = "ethereum")
        val POLYGON_USDC_STATUS = CryptoCurrencyStatus(currency = POLYGON_USDC, value = mockk())
        val TRON_USDC_STATUS = CryptoCurrencyStatus(currency = TRON_USDC, value = mockk())

        fun usdc(rawNetworkId: String): CryptoCurrency.Token = mockk {
            every { id } returns CryptoCurrency.ID(
                prefix = CryptoCurrency.ID.Prefix.TOKEN_PREFIX,
                body = CryptoCurrency.ID.Body.create(rawId = rawNetworkId, derivationPath = DERIVATION_PATH),
                suffix = CryptoCurrency.ID.Suffix.RawID(rawId = "usd-coin", contractAddress = USDC_CONTRACT),
            )
        }

        fun loadedStatus(vararg statuses: CryptoCurrencyStatus) = paymentStatus(
            value = mockk<PaymentAccountStatusValue.Loaded> {
                every { cryptoCurrencyStatuses } returns statuses.toList()
            },
        )

        fun paymentStatus(value: PaymentAccountStatusValue) = AccountStatus.Payment(
            account = Account.Payment(userWalletId = USER_WALLET_ID),
            value = value,
        )
    }
}