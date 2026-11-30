package com.tangem.features.collectibles.impl.activitylog.ui.state

import androidx.compose.runtime.Immutable
import com.tangem.core.ui.ds2.transactionrow.TangemTransactionRow
import com.tangem.core.ui.extensions.TextReference
import kotlinx.collections.immutable.ImmutableList

/** @property isRefreshing the shown events are being loaded again, by a pull or on opening over the cache */
internal data class CollectiblesActivityLogUM(
    val content: ContentUM,
    val isBalanceHidden: Boolean,
    val isRefreshing: Boolean,
    val onRefresh: () -> Unit,
    val onLoadMore: () -> Unit,
    val onCloseClick: () -> Unit,
) {

    @Immutable
    sealed interface ContentUM {

        data object Loading : ContentUM

        /** @property nextPage footer of the list: the next page on its way, or the one that failed to load */
        data class Content(val items: ImmutableList<ActivityItemUM>, val nextPage: NextPageUM) : ContentUM

        /** The account has no operations yet. */
        data object Empty : ContentUM

        data class Error(val onReloadClick: () -> Unit) : ContentUM
    }

    @Immutable
    sealed interface NextPageUM {

        data object Idle : NextPageUM

        data object Loading : NextPageUM

        data class Error(val onRetryClick: () -> Unit) : NextPageUM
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