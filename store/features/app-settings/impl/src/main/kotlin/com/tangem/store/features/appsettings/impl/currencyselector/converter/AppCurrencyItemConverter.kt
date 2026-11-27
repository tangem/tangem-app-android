package com.tangem.store.features.appsettings.impl.currencyselector.converter

import com.tangem.domain.appcurrency.model.AppCurrency
import com.tangem.store.features.appsettings.impl.currencyselector.AppCurrencySelectorState
import com.tangem.utils.converter.Converter

internal class AppCurrencyItemConverter : Converter<AppCurrency, AppCurrencySelectorState.Currency> {

    override fun convert(value: AppCurrency): AppCurrencySelectorState.Currency {
        val fullCurrencyName = with(value) { "$name ($code) — $symbol" }

        return AppCurrencySelectorState.Currency(value.code, fullCurrencyName)
    }
}