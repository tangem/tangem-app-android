package com.tangem.features.tangempay.ui.state

import androidx.compose.runtime.Immutable
import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.features.tangempay.entity.TangemPayMainUM

@Immutable
internal data class TangemPayAccountsBlockUM(
    val group: TangemPayGroupUM,
    val payment: TangemPayMainUM,
    val moneyAccountCurrencies: List<MoneyAccountCurrency>,
)