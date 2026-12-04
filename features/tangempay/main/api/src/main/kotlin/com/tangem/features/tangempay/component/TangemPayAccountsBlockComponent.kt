package com.tangem.features.tangempay.component

import kotlinx.coroutines.flow.Flow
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

    data class Params(
        val callback: ModelCallback,
        val sellVerificationRequests: Flow<SellVerification>? = null,
    )

    sealed interface SellVerification {
        val userWalletId: UserWalletId

        data class Pending(override val userWalletId: UserWalletId) : SellVerification
        data class Rejected(override val userWalletId: UserWalletId, val customerId: String) : SellVerification
    }

    interface ModelCallback {
        fun onGroupExpanded()
        fun onPaymentAccountOpened(userWalletId: UserWalletId)
        fun onMoneyAccountOpened(userWalletId: UserWalletId)
        fun onBottomSheetShown()
    }

    interface Factory : ComponentFactory<Params, TangemPayAccountsBlockComponent>
}