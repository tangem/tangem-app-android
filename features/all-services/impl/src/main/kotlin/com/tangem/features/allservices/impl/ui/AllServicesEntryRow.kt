package com.tangem.features.allservices.impl.ui

import android.content.res.Configuration
import androidx.compose.material3.Icon
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tangem.core.ui.ds2.avatar.TangemAvatar
import com.tangem.core.ui.ds2.row.TangemRow
import com.tangem.core.ui.ds2.row.TangemRowContentLead
import com.tangem.core.ui.ds2.row.TangemRowText
import com.tangem.core.ui.ds2.row.TangemRowTextRole
import com.tangem.core.ui.ds2.row.TangemRowVerticalAlignment
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_chevron_right_24
import com.tangem.core.ui.res.generated.assets.il_account_wallet

@Composable
internal fun AllServicesEntryRow(
    title: TextReference,
    subtitle: TextReference?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: @Composable () -> Unit,
) {
    TangemRow(
        modifier = modifier,
        contentLead = TangemRowContentLead.Start,
        verticalAlignment = TangemRowVerticalAlignment.Center,
        startSlot = { icon() },
        titleSlot = { TangemRowText(text = title, role = TangemRowTextRole.Title) },
        subtitleSlot = subtitle?.let { { TangemRowText(text = it, role = TangemRowTextRole.Subtitle) } },
        endSlot = {
            Icon(
                imageVector = Icons.ic_chevron_right_24,
                contentDescription = null,
                tint = TangemTheme.colors3.icon.secondary,
            )
        },
        onClick = onClick,
    )
}

@Composable
internal fun AllServicesEntryIcon(state: TangemAvatar.UiState, modifier: Modifier = Modifier) {
    TangemAvatar(state = state, size = TangemAvatar.Size.X40, modifier = modifier)
}

/**
 * The X40 rounded account avatar, but blue on blue-subtle: [TangemAvatar] fills accounts only from its
 * palette and tints them white, and the Earn services are drawn in the accent instead.
 */
@Composable
internal fun AllServicesAccentEntryIcon(illustration: ImageVector, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(40.dp)
            .background(color = TangemTheme.colors3.bg.accent.blueSubtle, shape = RoundedCornerShape(12.dp)),
    ) {
        Icon(
            imageVector = illustration,
            contentDescription = null,
            tint = TangemTheme.colors3.icon.accent.blue,
            modifier = Modifier.matchParentSize(),
        )
    }
}

@Composable
@Preview(showBackground = true, widthDp = 360)
@Preview(showBackground = true, widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES)
private fun AllServicesEntryRow_Preview() {
    TangemThemePreviewRedesign {
        AllServicesEntryRow(
            icon = {
                AllServicesEntryIcon(
                    state = TangemAvatar.UiState.Account(
                        imageVector = Icons.il_account_wallet,
                        color = TangemAvatar.FillColor.AzureBlue,
                    ),
                )
            },
            title = stringReference("Add wallet"),
            subtitle = stringReference("Separate funds by purpose"),
            onClick = {},
        )
    }
}