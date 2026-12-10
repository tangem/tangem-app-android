package com.tangem.features.onramp.success.entity.conterter

import com.tangem.common.ui.expressStatus.state.ExpressLinkUM
import com.tangem.common.ui.expressStatus.state.ExpressStatusItemState
import com.tangem.common.ui.expressStatus.state.ExpressStatusItemUM
import com.tangem.common.ui.expressStatus.state.ExpressStatusUM
import com.tangem.common.ui.expressStatus.toActiveStatusText
import com.tangem.common.ui.notifications.ExpressNotificationsUM
import com.tangem.common.ui.notifications.NotificationUM
import com.tangem.core.res.R
import com.tangem.core.ui.ds2.statusscreen.TangemStatusScreen
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.format.bigdecimal.crypto
import com.tangem.core.ui.format.bigdecimal.fiat
import com.tangem.core.ui.format.bigdecimal.format
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.onramp.model.OnrampStatus
import com.tangem.domain.onramp.model.cache.OnrampTransaction
import com.tangem.features.onramp.success.entity.OnrampSuccessComponentUM
import com.tangem.utils.converter.Converter
import kotlinx.collections.immutable.persistentListOf
import org.joda.time.DateTime
import com.tangem.core.ui.R as CoreUiR

internal class SetOnrampSuccessContentConverter(
    private val cryptoCurrency: CryptoCurrency,
    private val transaction: OnrampTransaction,
    private val goToProviderClick: (String) -> Unit,
    private val onCopyClick: (String) -> Unit,
) : Converter<OnrampStatus, OnrampSuccessComponentUM> {
    // Not every provider reports its own transaction ID; the Express one is always there and support can trace it
    private val OnrampStatus.transactionId: String
        get() = externalTxId?.takeIf { it.isNotBlank() } ?: txId

    override fun convert(value: OnrampStatus): OnrampSuccessComponentUM {
        return OnrampSuccessComponentUM.Content(
            txId = value.txId,
            timestamp = DateTime.parse(value.createdAt).millis,
            currencyImageUrl = transaction.fromCurrency.image,
            fromAmount = stringReference(
                transaction.fromAmount.format {
                    fiat(
                        fiatCurrencyCode = transaction.fromCurrency.name,
                        fiatCurrencySymbol = transaction.fromCurrency.code,
                    )
                },
            ),
            toAmount = stringReference(
                transaction.toAmount.format {
                    crypto(cryptoCurrency)
                },
            ),
            providerName = stringReference(transaction.providerName),
            providerImageUrl = transaction.providerImageUrl,
            statusBlock = convertStatuses(
                status = value.status,
                externalTxId = value.transactionId,
            ),
            activeStatus = value.status,
            statusVariant = value.status.toScreenVariant(),
            statusTitle = value.status.toActiveStatusText(currencyName = cryptoCurrency.name),
            transactionId = value.transactionId,
            onTransactionIdClick = { onCopyClick(value.transactionId) },
            notification = getNotification(status = value.status, externalTxUrl = value.externalTxUrl),
        )
    }

    private fun OnrampStatus.Status.toScreenVariant(): TangemStatusScreen.Variant = when (this) {
        OnrampStatus.Status.Finished -> TangemStatusScreen.Variant.Success
        OnrampStatus.Status.Failed,
        OnrampStatus.Status.Expired,
        OnrampStatus.Status.Refunded,
        -> TangemStatusScreen.Variant.Error
        OnrampStatus.Status.Verifying,
        OnrampStatus.Status.RefundInProgress,
        OnrampStatus.Status.Paused,
        -> TangemStatusScreen.Variant.Warning
        else -> TangemStatusScreen.Variant.Info
    }

    private fun getNotification(status: OnrampStatus.Status, externalTxUrl: String?): NotificationUM? {
        return when (status) {
            OnrampStatus.Status.Verifying -> {
                ExpressNotificationsUM.NeedVerification(
                    onGoToProviderClick = onProviderClick(externalTxUrl),
                )
            }
            OnrampStatus.Status.Failed -> {
                ExpressNotificationsUM.FailedByProvider(
                    onGoToProviderClick = onProviderClick(externalTxUrl),
                )
            }
            else -> null
        }
    }

    private fun onProviderClick(externalTxUrl: String?) = if (externalTxUrl != null) {
        { goToProviderClick(externalTxUrl) }
    } else {
        null
    }

    private fun convertStatuses(status: OnrampStatus.Status, externalTxId: String?): ExpressStatusUM {
        val statuses = with(status) {
            persistentListOf(
                getAwaitingDepositItem(),
                getPaymentProcessingItem(),
                getBuyingItem(),
                getSendingItem(),
            )
        }

        return ExpressStatusUM(
            title = resourceReference(R.string.common_transaction_status),
            link = getStatusLink(externalTxId = externalTxId),
            statuses = statuses,
        )
    }

    private fun OnrampStatus.Status.getAwaitingDepositItem() = ExpressStatusItemUM(
        text = when {
            order < OnrampStatus.Status.WaitingForPayment.order -> {
                resourceReference(R.string.express_exchange_status_receiving)
            }
            this == OnrampStatus.Status.WaitingForPayment -> {
                resourceReference(R.string.express_exchange_status_receiving_active)
            }
            else -> {
                resourceReference(R.string.express_exchange_status_received)
            }
        },
        state = getStatusState(OnrampStatus.Status.WaitingForPayment),
    )

    private fun OnrampStatus.Status.getPaymentProcessingItem() = ExpressStatusItemUM(
        text = when {
            order < OnrampStatus.Status.PaymentProcessing.order -> {
                resourceReference(R.string.express_exchange_status_confirming)
            }
            this == OnrampStatus.Status.PaymentProcessing -> {
                resourceReference(R.string.express_exchange_status_confirming_active)
            }
            this == OnrampStatus.Status.Verifying -> {
                resourceReference(R.string.express_exchange_status_verifying)
            }
            this == OnrampStatus.Status.Failed -> {
                resourceReference(R.string.express_exchange_status_failed)
            }
            else -> resourceReference(R.string.express_exchange_status_confirmed)
        },
        state = when {
            order < OnrampStatus.Status.PaymentProcessing.order -> {
                ExpressStatusItemState.Default
            }
            this == OnrampStatus.Status.PaymentProcessing -> {
                ExpressStatusItemState.Active
            }
            this == OnrampStatus.Status.Verifying -> {
                ExpressStatusItemState.Warning
            }
            this == OnrampStatus.Status.Failed -> {
                ExpressStatusItemState.Error
            }
            else -> {
                ExpressStatusItemState.Done
            }
        },
    )

    private fun OnrampStatus.Status.getBuyingItem() = ExpressStatusItemUM(
        text = when {
            order < OnrampStatus.Status.Paid.order -> {
                resourceReference(R.string.express_status_buying, wrappedList(cryptoCurrency.name))
            }
            this == OnrampStatus.Status.Paid -> {
                resourceReference(R.string.express_status_buying_active, wrappedList(cryptoCurrency.name))
            }
            this == OnrampStatus.Status.RefundInProgress ||
                this == OnrampStatus.Status.Refunded -> {
                resourceReference(R.string.express_exchange_status_failed)
            }
            else -> {
                resourceReference(R.string.express_status_bought, wrappedList(cryptoCurrency.name))
            }
        },
        state = when {
            this == OnrampStatus.Status.RefundInProgress ||
                this == OnrampStatus.Status.Refunded -> ExpressStatusItemState.Error
            else -> getStatusState(OnrampStatus.Status.Paid)
        },
    )

    private fun OnrampStatus.Status.getSendingItem() = ExpressStatusItemUM(
        text = when {
            order < OnrampStatus.Status.Sending.order -> {
                resourceReference(R.string.express_exchange_status_sending, wrappedList(cryptoCurrency.name))
            }
            this == OnrampStatus.Status.Sending -> {
                resourceReference(
                    R.string.express_exchange_status_sending_active,
                    wrappedList(cryptoCurrency.name),
                )
            }
            this == OnrampStatus.Status.RefundInProgress -> {
                resourceReference(R.string.express_exchange_status_refunding)
            }
            this == OnrampStatus.Status.Refunded -> {
                resourceReference(R.string.express_exchange_status_refunded)
            }
            else -> {
                resourceReference(R.string.express_exchange_status_sent, wrappedList(cryptoCurrency.name))
            }
        },
        state = when {
            this == OnrampStatus.Status.RefundInProgress -> ExpressStatusItemState.Active
            this == OnrampStatus.Status.Refunded -> ExpressStatusItemState.Done
            else -> getStatusState(OnrampStatus.Status.Sending)
        },
    )

    private fun getStatusLink(externalTxId: String?): ExpressLinkUM {
        return if (externalTxId != null) {
            ExpressLinkUM.Content(
                icon = CoreUiR.drawable.ic_copy_24,
                text = resourceReference(R.string.express_transaction_id, wrappedList(externalTxId)),
                onClick = { onCopyClick(externalTxId) },
            )
        } else {
            ExpressLinkUM.Empty
        }
    }

    private fun OnrampStatus.Status.getStatusState(targetState: OnrampStatus.Status) = when {
        order < targetState.order -> ExpressStatusItemState.Default
        this == targetState -> ExpressStatusItemState.Active
        else -> ExpressStatusItemState.Done
    }
}