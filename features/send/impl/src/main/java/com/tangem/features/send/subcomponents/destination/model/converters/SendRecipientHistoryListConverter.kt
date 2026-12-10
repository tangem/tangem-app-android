package com.tangem.features.send.subcomponents.destination.model.converters

import com.tangem.core.res.R
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.format.bigdecimal.crypto
import com.tangem.core.ui.format.bigdecimal.format
import com.tangem.core.ui.utils.DateTimeFormatters
import com.tangem.core.ui.utils.toDateFormatWithTodayYesterday
import com.tangem.core.ui.utils.toTimeFormat
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.network.TxInfo
import com.tangem.features.send.subcomponents.destination.model.transformers.RECENT_DEFAULT_COUNT
import com.tangem.features.send.subcomponents.destination.model.transformers.RECENT_KEY_TAG
import com.tangem.features.send.subcomponents.destination.model.transformers.emptyListState
import com.tangem.features.send.api.subcomponents.destination.entity.DestinationRecipientListUM
import com.tangem.utils.converter.Converter
import com.tangem.utils.extensions.isZero
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toPersistentList
import com.tangem.core.ui.R as CoreUiR

internal class SendRecipientHistoryListConverter(
    private val cryptoCurrency: CryptoCurrency,
) : Converter<List<TxInfo>, ImmutableList<DestinationRecipientListUM>> {

    override fun convert(value: List<TxInfo>): ImmutableList<DestinationRecipientListUM> {
        return value.filterRecipients(cryptoCurrency).ifEmpty {
            emptyListState(RECENT_KEY_TAG, RECENT_DEFAULT_COUNT)
        }
    }

    private fun List<TxInfo>.filterRecipients(cryptoCurrency: CryptoCurrency) = this.filter { item ->
        val isTransfer = item.type == TxInfo.TransactionType.Transfer ||
            item.type is TxInfo.TransactionType.Joint.Transfer
        val isNotContract = item.interactionAddressType is TxInfo.InteractionAddressType.User
        val isSingleAddress = if (item.isOutgoing) {
            item.destinationType is TxInfo.DestinationType.Single
        } else {
            item.sourceType is TxInfo.SourceType.Single
        }
        val isNotZero = !item.amount.isZero()
        val isNotGaslessFeeRecipient = !item.isSentToGaslessFeeRecipient()
        isTransfer && isSingleAddress && isNotContract && item.isOutgoing && isNotZero && isNotGaslessFeeRecipient
    }
        .take(RECENT_LIST_SIZE)
        .mapIndexed { index, tx ->
            DestinationRecipientListUM(
                id = "${RECENT_KEY_TAG}$index",
                title = tx.extractAddress(),
                subtitle = stringReference(tx.getAmount(cryptoCurrency).trim()),
                timestamp = tx.extractTimestamp(),
                subtitleEndOffset = cryptoCurrency.symbol.length,
                subtitleIconRes = tx.extractIconRes(),
            )
        }.toPersistentList()

    private fun TxInfo.isSentToGaslessFeeRecipient(): Boolean {
        val destination = destinationType as? TxInfo.DestinationType.Single ?: return false
        return destination.addressType.address.lowercase() in GASLESS_FEE_RECIPIENTS_LOWERCASE
    }

    private fun TxInfo.extractAddress(): TextReference = if (isOutgoing) {
        when (val destination = destinationType) {
            is TxInfo.DestinationType.Multiple -> resourceReference(
                R.string.transaction_history_multiple_addresses,
            )
            is TxInfo.DestinationType.Single -> stringReference(destination.addressType.address)
        }
    } else {
        when (val source = sourceType) {
            is TxInfo.SourceType.Multiple -> resourceReference(R.string.transaction_history_multiple_addresses)
            is TxInfo.SourceType.Single -> stringReference(source.address)
        }
    }

    private fun TxInfo.extractIconRes() = if (isOutgoing) {
        CoreUiR.drawable.ic_arrow_up_24
    } else {
        CoreUiR.drawable.ic_arrow_down_24
    }

    private fun TxInfo.getAmount(cryptoCurrency: CryptoCurrency): String {
        return amount.format { crypto(cryptoCurrency) }
    }

    private fun TxInfo.extractTimestamp(): TextReference {
        val date = timestampInMillis.toDateFormatWithTodayYesterday(
            formatter = DateTimeFormatters.dateDDMMYYYY,
        )
        val time = timestampInMillis.toTimeFormat()
        return TextReference.Res(R.string.send_date_format, wrappedList(date, time))
    }

    companion object {
        private const val RECENT_LIST_SIZE = 10

        /**
         * Tron gasless compensation is a separate plain TRC20 transfer to our fee address, so it lands in the
         * history as an ordinary [TxInfo.TransactionType.Transfer]. Users picked it from Recents and sent funds
         * to it by mistake.
         */
        private val GASLESS_FEE_RECIPIENTS_LOWERCASE = setOf(
            "TSWsmaEDgWaE2VsP9tCBGh5GbBRbrdHSuZ",
        ).map(String::lowercase).toSet()
    }
}