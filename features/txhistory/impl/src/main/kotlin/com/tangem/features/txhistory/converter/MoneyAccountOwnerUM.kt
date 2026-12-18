package com.tangem.features.txhistory.converter

import com.tangem.common.ui.account.AccountTitleUM
import com.tangem.common.ui.account.getResId
import com.tangem.common.ui.account.getUiColor
import com.tangem.core.ui.components.transactions.state.TransactionItemUM.ContentSubtitle
import com.tangem.core.ui.extensions.TextReference
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.account.CryptoPortfolioIcon
import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.core.ui.R as CoreUiR

internal val Account.Money.ownerName: TextReference
    get() = AccountTitleUM.Account.moneyAccount(currency).name

internal val Account.Money.ownerAvatar: ContentSubtitle.PortfolioAvatar
    get() = when (currency) {
        MoneyAccountCurrency.USD -> ContentSubtitle.PortfolioAvatar.Resource(
            resId = CryptoPortfolioIcon.Icon.Safe.getResId(),
            color = CryptoPortfolioIcon.Color.VitalGreen.getUiColor(),
        )
        MoneyAccountCurrency.EUR -> ContentSubtitle.PortfolioAvatar.Image(resId = CoreUiR.drawable.img_flag_eu_40)
    }