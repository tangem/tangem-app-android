package com.tangem.features.tangempay.withdraw.pending.state

import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.orMaskWithStars
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.format.bigdecimal.getJavaCurrencyByCode
import com.tangem.domain.moneyaccount.analytics.MoneyAccountAnalyticsEvents.PendingWithdrawalStatus
import com.tangem.domain.tangempay.model.bankofframp.MoonpayWithdrawDraft
import com.tangem.features.tangempay.details.impl.R
import com.tangem.features.tangempay.withdraw.bank.amount.state.formatFiat
import com.tangem.features.tangempay.withdraw.bank.model.truncatedToCents
import com.tangem.features.tangempay.withdraw.pending.model.PendingWithdrawal
import com.tangem.features.tangempay.withdraw.pending.state.PendingWithdrawalBannerUM.Tone
import com.tangem.utils.StringsSigns
import kotlinx.collections.immutable.toImmutableList

internal class TangemPayPendingWithdrawalsUMFactory(private val onDetailsClick: (orderId: String) -> Unit) {

    fun create(
        withdrawals: List<PendingWithdrawal>,
        recipientNames: Map<String, String>,
        isBalanceHidden: Boolean,
    ): TangemPayPendingWithdrawalsUM = TangemPayPendingWithdrawalsUM(
        banners = withdrawals
            .map { it.toBannerUM(recipientNames = recipientNames, isBalanceHidden = isBalanceHidden) }
            .toImmutableList(),
        onDetailsClick = onDetailsClick,
    )

    private fun PendingWithdrawal.toBannerUM(
        recipientNames: Map<String, String>,
        isBalanceHidden: Boolean,
    ): PendingWithdrawalBannerUM {
        val isRecipientCheck = status == PendingWithdrawalStatus.CHECKING
        return PendingWithdrawalBannerUM(
            orderId = orderId,
            tone = status.tone(),
            title = resourceReference(status.titleRes()),
            recipient = recipientName(recipientNames)?.let { name ->
                resourceReference(R.string.tangempay_withdraw_bank_order_recipient, wrappedList(name))
            },
            amount = draft?.takeIf { isRecipientCheck }?.chargedAmount()?.orMaskWithStars(isBalanceHidden),
            isRecipientCheck = isRecipientCheck,
        )
    }

    private fun PendingWithdrawal.recipientName(recipientNames: Map<String, String>): String? =
        (draft?.recipientName ?: bankAccountId?.let(recipientNames::get))?.takeIf(String::isNotBlank)

    private fun MoonpayWithdrawDraft.chargedAmount(): TextReference {
        val charged = (amount + railFee + networkFee).truncatedToCents()
        return stringReference(StringsSigns.MINUS + charged.formatFiat(getJavaCurrencyByCode(currency)))
    }

    private fun PendingWithdrawalStatus.tone(): Tone = when (this) {
        PendingWithdrawalStatus.CHECKING,
        PendingWithdrawalStatus.IN_PROGRESS,
        -> Tone.Info
        PendingWithdrawalStatus.READY -> Tone.Success
        PendingWithdrawalStatus.REJECTED -> Tone.Warning
    }

    private fun PendingWithdrawalStatus.titleRes(): Int = when (this) {
        PendingWithdrawalStatus.CHECKING -> R.string.tangempay_withdraw_bank_order_checking_title
        PendingWithdrawalStatus.READY -> R.string.tangempay_withdraw_bank_confirm_title
        PendingWithdrawalStatus.IN_PROGRESS -> R.string.tangempay_card_details_withdraw_in_progress_title
        PendingWithdrawalStatus.REJECTED -> R.string.tangempay_withdraw_bank_order_rejected_title
    }
}