package com.tangem.features.moneyaccount.main.ui.state

import androidx.annotation.DrawableRes
import androidx.compose.runtime.Immutable
import com.tangem.core.ui.extensions.TextReference
import com.tangem.features.moneyaccount.main.entity.MoneyAccountMainUM

@Immutable
internal data class MoneyAccountCurrencyRowUM(
    val appearance: AppearanceUM,
    val state: MoneyAccountMainUM,
) {

    @Immutable
    data class AppearanceUM(
        val title: TextReference,
        val subtitle: TextReference,
        @DrawableRes val flagRes: Int,
        val testTag: String,
    )
}