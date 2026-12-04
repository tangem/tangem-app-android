package com.tangem.features.earn.vault.impl.session

import com.tangem.core.res.R
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.domain.earn.vault.models.EarnVaultMode
import com.tangem.features.earn.product.api.product.EarnRow
import com.tangem.features.earn.product.api.product.EarnValue
import com.tangem.features.earn.vault.impl.product.VaultTexts

/** The fee is left out: it has its own block on the confirmation */
internal data class VaultWithdrawRows(val rows: List<EarnRow>, val period: TextReference, val notice: TextReference?)

/** A queued market without a published period reads as instant, the same as its details row */
internal fun vaultWithdrawRows(mode: EarnVaultMode, withdrawalHours: Int, expectedAmount: String): VaultWithdrawRows {
    val period: TextReference
    val notice: TextReference?
    when {
        mode == EarnVaultMode.INSTANT -> {
            period = resourceReference(R.string.earn_product_details_usually_instant)
            notice = VaultTexts.withdrawalInstantSubtitle(expectedAmount)
        }
        withdrawalHours <= 0 -> {
            period = resourceReference(R.string.earn_product_details_usually_instant)
            notice = null
        }
        else -> {
            period = VaultTexts.withdrawalQueuedPeriod(withdrawalHours)
            notice = VaultTexts.withdrawalQueuedSubtitle(withdrawalHours)
        }
    }
    val rows = listOf(
        EarnRow(label = resourceReference(R.string.earn_withdrawal_result_period), value = EarnValue.Text(period)),
    )
    return VaultWithdrawRows(rows = rows, period = period, notice = notice)
}