package com.tangem.features.moneyaccount.details

import androidx.compose.runtime.Immutable
import com.tangem.core.ui.components.containers.pullToRefresh.PullToRefreshConfig
import com.tangem.core.ui.ds2.image.TangemIconUM
import com.tangem.core.ui.ds2.messagebanner.TangemMessageBanner
import com.tangem.core.ui.extensions.TextReference
import com.tangem.domain.models.currency.CryptoCurrency
import kotlinx.collections.immutable.ImmutableList

@Immutable
internal data class MoneyAccountDetailsUM(
    val title: TextReference,
    val subtitle: TextReference,
    val balance: MoneyAccountBalanceBlockState,
    val isBalanceHidden: Boolean,
    val isBalanceUnavailable: Boolean,
    val messageBanner: TangemMessageBanner.State?,
    val kycAdditionalInfoBanner: TangemMessageBanner.State?,
    val menuItems: ImmutableList<MoneyAccountMenuItemUM>,
    val onMenuClick: () -> Unit,
    val onBackClick: () -> Unit,
    val onAddFundsClick: () -> Unit,
    val onSendClick: () -> Unit,
    val isAddFundsEnabled: Boolean,
    val isSendEnabled: Boolean,
    val txHistoryCurrency: CryptoCurrency.Token?,
    val yieldSupplyCurrency: CryptoCurrency.Token?,
    val pendingWithdrawalsProductInstanceId: String?,
    val pullToRefreshConfig: PullToRefreshConfig,
    val onTxHistoryReloadClick: () -> Unit,
)

@Immutable
internal data class MoneyAccountMenuItemUM(
    val title: TextReference,
    val icon: TangemIconUM,
    val onClick: () -> Unit,
)

@Immutable
internal sealed class MoneyAccountBalanceBlockState {

    data object Loading : MoneyAccountBalanceBlockState()

    data class Content(
        val fiatBalance: TextReference,
        val isBalanceFlickering: Boolean,
    ) : MoneyAccountBalanceBlockState()

    data object Unavailable : MoneyAccountBalanceBlockState()
}