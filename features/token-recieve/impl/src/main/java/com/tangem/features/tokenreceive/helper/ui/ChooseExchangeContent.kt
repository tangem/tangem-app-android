package com.tangem.features.tokenreceive.helper.ui

import android.content.res.Configuration
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.core.ui.res.generated.assets.il_exchange_coinbase
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.features.tokenreceive.helper.ui.state.ChooseExchangeItemUM
import com.tangem.features.tokenreceive.helper.ui.state.ChooseExchangeUM
import com.tangem.features.tokenreceive.helper.ui.state.ReceiveHelperExchangeIconUM
import kotlinx.collections.immutable.persistentListOf

@Composable
internal fun ChooseExchangeContent(
    state: ChooseExchangeUM,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(top = contentPadding.calculateTopPadding(), bottom = 8.dp),
    ) {
        state.items.forEachIndexed { index, item ->
            key(index) {
                TangemRow(
                    verticalAlignment = TangemRowVerticalAlignment.Center,
                    startSlot = { ReceiveHelperExchangeIcon(icon = item.icon) },
                    titleSlot = { TangemRowText(text = item.title, role = TangemRowTextRole.Title) },
                    onClick = item.onClick,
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
        ChooseExchangeContent(
            contentPadding = PaddingValues(),
            state = ChooseExchangeUM(
                items = persistentListOf(
                    ChooseExchangeItemUM(
                        title = stringReference("Coinbase"),
                        icon = ReceiveHelperExchangeIconUM.Logo(Icons.il_exchange_coinbase),
                        onClick = {},
                    ),
                    ChooseExchangeItemUM(
                        title = stringReference("Other"),
                        icon = ReceiveHelperExchangeIconUM.More,
                        onClick = {},
                    ),
                ),
            ),
        )
    }
}