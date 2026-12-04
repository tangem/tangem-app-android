package com.tangem.domain.moneyaccount.utils

import arrow.core.Option
import arrow.core.raise.option
import arrow.core.toOption
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.domain.models.account.MoneyAccountStatusValue
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.moneyaccount.flow.MoneyAccountStatusSupplier

object MoneyAccountStatusOperations {

    fun AccountStatus.Money?.getCryptoCurrencyStatus(currency: CryptoCurrency): Option<CryptoCurrencyStatus> = option {
        val account = ensureNotNull(this@getCryptoCurrencyStatus?.value as? MoneyAccountStatusValue.Account)
        ensure(account.cryptoCurrency.id == currency.id)
        ensureNotNull(account.cryptoCurrencyStatus)
    }

    suspend fun MoneyAccountStatusSupplier.findCryptoCurrencyStatusSync(
        userWalletId: UserWalletId,
        currency: CryptoCurrency,
    ): Option<CryptoCurrencyStatus> {
        return MoneyAccountCurrency.entries.firstNotNullOfOrNull { moneyCurrency ->
            getSyncOrNull(userWalletId = userWalletId, currency = moneyCurrency)
                .getCryptoCurrencyStatus(currency)
                .getOrNull()
        }.toOption()
    }
}