package com.tangem.features.tokenreceive.helper.ui

import android.content.res.Configuration
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tangem.core.ui.ds2.row.TangemRow
import com.tangem.core.ui.ds2.row.TangemRowText
import com.tangem.core.ui.ds2.row.TangemRowTextRole
import com.tangem.core.ui.ds2.row.TangemRowVerticalAlignment
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.features.tokenreceive.helper.ReceiveHelperExchange

@Composable
internal fun ChooseExchangeContent(onExchangeClick: (ReceiveHelperExchange) -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 8.dp),
    ) {
        ReceiveHelperExchange.entries.forEach { exchange ->
            key(exchange) {
                TangemRow(
                    verticalAlignment = TangemRowVerticalAlignment.Center,
                    startSlot = { ReceiveHelperExchangeIcon(exchange) },
                    titleSlot = { TangemRowText(text = exchange.title(), role = TangemRowTextRole.Title) },
                    onClick = { onExchangeClick(exchange) },
                )
            }
        }
    }
}

@Composable
@Preview(showBackground = true, widthDp = 402)
@Preview(showBackground = true, widthDp = 402, uiMode = Configuration.UI_MODE_NIGHT_YES)
private fun Preview_ChooseExchangeContent() {
    TangemThemePreviewRedesign {
        ChooseExchangeContent(onExchangeClick = {})
    }
}