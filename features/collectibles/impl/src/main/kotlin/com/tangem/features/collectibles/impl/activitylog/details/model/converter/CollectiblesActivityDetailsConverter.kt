package com.tangem.features.collectibles.impl.activitylog.details.model.converter

import com.tangem.core.res.R
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_arrow_down_28
import com.tangem.core.ui.res.generated.icons.ic_arrow_up_28
import com.tangem.core.ui.res.generated.icons.ic_cards_star_28
import com.tangem.core.ui.utils.DateTimeFormatters
import com.tangem.core.ui.utils.formatAsDateTime
import com.tangem.core.ui.utils.toTimeFormat
import com.tangem.domain.collectibles.models.CollectibleActivityEvent
import com.tangem.features.collectibles.impl.activitylog.model.converter.title
import com.tangem.features.collectibles.impl.activitylog.details.ui.state.CollectiblesActivityDetailsUM
import com.tangem.features.collectibles.impl.activitylog.details.ui.state.CollectiblesActivityDetailsUM.RowUM
import com.tangem.features.collectibles.impl.activitylog.details.ui.state.CollectiblesActivityDetailsUM.StatusUM
import com.tangem.features.collectibles.impl.common.formatter.formatUsd
import com.tangem.features.collectibles.impl.common.formatter.formatUsdc
import com.tangem.features.collectibles.impl.common.formatter.toBriefAddress
import com.tangem.utils.StringsSigns
import kotlinx.collections.immutable.toImmutableList
import java.math.BigDecimal
import java.time.Instant

@Suppress("LongParameterList")
internal class CollectiblesActivityDetailsConverter(
    private val onCopyAddress: (address: String) -> Unit,
    private val onCopyTxId: (txId: String) -> Unit,
    private val onExploreClick: (event: CollectibleActivityEvent) -> Unit,
    private val onGetAssistanceClick: (event: CollectibleActivityEvent) -> Unit,
    private val formatDateTime: (Instant) -> String = ::formatHeaderDateTime,
) {

    fun convert(event: CollectibleActivityEvent, isBalanceHidden: Boolean): CollectiblesActivityDetailsUM {
        val amount = event.signedAmount()
        return CollectiblesActivityDetailsUM(
            title = event.title,
            dateTime = stringReference(formatDateTime(event.occurredAt)),
            icon = when {
                event is CollectibleActivityEvent.NftReceived -> Icons.ic_cards_star_28
                amount != null && amount.signum() < 0 -> Icons.ic_arrow_up_28
                else -> Icons.ic_arrow_down_28
            },
            headline = when (event) {
                is CollectibleActivityEvent.NftReceived -> stringReference(event.card.title)
                else -> signed(amount = amount, value = amount?.abs().formatUsd(isDecimalsOptional = false))
            },
            description = amount?.let { signed(amount = it, value = it.abs().formatUsdc()) },
            status = if (event is CollectibleActivityEvent.PackRefunded) StatusUM.Refunded else StatusUM.Completed,
            rows = (detailRows(event) + txIdRow(event)).toImmutableList(),
            isBalanceHidden = isBalanceHidden,
            onGetAssistanceClick = { onGetAssistanceClick(event) },
        )
    }

    /** Positive for money in, negative for money out, `null` for a received NFT. */
    private fun CollectibleActivityEvent.signedAmount(): BigDecimal? = when (this) {
        is CollectibleActivityEvent.FundsAdded -> amount
        is CollectibleActivityEvent.Withdrawn -> amount.negate()
        is CollectibleActivityEvent.PackPurchased -> amount.negate()
        is CollectibleActivityEvent.PackRefunded -> amount
        is CollectibleActivityEvent.InstantBuyback -> amount
        is CollectibleActivityEvent.ManualBuyback -> amount
        is CollectibleActivityEvent.NftReceived -> null
    }

    private fun signed(amount: BigDecimal?, value: String): TextReference {
        val sign = if (amount != null && amount.signum() < 0) StringsSigns.MINUS_SIGN else StringsSigns.PLUS
        return stringReference(sign + value)
    }

    private fun detailRows(event: CollectibleActivityEvent): List<RowUM> = when (event) {
        is CollectibleActivityEvent.FundsAdded -> listOf(addressRow(R.string.common_from, event.fromAddress))
        is CollectibleActivityEvent.Withdrawn -> listOf(addressRow(R.string.common_to, event.toAddress))
        is CollectibleActivityEvent.PackPurchased -> listOf(machineRow(event.machineName))
        is CollectibleActivityEvent.PackRefunded -> listOf(machineRow(event.machineName))
        is CollectibleActivityEvent.InstantBuyback -> listOf(cardRow(event.card))
        is CollectibleActivityEvent.ManualBuyback -> listOf(cardRow(event.card))
        is CollectibleActivityEvent.NftReceived -> listOfNotNull(
            event.insuredValue?.let { value ->
                RowUM(
                    title = resourceReference(R.string.collectibles_card_details_insured_value),
                    value = stringReference(value.formatUsd(isDecimalsOptional = false)),
                )
            },
        )
    }

    private fun addressRow(title: Int, address: String) = RowUM(
        title = resourceReference(title),
        value = stringReference(address.toBriefAddress()),
        onCopyClick = { onCopyAddress(address) },
    )

    private fun machineRow(machineName: String) = RowUM(
        title = resourceReference(R.string.collectibles_activity_log_machine),
        value = stringReference(machineName),
    )

    private fun cardRow(card: CollectibleActivityEvent.Card) = RowUM(
        title = resourceReference(R.string.collectibles_card_details_title),
        value = stringReference(card.title),
    )

    private fun txIdRow(event: CollectibleActivityEvent) = RowUM(
        title = resourceReference(R.string.common_transaction_id),
        value = stringReference(event.txHash.toBriefAddress()),
        onCopyClick = { onCopyTxId(event.txHash) },
        onExploreClick = { onExploreClick(event) },
    )
}

private fun formatHeaderDateTime(instant: Instant): String {
    val millis = instant.toEpochMilli()
    return "${millis.formatAsDateTime(DateTimeFormatters.dateMMMdYYYY)}, ${millis.toTimeFormat()}"
}