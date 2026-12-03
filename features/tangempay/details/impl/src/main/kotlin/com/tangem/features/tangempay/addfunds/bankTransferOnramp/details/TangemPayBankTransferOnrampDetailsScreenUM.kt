package com.tangem.features.tangempay.addfunds.bankTransferOnramp.details

import androidx.compose.runtime.Immutable
import com.tangem.core.ui.ds2.tabnavigation.TangemTabItemUM
import com.tangem.core.ui.extensions.TextReference
import com.tangem.features.tangempay.addfunds.bankTransferOnramp.fees.TangemPayOnrampFeesUM
import kotlinx.collections.immutable.ImmutableList

@Immutable
internal data class TangemPayBankTransferOnrampDetailsScreenUM(
    val status: Status,
    val tabs: ImmutableList<TangemTabItemUM>,
    val requisites: ImmutableList<RequisiteUM>,
    val requisitesNotes: ImmutableList<TextReference>,
    val fees: TangemPayOnrampFeesUM,
    val isSwiftWarningShown: Boolean,
    val minimumDeposit: TextReference?,
    val dailyDepositLimit: DailyDepositLimitUM?,
    val limitNotice: TextReference?,
    val disclaimer: TextReference?,
    val onShareClick: () -> Unit,
    val onCloseClick: () -> Unit,
) {

    @Immutable
    sealed interface Status {
        data object Loading : Status
        data object Loaded : Status
        data class Error(val onRetryClick: () -> Unit) : Status
    }

    @Immutable
    data class RequisiteUM(
        val key: String,
        val title: TextReference,
        val value: String,
        val copyValue: String,
        val onCopyClick: () -> Unit,
    )

    @Immutable
    data class DailyDepositLimitUM(
        val value: TextReference,
        val hint: TextReference?,
    )
}