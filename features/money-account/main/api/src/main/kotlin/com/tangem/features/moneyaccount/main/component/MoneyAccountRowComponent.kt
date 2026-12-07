package com.tangem.features.moneyaccount.main.component

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.ui.Modifier
import com.tangem.core.decompose.factory.ComponentFactory
import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.domain.models.wallet.UserWalletId

@Stable
interface MoneyAccountRowComponent {

    @Composable
    fun Row(userWalletId: UserWalletId, isBalanceHidden: Boolean, modifier: Modifier)

    @Composable
    fun GroupedRow(userWalletId: UserWalletId, isBalanceHidden: Boolean, modifier: Modifier)

    @Composable
    fun BottomSheet()

    data class Params(val currency: MoneyAccountCurrency, val callback: ModelCallback)

    interface ModelCallback {
        fun onMoneyAccountOpened(userWalletId: UserWalletId)
        fun onBottomSheetShown()
    }

    interface Factory : ComponentFactory<Params, MoneyAccountRowComponent>
}