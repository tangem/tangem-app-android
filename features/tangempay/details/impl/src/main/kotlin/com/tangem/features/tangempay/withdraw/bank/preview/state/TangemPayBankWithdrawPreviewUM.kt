package com.tangem.features.tangempay.withdraw.bank.preview.state

import androidx.compose.runtime.Immutable
import com.tangem.core.ui.components.currency.icon.CurrencyIconState
import com.tangem.core.ui.ds2.statusscreen.TangemStatusIcon
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.domain.tangempay.model.bankofframp.BankRail
import com.tangem.features.tangempay.details.impl.R
import com.tangem.features.tangempay.withdraw.bank.model.BankWithdrawFromUM
import com.tangem.features.tangempay.withdraw.bank.model.BankWithdrawHeaderUM
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

@Immutable
internal sealed interface TangemPayBankWithdrawPreviewUM {

    val onBackClick: () -> Unit

    /** [transfer] is null when the draft has no amount-step data (e.g. after a process-death restore). */
    @Immutable
    data class Summary(
        val header: BankWithdrawHeaderUM,
        val transfer: TransferUM?,
        val recipientCards: ImmutableList<RecipientCardUM>,
        val isSending: Boolean,
        val isSendEnabled: Boolean,
        val sendText: TextReference,
        /** Whether Send announces the card tap that a cold wallet needs to sign the transfer. */
        val isColdWallet: Boolean,
        override val onBackClick: () -> Unit,
        val onCloseClick: () -> Unit,
        val onSendClick: () -> Unit,
        val deleteOrder: CancelTransferUM? = null,
    ) : TangemPayBankWithdrawPreviewUM

    @Immutable
    data class RecipientCheck(
        val rows: ImmutableList<DetailRowUM>,
        val cancelTransfer: CancelTransferUM,
        val onCheckLaterClick: () -> Unit,
    ) : TangemPayBankWithdrawPreviewUM {

        override val onBackClick: () -> Unit get() = onCheckLaterClick
    }

    /**
     * Full-screen result of a failed create-order call; [onRetryClick] is null when retrying cannot help. A failure
     * that leaves a transfer behind offers [cancelTransfer], and the screen then closes from the top bar.
     */
    @Immutable
    data class Failed(
        val title: TextReference,
        val description: TextReference,
        val icon: TangemStatusIcon.Kind,
        val onCloseClick: () -> Unit,
        val onRetryClick: (() -> Unit)?,
        val retryText: TextReference = resourceReference(R.string.common_retry),
        val rows: ImmutableList<DetailRowUM> = persistentListOf(),
        val cancelTransfer: CancelTransferUM? = null,
    ) : TangemPayBankWithdrawPreviewUM {

        override val onBackClick: () -> Unit get() = onCloseClick
    }

    @Immutable
    data class CancelTransferUM(
        val isInProgress: Boolean,
        val onClick: () -> Unit,
    )

    @Immutable
    data class TransferUM(
        val amount: AmountCardUM,
        val route: RouteUM,
        val conversion: ConversionUM?,
        val exchangeRate: String?,
        val fees: FeesUM?,
        val sendingSummary: TextReference,
    )

    @Immutable
    data class ConversionUM(
        val rate: String?,
        val recipientGets: String?,
        val rateLock: RateLockUM,
    )

    @Immutable
    data class FeesUM(
        val rows: ImmutableList<FeeRowUM>,
        val total: String?,
        val poweredBy: PoweredByUM? = null,
    )

    @Immutable
    data class PoweredByUM(
        val provider: String,
        val onClick: () -> Unit,
    )

    /** [Hidden] when the device clock cannot be trusted to time the lock, so the quote shows without a countdown. */
    @Immutable
    sealed interface RateLockUM {

        data object Loading : RateLockUM

        data object Hidden : RateLockUM

        data class Countdown(val text: TextReference) : RateLockUM
    }

    @Immutable
    data class FeeRowUM(
        val label: TextReference,
        val value: String?,
    )

    /**
     * [onClick] is null while sending; otherwise always present — unlike the recipient, the amount can be
     * corrected regardless of whether the recipient is saved or new.
     */
    @Immutable
    data class AmountCardUM(
        val from: BankWithdrawFromUM,
        val balance: String?,
        val amount: String,
        val icon: CurrencyIconState,
        val symbol: String,
        val onClick: (() -> Unit)?,
    )

    /**
     * [onClick] reopens the step the rail is picked on; null while sending, once the recipient fixes the rail, and for
     * the EUR account, which pays over SEPA only.
     */
    @Immutable
    data class RouteUM(
        val rail: BankRail,
        val title: TextReference,
        val eta: TextReference,
        val fee: String?,
        val onClick: (() -> Unit)? = null,
    )

    @Immutable
    /** [value] is null while it still loads, and the row shows a shimmer in its place. */
    data class DetailRowUM(
        val label: TextReference,
        val value: String?,
    )

    /** One rounded card of the recipient summary; [onClick] is null when the recipient cannot be edited here. */
    @Immutable
    data class RecipientCardUM(
        val rows: ImmutableList<DetailRowUM>,
        val onClick: (() -> Unit)?,
    )
}