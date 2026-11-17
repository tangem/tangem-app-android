package com.tangem.domain.tangempay.utils

import arrow.core.Option
import arrow.core.toOption
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.account.PaymentAccountStatusValue
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus

object PaymentAccountStatusOperations {

    fun AccountStatus.Payment?.getCryptoCurrencyStatuses(): List<CryptoCurrencyStatus> {
        val loaded = this?.value as? PaymentAccountStatusValue.Loaded ?: return emptyList()
        return loaded.cryptoCurrencyStatuses
    }

    fun AccountStatus.Payment?.getCryptoCurrencyStatus(currency: CryptoCurrency): Option<CryptoCurrencyStatus> {
        return getCryptoCurrencyStatuses()
            .firstOrNull { status -> status.currency.id == currency.id }
            .toOption()
    }
}