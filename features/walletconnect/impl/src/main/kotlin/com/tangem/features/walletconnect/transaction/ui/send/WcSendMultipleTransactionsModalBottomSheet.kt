package com.tangem.features.walletconnect.transaction.ui.send

import android.content.res.Configuration
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Devices
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tangem.core.res.R
import com.tangem.core.ui.components.*
import com.tangem.core.ui.components.bottomsheets.TangemBottomSheetConfig
import com.tangem.core.ui.components.bottomsheets.TangemBottomSheetConfigContent
import com.tangem.core.ui.components.bottomsheets.modal.TangemModalBottomSheet
import com.tangem.core.ui.extensions.stringResourceSafe
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreview
import com.tangem.core.ui.R as CoreUiR

@Composable
internal fun WcSendMultipleTransactionsModalBottomSheet(
    config: TangemBottomSheetConfig,
    @DrawableRes walletInteractionIcon: Int?,
    onConfirm: () -> Unit,
    onBack: () -> Unit,
) {
    TangemModalBottomSheet<TangemBottomSheetConfigContent>(
        config = config,
        content = {
            Column(
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                SpacerH24()
                Icon(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(percent = 100))
                        .background(TangemTheme.colors3.icon.secondary.copy(alpha = 0.1f))
                        .padding(12.dp),
                    painter = rememberVectorPainter(
                        ImageVector.vectorResource(CoreUiR.drawable.ic_alert_24),
                    ),
                    tint = TangemTheme.colors3.icon.accent.yellow,
                    contentDescription = null,
                )
                SpacerH24()
                Text(
                    text = stringResourceSafe(R.string.wallet_connect_multiple_transactions),
                    style = TangemTheme.typography.h3,
                    color = TangemTheme.colors3.text.primary,
                    textAlign = TextAlign.Center,
                )
                SpacerH8()
                Text(
                    text = stringResourceSafe(R.string.wallet_connect_multiple_transactions_description),
                    style = TangemTheme.typography.body2,
                    color = TangemTheme.colors3.text.secondary,
                    textAlign = TextAlign.Center,
                )
                SpacerH(48.dp)
                SecondaryButton(
                    modifier = Modifier.fillMaxWidth(),
                    text = stringResourceSafe(R.string.common_cancel),
                    onClick = onBack,
                )
                SpacerH8()
                PrimaryButtonIconEnd(
                    modifier = Modifier.fillMaxWidth(),
                    iconResId = walletInteractionIcon,
                    text = stringResourceSafe(R.string.common_send),
                    onClick = onConfirm,
                )
            }
        },
    )
}

@Composable
@Preview(showBackground = true, device = Devices.PIXEL_7_PRO)
@Preview(showBackground = true, device = Devices.PIXEL_7_PRO, uiMode = Configuration.UI_MODE_NIGHT_YES)
private fun WcSendTransactionBottomSheetPreview() {
    TangemThemePreview {
        WcSendMultipleTransactionsModalBottomSheet(
            config = TangemBottomSheetConfig(
                isShown = true,
                onDismissRequest = {},
                content = TangemBottomSheetConfigContent.Empty,
            ),
            walletInteractionIcon = CoreUiR.drawable.ic_tangem_24,
            onConfirm = {},
            onBack = {},
        )
    }
}