package com.tangem.domain.moneyaccount.currency

import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.wallet.UserWalletId

interface MoneyAccountCurrencyFactory {

    fun create(userWalletId: UserWalletId, currency: MoneyAccountCurrency): CryptoCurrency.Token

    companion object {
        val USD_TOKEN_ID = CryptoCurrency.RawID("usd-coin")
        const val USD_TOKEN_NAME = "USDC"
        const val USD_TOKEN_CONTRACT_ADDRESS = "0x3c499c542cef5e3811e1192ce70d8cc03d5c3359"
        const val USD_TOKEN_DECIMALS = 6

        val EUR_TOKEN_ID = CryptoCurrency.RawID("euro-coin")
        const val EUR_TOKEN_NAME = "EURC"
        const val EUR_TOKEN_CONTRACT_ADDRESS = "0x60a3e35cc302bfa44cb288bc5a4f316fdb1adb42"
        const val EUR_TOKEN_DECIMALS = 6
    }
}