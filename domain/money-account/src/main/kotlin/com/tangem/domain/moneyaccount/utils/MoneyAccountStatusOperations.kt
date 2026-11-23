package com.tangem.domain.moneyaccount.utils

import arrow.core.Option
import arrow.core.raise.option
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.account.MoneyAccountStatusValue
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus

object MoneyAccountStatusOperations {

    fun AccountStatus.Money?.getCryptoCurrencyStatus(currency: CryptoCurrency): Option<CryptoCurrencyStatus> = option {
        val account = ensureNotNull(this@getCryptoCurrencyStatus?.value as? MoneyAccountStatusValue.Account)
        ensure(account.cryptoCurrency.id == currency.id)
        ensureNotNull(account.cryptoCurrencyStatus)
    }
}