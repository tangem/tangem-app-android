package com.tangem.domain.moneyaccount.utils

import arrow.core.None
import arrow.core.Option
import arrow.core.some
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.domain.models.account.MoneyAccountStatusValue
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.moneyaccount.derivation.MONEY_ACCOUNT_DERIVATION_PATH
import com.tangem.domain.moneyaccount.utils.MoneyAccountStatusOperations.getCryptoCurrencyStatus
import com.tangem.test.core.ProvideTestModels
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class MoneyAccountStatusOperationsTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN money account status WHEN getCryptoCurrencyStatus THEN returns status of requested currency`(
        model: StatusModel,
    ) {
        // Act
        val actual = model.accountStatus.getCryptoCurrencyStatus(model.currency)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    private fun provideTestModels(): List<StatusModel> {
        val active = activeAccount(balance = BALANCE)
        return listOf(
            StatusModel(
                name = "no account status",
                accountStatus = null,
                currency = ACCOUNT_TOKEN,
                expected = None,
            ),
            StatusModel(
                name = "active account",
                accountStatus = moneyAccountStatus(active),
                currency = ACCOUNT_TOKEN,
                expected = requireNotNull(active.cryptoCurrencyStatus).some(),
            ),
            StatusModel(
                name = "account without balance",
                accountStatus = moneyAccountStatus(activeAccount(balance = null)),
                currency = ACCOUNT_TOKEN,
                expected = None,
            ),
            StatusModel(
                name = "portfolio token of the same contract",
                accountStatus = moneyAccountStatus(active),
                currency = PORTFOLIO_TOKEN,
                expected = None,
            ),
            StatusModel(
                name = "no account",
                accountStatus = moneyAccountStatus(MoneyAccountStatusValue.Empty),
                currency = ACCOUNT_TOKEN,
                expected = None,
            ),
            StatusModel(
                name = "account activating",
                accountStatus = moneyAccountStatus(
                    MoneyAccountStatusValue.Onboarding.Activating(
                        source = StatusSource.ACTUAL,
                        customerId = CUSTOMER_ID,
                        step = MoneyAccountStatusValue.Onboarding.Activating.Step.ISSUING,
                    ),
                ),
                currency = ACCOUNT_TOKEN,
                expected = None,
            ),
            StatusModel(
                name = "status unavailable",
                accountStatus = moneyAccountStatus(MoneyAccountStatusValue.Error.Unavailable),
                currency = ACCOUNT_TOKEN,
                expected = None,
            ),
        )
    }

    private fun activeAccount(balance: MoneyAccountStatusValue.Balance?) = MoneyAccountStatusValue.Account.Active(
        source = StatusSource.ACTUAL,
        cryptoCurrency = ACCOUNT_TOKEN,
        balance = balance,
        customerId = CUSTOMER_ID,
        productInstanceId = "instance",
        error = null,
        isKycAdditionalInfoRequired = false,
    )

    private fun moneyAccountStatus(value: MoneyAccountStatusValue) = AccountStatus.Money(
        account = Account.Money(userWalletId = USER_WALLET_ID, currency = MoneyAccountCurrency.USD),
        value = value,
    )

    internal data class StatusModel(
        val name: String,
        val accountStatus: AccountStatus.Money?,
        val currency: CryptoCurrency,
        val expected: Option<CryptoCurrencyStatus>,
    ) {
        override fun toString(): String = name
    }

    private companion object {
        const val CUSTOMER_ID = "customer"
        const val USDC_CONTRACT = "0x3c499c542cef5e3811e1192ce70d8cc03d5c3359"

        val USER_WALLET_ID = UserWalletId("011")
        val ACCOUNT_TOKEN = polygonUsdc(Network.DerivationPath.Custom(MONEY_ACCOUNT_DERIVATION_PATH.rawPath))
        val PORTFOLIO_TOKEN = polygonUsdc(Network.DerivationPath.Card("m/44'/60'/0'/0/0"))
        val BALANCE = MoneyAccountStatusValue.Balance(
            cryptoAmount = BigDecimal("25"),
            depositAddress = "0xdeposit",
            currencyCode = "USD",
            fiatRate = BigDecimal.ONE,
        )

        fun polygonUsdc(derivationPath: Network.DerivationPath): CryptoCurrency.Token = mockk {
            every { id } returns CryptoCurrency.ID(
                prefix = CryptoCurrency.ID.Prefix.TOKEN_PREFIX,
                body = CryptoCurrency.ID.Body.create(rawId = "polygon-pos", derivationPath = derivationPath),
                suffix = CryptoCurrency.ID.Suffix.RawID(rawId = "usd-coin", contractAddress = USDC_CONTRACT),
            )
        }
    }
}