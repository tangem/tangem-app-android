package com.tangem.features.collectibles.impl.activitylog.ui.preview

import androidx.compose.ui.graphics.vector.ImageVector
import com.tangem.core.res.R
import com.tangem.core.ui.ds2.avatar.TangemAvatar
import com.tangem.core.ui.ds2.transactionrow.TangemTransactionRow
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_arrow_down_20
import com.tangem.core.ui.res.generated.icons.ic_arrow_up_20
import com.tangem.core.ui.res.generated.icons.ic_cards_star_20
import com.tangem.features.collectibles.impl.activitylog.ui.state.CollectiblesActivityLogUM
import com.tangem.features.collectibles.impl.activitylog.ui.state.CollectiblesActivityLogUM.ActivityItemUM
import com.tangem.features.collectibles.impl.activitylog.ui.state.CollectiblesActivityLogUM.ContentUM
import com.tangem.features.collectibles.impl.activitylog.ui.state.CollectiblesActivityLogUM.NextPageUM
import kotlinx.collections.immutable.persistentListOf

internal object CollectiblesActivityLogPreviewData {

    private const val ADDRESS = "5QwXk9vJ3yHbZr7NmT2pLcE8dFgA4sU6hR1oWiBn32b8"
    private const val CARD = "2024 Series Ore #200"

    val content = CollectiblesActivityLogUM(
        content = ContentUM.Content(
            items = persistentListOf(
                ActivityItemUM.DayHeader(key = "day:today", title = resourceReference(R.string.common_today)),
                addressEvent(id = "add_funds", isIncoming = true, amount = "+$500.00"),
                addressEvent(id = "withdrawal", isIncoming = false, amount = "–$250.00"),
                textEvent(
                    id = "refunded",
                    icon = Icons.ic_arrow_down_20,
                    title = resourceReference(R.string.collectibles_activity_log_refunded_pack),
                    subtitle = resourceReference(R.string.collectibles_activity_log_refund_subtitle),
                    amount = "+$50.00",
                ),
                textEvent(
                    id = "received_nft",
                    icon = Icons.ic_cards_star_20,
                    title = resourceReference(R.string.collectibles_activity_log_received_nft),
                    subtitle = stringReference("2000 #236 Tom Brady"),
                    amount = null,
                ),
                ActivityItemUM.Gap(key = "gap:2026-09-23"),
                ActivityItemUM.DayHeader(key = "day:2026-09-23", title = stringReference("September 23")),
                textEvent(
                    id = "purchase",
                    icon = Icons.ic_arrow_up_20,
                    title = resourceReference(R.string.collectibles_activity_log_purchase_pack),
                    subtitle = stringReference("Pokemon 150"),
                    amount = "-$52.00",
                ),
                textEvent(
                    id = "instant_buyback",
                    icon = Icons.ic_arrow_down_20,
                    title = resourceReference(R.string.collectibles_machine_detail_instant_buyback),
                    subtitle = stringReference(CARD),
                    amount = "+$23.52",
                ),
                textEvent(
                    id = "manual_buyback",
                    icon = Icons.ic_arrow_down_20,
                    title = resourceReference(R.string.collectibles_activity_log_manual_buyback),
                    subtitle = stringReference(CARD),
                    amount = "+$23.52",
                ),
            ),
            nextPage = NextPageUM.Idle,
        ),
        isBalanceHidden = false,
        isRefreshing = false,
        onRefresh = {},
        onLoadMore = {},
        onCloseClick = {},
    )

    val balanceHidden = content.copy(isBalanceHidden = true)

    val nextPageLoading = content.copy(
        content = (content.content as ContentUM.Content).copy(nextPage = NextPageUM.Loading),
    )

    val nextPageError = content.copy(
        content = (content.content as ContentUM.Content).copy(nextPage = NextPageUM.Error(onRetryClick = {})),
    )

    val loading = content.copy(content = ContentUM.Loading)

    val error = content.copy(content = ContentUM.Error(onReloadClick = {}))

    val empty = content.copy(content = ContentUM.Empty)

    private fun addressEvent(id: String, isIncoming: Boolean, amount: String) = ActivityItemUM.Event(
        row = TangemTransactionRow.State.Content(
            id = id,
            icon = if (isIncoming) Icons.ic_arrow_down_20 else Icons.ic_arrow_up_20,
            title = resourceReference(if (isIncoming) R.string.common_add_funds else R.string.common_withdrawal),
            status = TangemTransactionRow.Status.Finished,
            subtitle = TangemTransactionRow.Subtitle.Entity(
                template = resourceReference(
                    id = if (isIncoming) {
                        R.string.transaction_history_from_inline_address
                    } else {
                        R.string.transaction_history_to_inline_address
                    },
                    formatArgs = wrappedList(ADDRESS),
                ),
                avatar = TangemAvatar.UiState.Address(address = ADDRESS),
                address = ADDRESS,
            ),
            amount = stringReference(amount),
            onClick = {},
        ),
    )

    private fun textEvent(
        id: String,
        icon: ImageVector,
        title: TextReference,
        subtitle: TextReference,
        amount: String?,
    ) = ActivityItemUM.Event(
        row = TangemTransactionRow.State.Content(
            id = id,
            icon = icon,
            title = title,
            status = TangemTransactionRow.Status.Finished,
            subtitle = TangemTransactionRow.Subtitle.Text(label = subtitle),
            amount = amount?.let(::stringReference),
            onClick = {},
        ),
    )
}