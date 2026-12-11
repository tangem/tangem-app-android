package com.tangem.features.tangempay.withdraw.pending.state

import androidx.compose.runtime.Immutable
import com.tangem.core.ui.extensions.TextReference
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

@Immutable
internal data class TangemPayPendingWithdrawalsUM(
    val banners: ImmutableList<PendingWithdrawalBannerUM> = persistentListOf(),
    val onDetailsClick: (orderId: String) -> Unit = {},
)

/** A banner of a recipient check shows a loader and the amount; any other has a Details button instead. */
@Immutable
internal data class PendingWithdrawalBannerUM(
    val orderId: String,
    val tone: Tone,
    val title: TextReference,
    val recipient: TextReference?,
    val amount: TextReference?,
    val isRecipientCheck: Boolean,
) {

    enum class Tone { Info, Success, Warning }
}