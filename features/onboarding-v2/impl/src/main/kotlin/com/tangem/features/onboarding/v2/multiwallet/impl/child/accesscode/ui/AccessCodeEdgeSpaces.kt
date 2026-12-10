package com.tangem.features.onboarding.v2.multiwallet.impl.child.accesscode.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuKeys
import androidx.compose.foundation.text.contextmenu.modifier.filterTextContextMenuComponents
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.tangem.core.ui.extensions.stringResourceSafe
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_warning_16
import com.tangem.features.onboarding.v2.impl.R

@Composable
internal fun AccessCodeEdgeSpacesWarning(modifier: Modifier = Modifier) {
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(
            modifier = Modifier
                .padding(top = 1.dp)
                .size(16.dp),
            imageVector = Icons.ic_warning_16,
            contentDescription = null,
            tint = TangemTheme.colors3.icon.status.warning,
        )
        Text(
            text = stringResourceSafe(R.string.onboarding_access_code_edge_spaces_warning),
            style = TangemTheme.typography3.caption.medium,
            color = TangemTheme.colors3.text.status.warning,
        )
    }
}

@Composable
internal fun AccessCodePasteGuard(isPasteAllowed: Boolean, content: @Composable () -> Unit) {
    if (isPasteAllowed) {
        content()
    } else {
        Box(modifier = Modifier.filterTextContextMenuComponents { it.key != TextContextMenuKeys.PasteKey }) {
            content()
        }
    }
}