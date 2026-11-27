package com.tangem.features.collectibles.impl.activitylog.ui.state

import androidx.compose.runtime.Immutable
import com.tangem.core.ui.ds2.transactionrow.TangemTransactionRow
import com.tangem.core.ui.extensions.TextReference
import kotlinx.collections.immutable.ImmutableList

internal data class CollectiblesActivityLogUM(
    val content: ContentUM,
    val isBalanceHidden: Boolean,
    val onCloseClick: () -> Unit,
) {

    @Immutable
    sealed interface ContentUM {

        data object Loading : ContentUM

        data class Content(val items: ImmutableList<ActivityItemUM>) : ContentUM

        data class Error(val onReloadClick: () -> Unit) : ContentUM
    }

    @Immutable
    sealed interface ActivityItemUM {

        val key: String

        data class DayHeader(override val key: String, val title: TextReference) : ActivityItemUM

        /** The space above every day but the first. */
        data class Gap(override val key: String) : ActivityItemUM

        data class Event(val row: TangemTransactionRow.State) : ActivityItemUM {
            override val key: String get() = row.id
        }
    }
}