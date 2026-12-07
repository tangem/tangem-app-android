package com.tangem.features.tangempay.withdraw.bank.ui

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.tangem.core.ui.ds2.row.TangemRow
import com.tangem.core.ui.ds2.row.TangemRowText
import com.tangem.core.ui.ds2.row.TangemRowTextRole
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resolveReference
import com.tangem.core.ui.res.TangemTheme

@Composable
internal fun BankWithdrawStatusRow(label: TextReference, value: String, divider: Boolean) {
    TangemRow(
        divider = divider,
        titleSlot = {
            Text(
                text = label.resolveReference(),
                style = TangemTheme.typography3.body.medium,
                color = TangemTheme.colors3.text.secondary,
            )
        },
        valueSlot = {
            TangemRowText(text = value, role = TangemRowTextRole.Value, maxLines = Int.MAX_VALUE)
        },
    )
}