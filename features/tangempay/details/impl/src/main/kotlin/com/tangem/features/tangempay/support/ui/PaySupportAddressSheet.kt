package com.tangem.features.tangempay.support.ui

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.tangem.core.ui.components.bottomsheets.TangemBottomSheetConfig
import com.tangem.core.ui.components.bottomsheets.TangemBottomSheetConfigContent
import com.tangem.core.ui.ds2.button.Close
import com.tangem.core.ui.ds2.button.TangemButton
import com.tangem.core.ui.ds2.button.TangemButtonGroup
import com.tangem.core.ui.ds2.footer.TangemFooter
import com.tangem.core.ui.ds2.modal.TangemModal
import com.tangem.core.ui.ds2.modal.TopNavigation
import com.tangem.core.ui.ds2.modalstatus.TangemModalStatus
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.features.tangempay.details.impl.R
import com.tangem.features.tangempay.support.ui.state.PaySupportAddressUM

@Composable
internal fun PaySupportAddressSheet(state: PaySupportAddressUM, onDismiss: () -> Unit) {
    TangemModal<TangemBottomSheetConfigContent.Empty>(
        config = TangemBottomSheetConfig(
            isShown = true,
            onDismissRequest = onDismiss,
            content = TangemBottomSheetConfigContent.Empty,
        ),
        onBack = onDismiss,
        scrollableContent = false,
        presentation = TangemModal.Presentation.Dialog,
        title = { TangemModal.TopNavigation(endButton = { TangemButton.Close(onClick = onDismiss) }) },
        content = { PaySupportAddressContent(state = state, onCloseClick = onDismiss) },
    )
}

@Composable
private fun ColumnScope.PaySupportAddressContent(state: PaySupportAddressUM, onCloseClick: () -> Unit) {
    Column(
        modifier = Modifier
            .weight(weight = 1f, fill = false)
            .verticalScroll(rememberScrollState()),
    ) {
        TangemModalStatus(
            variant = TangemModalStatus.Variant.Info,
            title = resourceReference(R.string.common_contact_support),
            description = resourceReference(R.string.email_fallback_alert_description),
            asset = {},
            extraBottom = {
                PaySupportAddressChip(address = state.address, isCopied = state.isCopied, onClick = state.onCopyClick)
            },
        )
    }
    TangemFooter(
        modifier = Modifier.fillMaxWidth(),
        windowInsets = TangemFooter.ModalWindowInsets,
        fadeEnabled = false,
    ) {
        TangemButtonGroup(modifier = Modifier.fillMaxWidth()) {
            TangemButton(
                variant = TangemButton.Variant.Secondary,
                size = TangemButton.Size.X12,
                text = resourceReference(R.string.email_fallback_alert_share_logs_button),
                onClick = state.onShareLogsClick,
            )
            TangemButton(
                variant = TangemButton.Variant.Primary,
                size = TangemButton.Size.X12,
                text = resourceReference(R.string.common_close),
                onClick = onCloseClick,
            )
        }
    }
}

// region Preview
@Preview(showBackground = true, widthDp = 360)
@Preview(showBackground = true, widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun Preview_PaySupportAddressSheet() {
    TangemThemePreviewRedesign {
        Column(modifier = Modifier.background(TangemTheme.colors3.bg.primary)) {
            PaySupportAddressContent(
                state = PaySupportAddressUM(
                    address = "support@tangempay.com",
                    isCopied = false,
                    onCopyClick = {},
                    onShareLogsClick = {},
                ),
                onCloseClick = {},
            )
        }
    }
}
// endregion