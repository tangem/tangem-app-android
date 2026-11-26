package com.tangem.features.txhistory.model

import com.tangem.core.ui.extensions.resourceReference
import com.tangem.domain.txhistory.model.ExpressTx
import com.tangem.domain.txhistory.model.TxHistoryInfo
import com.tangem.features.txhistory.entity.TxHistoryDetailsUM
import com.tangem.features.txhistory.impl.R

internal fun TxHistoryDetailsUM.withSwapGetHelp(
    txInfo: TxHistoryInfo,
    isEnabled: Boolean,
    onClick: (ExpressTx.Swap) -> Unit,
): TxHistoryDetailsUM {
    if (!isEnabled || this !is TxHistoryDetailsUM.TwoAssets || txInfo !is ExpressTx.Swap) return this
    return copy(
        getHelpButton = TxHistoryDetailsUM.GetHelpButtonUM(
            text = resourceReference(R.string.tx_history_details_get_help_button),
            onClick = { onClick(txInfo) },
        ),
    )
}