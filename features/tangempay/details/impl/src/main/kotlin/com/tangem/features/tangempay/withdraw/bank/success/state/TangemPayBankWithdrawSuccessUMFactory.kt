package com.tangem.features.tangempay.withdraw.bank.success.state

import androidx.annotation.StringRes
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.utils.DateTimeFormatters
import com.tangem.domain.tangempay.model.bankofframp.BankRail
import com.tangem.features.tangempay.details.impl.R
import com.tangem.features.tangempay.withdraw.bank.BankWithdrawSourceAccount
import com.tangem.features.tangempay.withdraw.bank.amount.state.formatFiat
import com.tangem.features.tangempay.withdraw.bank.form.model.shownAccountNumber
import com.tangem.features.tangempay.withdraw.bank.model.BankWithdrawDraft
import com.tangem.features.tangempay.withdraw.bank.model.isNetworkFeeCharged
import com.tangem.features.tangempay.withdraw.bank.model.recipientDetails
import com.tangem.features.tangempay.withdraw.bank.model.scheduledCharge
import com.tangem.features.tangempay.withdraw.bank.success.state.TangemPayBankWithdrawSuccessUM.RowUM
import com.tangem.features.tangempay.withdraw.toFullName
import kotlinx.collections.immutable.toImmutableList
import org.joda.time.DateTime
import java.util.Currency

internal object TangemPayBankWithdrawSuccessUMFactory {

    /** [shownAt] is when the transfer was handed over: the order result carries no date of its own. */
    fun create(
        draft: BankWithdrawDraft,
        sourceAccount: BankWithdrawSourceAccount,
        shownAt: Long,
        onCloseClick: () -> Unit,
    ): TangemPayBankWithdrawSuccessUM {
        val details = draft.recipientDetails()
        val amount = draft.sentAmount(isFeeIncluded = sourceAccount.isNetworkFeeCharged)
        val rail = details?.rail
        val isSpei = rail == BankRail.SPEI
        return TangemPayBankWithdrawSuccessUM(
            title = if (amount == null) {
                resourceReference(R.string.common_sending)
            } else {
                resourceReference(R.string.tangempay_withdraw_bank_success_title, wrappedList(amount))
            },
            subtitle = stringReference(
                DateTimeFormatters.formatDate(DateTime(shownAt), DateTimeFormatters.dateTimeMMMdYYYY),
            ),
            rows = listOfNotNull(
                row(R.string.send_recipient, details?.beneficiary?.toFullName()),
                row(R.string.tangempay_withdraw_bank_field_bank_name, details?.bankName?.takeIf { !isSpei }),
                row(accountNumberLabelRes(rail), details?.shownAccountNumber),
            ).toImmutableList(),
            onCloseClick = onCloseClick,
        )
    }

    @StringRes
    private fun accountNumberLabelRes(rail: BankRail?): Int = when (rail) {
        BankRail.SPEI -> R.string.virtual_account_requisites_clabe
        BankRail.SEPA -> R.string.virtual_account_requisites_iban
        BankRail.ACH,
        BankRail.WIRE,
        null,
        -> R.string.tangempay_withdraw_bank_field_account_number
    }

    private fun row(@StringRes labelRes: Int, value: String?): RowUM? = value
        ?.trim()
        ?.takeIf(String::isNotEmpty)
        ?.let { RowUM(label = resourceReference(labelRes), value = it) }

    private fun BankWithdrawDraft.sentAmount(isFeeIncluded: Boolean): String? {
        val amount = amount ?: return null
        val destination = destination ?: return null
        val currency = runCatching { Currency.getInstance(destination.fee.currency) }.getOrNull() ?: return null
        val sent = if (isFeeIncluded) {
            (transfer?.sourceAmount ?: scheduledCharge()?.sourceAmount ?: return null) + networkFee
        } else {
            amount
        }
        return sent.formatFiat(currency)
    }
}