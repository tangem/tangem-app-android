package com.tangem.features.txhistory.ui

import android.content.res.Configuration.UI_MODE_NIGHT_YES
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tangem.core.ui.ds2.image.TangemIcon
import com.tangem.core.ui.ds2.image.TangemIconUM
import com.tangem.core.ui.ds2.messagebanner.TangemMessageBanner
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_info_20
import com.tangem.features.txhistory.entity.TxHistoryDetailsUM

@Composable
internal fun TxHistoryDetailsExplanation(state: TxHistoryDetailsUM.ExplanationUM, modifier: Modifier = Modifier) {
    TangemMessageBanner(
        title = state.title,
        description = state.description,
        modifier = modifier,
        showGlowRing = false,
        slotEnd = {
            TangemIcon(
                TangemIconUM.Icon(
                    imageVector = Icons.ic_info_20,
                    tintReference = { TangemTheme.colors3.icon.primary },
                ),
            )
        },
    )
}

@Preview(name = "Light", showBackground = true, widthDp = 360)
@Preview(name = "Dark", uiMode = UI_MODE_NIGHT_YES, showBackground = true, widthDp = 360)
@Composable
private fun TxHistoryDetailsExplanationPreview() {
    TangemThemePreviewRedesign {
        TxHistoryDetailsExplanation(
            state = TxHistoryDetailsUM.ExplanationUM(
                title = stringReference("What does that mean?"),
                description = stringReference(
                    "Your XRP account is now active. 1 XRP is held as a required network reserve.",
                ),
            ),
            modifier = Modifier
                .fillMaxWidth()
                .background(TangemTheme.colors3.bg.primary)
                .padding(16.dp),
        )
    }
}