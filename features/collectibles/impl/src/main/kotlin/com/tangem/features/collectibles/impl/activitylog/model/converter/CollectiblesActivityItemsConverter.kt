package com.tangem.features.collectibles.impl.activitylog.model.converter

import androidx.annotation.StringRes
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
import com.tangem.domain.collectibles.models.CollectibleActivityEvent
import com.tangem.features.collectibles.impl.activitylog.ui.state.CollectiblesActivityLogUM.ActivityItemUM
import com.tangem.features.collectibles.impl.common.formatter.CollectibleCardNameFormatter
import com.tangem.features.collectibles.impl.common.formatter.formatUsd
import com.tangem.features.collectibles.impl.common.time.CollectiblesClock
import com.tangem.utils.StringsSigns
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

internal class CollectiblesActivityItemsConverter(
    private val onEventClick: (CollectibleActivityEvent) -> Unit,
    private val clock: CollectiblesClock,
    private val dateFormatter: DateTimeFormatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG),
) {

    fun convert(events: List<CollectibleActivityEvent>): ImmutableList<ActivityItemUM> {
        val zone = ZoneId.systemDefault()
        val today = clock.now().atZone(zone).toLocalDate()
        return events
            .sortedByDescending(CollectibleActivityEvent::occurredAt)
            .groupBy { event -> event.occurredAt.atZone(zone).toLocalDate() }
            .entries
            .flatMapIndexed { index, (date, dayEvents) ->
                val gap = if (index > 0) listOf(ActivityItemUM.Gap(key = GAP_KEY_PREFIX + date)) else emptyList()
                gap + dayHeader(date = date, today = today) + dayEvents.map(::eventItem)
            }
            .toImmutableList()
    }

    private fun dayHeader(date: LocalDate, today: LocalDate) = ActivityItemUM.DayHeader(
        key = DAY_KEY_PREFIX + date,
        title = if (date == today) {
            resourceReference(R.string.common_today)
        } else {
            stringReference(dateFormatter.format(date))
        },
    )

    private fun eventItem(event: CollectibleActivityEvent) = ActivityItemUM.Event(
        row = when (event) {
            is CollectibleActivityEvent.FundsAdded -> row(
                event = event,
                icon = Icons.ic_arrow_down_20,
                title = resourceReference(R.string.common_add_funds),
                subtitle = addressSubtitle(R.string.transaction_history_from_inline_address, event.fromAddress),
                amount = incoming(event.amount),
            )
            is CollectibleActivityEvent.Withdrawn -> row(
                event = event,
                icon = Icons.ic_arrow_up_20,
                title = resourceReference(R.string.common_withdrawal),
                subtitle = addressSubtitle(R.string.transaction_history_to_inline_address, event.toAddress),
                amount = outgoing(event.amount),
            )
            is CollectibleActivityEvent.PackPurchased -> row(
                event = event,
                icon = Icons.ic_arrow_up_20,
                title = resourceReference(R.string.collectibles_activity_log_purchase_pack),
                subtitle = TangemTransactionRow.Subtitle.Text(label = stringReference(event.machineName)),
                amount = outgoing(event.amount),
            )
            is CollectibleActivityEvent.PackRefunded -> row(
                event = event,
                icon = Icons.ic_arrow_down_20,
                title = resourceReference(R.string.collectibles_activity_log_refunded_pack),
                subtitle = TangemTransactionRow.Subtitle.Text(
                    label = resourceReference(R.string.collectibles_activity_log_refund_subtitle),
                ),
                amount = incoming(event.amount),
            )
            is CollectibleActivityEvent.InstantBuyback -> row(
                event = event,
                icon = Icons.ic_arrow_down_20,
                title = resourceReference(R.string.collectibles_machine_detail_instant_buyback),
                subtitle = cardSubtitle(event.card),
                amount = incoming(event.amount),
            )
            is CollectibleActivityEvent.ManualBuyback -> row(
                event = event,
                icon = Icons.ic_arrow_down_20,
                title = resourceReference(R.string.collectibles_activity_log_manual_buyback),
                subtitle = cardSubtitle(event.card),
                amount = incoming(event.amount),
            )
            is CollectibleActivityEvent.NftReceived -> row(
                event = event,
                icon = Icons.ic_cards_star_20,
                title = resourceReference(R.string.collectibles_activity_log_received_nft),
                subtitle = cardSubtitle(event.card),
                amount = null,
            )
        },
    )

    private fun row(
        event: CollectibleActivityEvent,
        icon: ImageVector,
        title: TextReference,
        subtitle: TangemTransactionRow.Subtitle,
        amount: TextReference?,
    ) = TangemTransactionRow.State.Content(
        id = event.id,
        icon = icon,
        title = title,
        status = TangemTransactionRow.Status.Finished,
        subtitle = subtitle,
        amount = amount,
        onClick = { onEventClick(event) },
    )

    private fun addressSubtitle(@StringRes template: Int, address: String) = TangemTransactionRow.Subtitle.Entity(
        template = resourceReference(id = template, formatArgs = wrappedList(address)),
        avatar = TangemAvatar.UiState.Address(address = address),
        address = address,
    )

    private fun cardSubtitle(card: CollectibleActivityEvent.Card) = TangemTransactionRow.Subtitle.Text(
        label = stringReference(
            CollectibleCardNameFormatter.title(
                year = card.year,
                serialNumber = card.serialNumber,
                cardName = card.cardName,
            ),
        ),
    )

    private fun incoming(amount: BigDecimal) = stringReference(StringsSigns.PLUS + amount.formatUsd())

    private fun outgoing(amount: BigDecimal) = stringReference(StringsSigns.MINUS_SIGN + amount.formatUsd())

    private companion object {
        const val DAY_KEY_PREFIX = "day:"
        const val GAP_KEY_PREFIX = "gap:"
    }
}