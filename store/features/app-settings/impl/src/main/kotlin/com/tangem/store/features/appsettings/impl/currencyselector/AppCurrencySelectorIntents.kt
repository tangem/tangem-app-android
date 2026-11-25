package com.tangem.store.features.appsettings.impl.currencyselector

internal interface AppCurrencySelectorIntents {

    fun onBackClick()

    fun onSearchClick()

    fun onSearchInputChange(input: String)

    fun onCurrencyClick(currency: AppCurrencySelectorState.Currency)

    fun onDismissSearchClick()
}