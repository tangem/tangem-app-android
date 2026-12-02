package com.tangem.features.tangempay.component

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.ui.Modifier
import com.tangem.core.decompose.factory.ComponentFactory
import com.tangem.domain.models.wallet.UserWalletId

@Stable
interface TangemPayAccountsBlockComponent {

    fun LazyListScope.tangemPayAccountsBlock(userWalletId: UserWalletId, isBalanceHidden: Boolean, modifier: Modifier)

    @Composable
    fun BottomSheets()

    fun showVerificationStatus(userWalletId: UserWalletId)
    fun showVerificationRejected(userWalletId: UserWalletId, customerId: String)

    data class Params(val callback: ModelCallback)

    interface ModelCallback {
        fun onGroupExpanded()
        fun onPaymentAccountOpened(userWalletId: UserWalletId)
        fun onMoneyAccountOpened(userWalletId: UserWalletId)
        fun onBottomSheetShown()
    }

    interface Factory : ComponentFactory<Params, TangemPayAccountsBlockComponent>
}