package com.tangem.features.allservices.impl.ui

import android.content.res.Configuration
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tangem.core.ui.ds2.avatar.TangemAvatar
import com.tangem.core.ui.ds2.badge.TangemBadge
import com.tangem.core.ui.ds2.row.TangemRow
import com.tangem.core.ui.ds2.shimmers.TangemShimmer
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
    isSubtitleLoading: Boolean = false,
    badge: TextReference? = null,
    icon: @Composable () -> Unit,
) {
    TangemRow(
        modifier = modifier,
        contentLead = TangemRowContentLead.Start,
        verticalAlignment = TangemRowVerticalAlignment.Center,
        startSlot = { icon() },
        titleSlot = {
            TangemRowText(text = title, role = TangemRowTextRole.Title)
            badge?.let { text ->
                TangemBadge(
                    text = text,
                    status = TangemBadge.Status.Info,
                    size = TangemBadge.Size.X4,
                    modifier = Modifier
                        .padding(start = 4.dp)
                        .align(Alignment.CenterVertically),
                )
            }
        },
        subtitleSlot = when {
            isSubtitleLoading -> {
                { TangemShimmer(style = TangemTheme.typography3.caption.medium) }
            }
            subtitle != null -> {
                { TangemRowText(text = subtitle, role = TangemRowTextRole.Subtitle) }
            }
            else -> null
        },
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
            badge = stringReference("New"),
            onClick = {},
        )
    }
}