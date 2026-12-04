package com.tangem.features.tangempay.support.ui

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tangem.core.ui.ds2.badge.TangemBadge
import com.tangem.core.ui.ds2.image.TangemIconUM
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_checkmark_20
import com.tangem.core.ui.res.generated.icons.ic_copy_20

@Composable
internal fun PaySupportAddressChip(
    address: String,
    isCopied: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TangemBadge(
        text = stringReference(address),
        modifier = modifier,
        variant = TangemBadge.Variant.Solid,
        status = TangemBadge.Status.Neutral,
        size = TangemBadge.Size.X9,
        iconEnd = TangemIconUM.Icon(imageVector = if (isCopied) Icons.ic_checkmark_20 else Icons.ic_copy_20),
        onClick = onClick,
    )
}

// region Preview
@Preview(showBackground = true, widthDp = 360)
@Preview(showBackground = true, widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun Preview_PaySupportAddressChip() {
    TangemThemePreviewRedesign {
        Column(modifier = Modifier.background(TangemTheme.colors3.bg.primary).padding(16.dp)) {
            PaySupportAddressChip(address = "support@tangempay.com", isCopied = false, onClick = {})
            PaySupportAddressChip(address = "support@tangempay.com", isCopied = true, onClick = {})
        }
    }
}
// endregion