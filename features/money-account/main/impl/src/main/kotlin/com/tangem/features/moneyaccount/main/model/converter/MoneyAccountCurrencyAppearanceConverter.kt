package com.tangem.features.moneyaccount.main.model.converter

import androidx.annotation.StringRes
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.test.MoneyAccountTestTags
import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.features.moneyaccount.main.ui.state.MoneyAccountCurrencyRowUM
import com.tangem.utils.converter.Converter
import com.tangem.features.moneyaccount.main.impl.R as ImplR

internal class MoneyAccountCurrencyAppearanceConverter :
    Converter<MoneyAccountCurrency, MoneyAccountCurrencyRowUM.AppearanceUM> {

    override fun convert(value: MoneyAccountCurrency): MoneyAccountCurrencyRowUM.AppearanceUM = when (value) {
        MoneyAccountCurrency.USD -> MoneyAccountCurrencyRowUM.AppearanceUM(
            title = resourceReference(R.string.money_account_main_name),
            subtitle = resourceReference(value.transferRailRes()),
            flagRes = ImplR.drawable.img_flag_usa_40,
            testTag = MoneyAccountTestTags.MAIN_ROW,
        )
        MoneyAccountCurrency.EUR -> MoneyAccountCurrencyRowUM.AppearanceUM(
            title = resourceReference(R.string.money_account_eur_main_name),
            subtitle = resourceReference(value.transferRailRes()),
            flagRes = ImplR.drawable.img_flag_eu_40,
            testTag = MoneyAccountTestTags.MAIN_ROW_EUR,
        )
    }
}

@StringRes
internal fun MoneyAccountCurrency.transferRailRes(): Int = when (this) {
    MoneyAccountCurrency.USD -> R.string.money_account_main_status_active_v2
    MoneyAccountCurrency.EUR -> R.string.money_account_eur_main_status_active
}