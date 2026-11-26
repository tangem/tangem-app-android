package com.tangem.features.tangempay.withdraw

import com.tangem.features.swap.SwapFeatureEntry
import com.tangem.features.swap.SwapFeatureEntry.AccountFlow
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.wallet.UserWalletId

internal fun buildWithdrawSwapRoute(
    userWalletId: UserWalletId,
    cryptoCurrency: CryptoCurrency.Token,
    toCryptoCurrency: CryptoCurrency? = null,
    accountFlow: AccountFlow = AccountFlow.Withdraw,
    screenSource: String = AnalyticsParam.ScreensSources.TangemPay.value,
): SwapFeatureEntry = SwapFeatureEntry(
    fromCryptoCurrency = cryptoCurrency,
    userWalletId = userWalletId,
    screenSource = screenSource,
    fromCurrencyPosition = SwapFeatureEntry.CurrencyPosition.FROM,
    accountFlow = accountFlow,
    toCryptoCurrency = toCryptoCurrency,
)