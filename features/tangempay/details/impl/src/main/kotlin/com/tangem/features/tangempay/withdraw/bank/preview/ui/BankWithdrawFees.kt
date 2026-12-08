package com.tangem.features.tangempay.withdraw.bank.preview.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastForEach
import com.tangem.core.ui.ds2.row.TangemRow
import com.tangem.core.ui.ds2.row.TangemRowContentLead
import com.tangem.core.ui.ds2.row.TangemRowText
import com.tangem.core.ui.ds2.row.TangemRowTextRole
import com.tangem.core.ui.ds2.row.TangemRowVerticalAlignment
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resolveReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringResourceSafe
import com.tangem.core.ui.res.TangemTheme
import com.tangem.features.tangempay.addfunds.LegalLink
import com.tangem.features.tangempay.addfunds.TangemPayLegalLinksText
import com.tangem.features.tangempay.details.impl.R
import com.tangem.features.tangempay.withdraw.bank.preview.state.TangemPayBankWithdrawPreviewUM
import com.tangem.features.tangempay.withdraw.bank.ui.BankWithdrawValueShimmer

@Composable
internal fun BankWithdrawFees(fees: TangemPayBankWithdrawPreviewUM.FeesUM) {
    BankWithdrawSectionTitle(text = resourceReference(R.string.money_account_send_fees_title))
    Column(modifier = Modifier.fillMaxWidth()) {
        fees.rows.fastForEach { fee -> FeeRow(label = fee.label, value = fee.value, divider = true) }
        FeeRow(
            label = resourceReference(R.string.money_account_send_fees_total),
            value = fees.total,
            divider = false,
        )
        fees.poweredBy?.let { poweredBy -> PoweredBy(poweredBy) }
    }
}

@Composable
internal fun BankWithdrawExchangeRate(rate: String) {
    FeeRow(
        label = resourceReference(R.string.tangempay_bank_transfer_details_exchange_rate),
        value = rate,
        divider = false,
    )
}

@Composable
private fun PoweredBy(poweredBy: TangemPayBankWithdrawPreviewUM.PoweredByUM) {
    TangemPayLegalLinksText(
        fullText = stringResourceSafe(R.string.money_account_powered_by, poweredBy.provider),
        links = listOf(LegalLink(title = poweredBy.provider, onClick = poweredBy.onClick)),
        modifier = Modifier.padding(vertical = 8.dp),
    )
}

@Composable
private fun FeeRow(label: TextReference, value: String?, divider: Boolean) {
    TangemRow(
        contentLead = TangemRowContentLead.Start,
        verticalAlignment = TangemRowVerticalAlignment.Center,
        divider = divider,
        titleSlot = {
            Text(
                text = label.resolveReference(),
                style = TangemTheme.typography3.body.medium,
                color = TangemTheme.colors3.text.secondary,
            )
        },
        valueSlot = {
            if (value == null) {
                BankWithdrawValueShimmer(modifier = Modifier.padding(vertical = 2.dp))
            } else {
                TangemRowText(text = value, role = TangemRowTextRole.Value)
            }
        },
    )
}