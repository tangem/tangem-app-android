package com.tangem.common.ui.account

import androidx.compose.runtime.Immutable
import com.tangem.domain.models.account.CryptoPortfolioIcon.Color
import com.tangem.domain.models.account.CryptoPortfolioIcon.Icon
import com.tangem.domain.models.account.MoneyAccountCurrency

@Immutable
sealed class AccountIconUM {
    data class CryptoPortfolio(val value: Icon, val color: Color) : AccountIconUM()

    data object Payment : AccountIconUM()

    data class Money(val currency: MoneyAccountCurrency) : AccountIconUM()

    data object Prediction : AccountIconUM()

    data object Collectibles : AccountIconUM()
}