package com.tangem.features.tangempay.withdraw

import com.tangem.features.swap.SwapEntry
import com.tangem.features.swap.SwapEntry.AccountFlow
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.wallet.UserWalletId

internal fun buildWithdrawSwapRoute(
    userWalletId: UserWalletId,
    cryptoCurrency: CryptoCurrency.Token,
    toCryptoCurrency: CryptoCurrency? = null,
    accountFlow: AccountFlow = AccountFlow.Withdraw,
    screenSource: String = AnalyticsParam.ScreensSources.TangemPay.value,
): SwapEntry = SwapEntry(
    fromCryptoCurrency = cryptoCurrency,
    userWalletId = userWalletId,
    screenSource = screenSource,
    fromCurrencyPosition = SwapEntry.CurrencyPosition.FROM,
    accountFlow = accountFlow,
    toCryptoCurrency = toCryptoCurrency,
)