package com.tangem.features.collectibles.impl.activitylog.details.ui

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastForEachIndexed
import com.tangem.core.res.R
import com.tangem.core.ui.components.bottomsheets.TangemBottomSheetConfig
import com.tangem.core.ui.components.bottomsheets.TangemBottomSheetConfigContent
import com.tangem.core.ui.components.divider.DividerWithPadding
import com.tangem.core.ui.ds2.avatar.TangemAvatar
import com.tangem.core.ui.ds2.button.Close
import com.tangem.core.ui.ds2.button.TangemButton
import com.tangem.core.ui.ds2.image.TangemIconUM
import com.tangem.core.ui.ds2.menu.TangemMenu
import com.tangem.core.ui.ds2.modal.TangemModal
import com.tangem.core.ui.ds2.modal.TopNavigation
import com.tangem.core.ui.ds2.modalstatus.TangemModalStatus
import com.tangem.core.ui.ds2.row.TangemRow
import com.tangem.core.ui.ds2.row.TangemRowContentLead
import com.tangem.core.ui.ds2.row.TangemRowText
import com.tangem.core.ui.ds2.row.TangemRowTextRole
import com.tangem.core.ui.ds2.surface.TangemSurface
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.orMaskWithStars
import com.tangem.core.ui.extensions.resolveReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_arrow_top_right_20
import com.tangem.core.ui.res.generated.icons.ic_copy_20
import com.tangem.core.ui.res.generated.icons.ic_dots_horizontal_20
import com.tangem.core.ui.res.generated.icons.ic_headphones_support_20
import com.tangem.core.ui.res.generated.icons.ic_info_20
import com.tangem.core.ui.res.generated.icons.ic_success_20
import com.tangem.features.collectibles.impl.activitylog.details.ui.preview.CollectiblesActivityDetailsPreviewData
import com.tangem.features.collectibles.impl.activitylog.details.ui.state.CollectiblesActivityDetailsUM
import com.tangem.features.collectibles.impl.activitylog.details.ui.state.CollectiblesActivityDetailsUM.RowUM
import com.tangem.features.collectibles.impl.activitylog.details.ui.state.CollectiblesActivityDetailsUM.StatusUM

/** @param state `null` keeps the sheet hidden until the event is loaded */
@Composable
internal fun CollectiblesActivityDetailsSheet(state: CollectiblesActivityDetailsUM?, onDismiss: () -> Unit) {
    TangemModal<CollectiblesActivityDetailsUM>(
        config = TangemBottomSheetConfig(
            isShown = state != null,
            onDismissRequest = onDismiss,
            content = state ?: TangemBottomSheetConfigContent.Empty,
        ),
        onBack = onDismiss,
        title = { details -> DetailsTopNavigation(state = details, onCloseClick = onDismiss) },
        content = { details -> DetailsContent(state = details) },
    )
}

@Composable
private fun DetailsTopNavigation(state: CollectiblesActivityDetailsUM, onCloseClick: () -> Unit) {
    TangemModal.TopNavigation(
        startButton = { DetailsMenu(state = state) },
        endButton = { TangemButton.Close(onClick = onCloseClick) },
        contentColumn = {
            Text(
                text = state.title.resolveReference(),
                style = TangemTheme.typography3.body.medium,
                color = TangemTheme.colors3.text.primary,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = state.dateTime.resolveReference(),
                style = TangemTheme.typography3.caption.medium,
                color = TangemTheme.colors3.text.secondary,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
    )
}

@Composable
private fun DetailsMenu(state: CollectiblesActivityDetailsUM) {
    var isExpanded by remember { mutableStateOf(false) }

    Box {
        TangemButton(
            variant = TangemButton.Variant.Material,
            size = TangemButton.Size.X11,
            iconStart = TangemIconUM.Icon(imageVector = Icons.ic_dots_horizontal_20),
            contentDescription = resourceReference(R.string.common_more).resolveReference(),
            onClick = { isExpanded = true },
        )
        TangemMenu(isExpanded = isExpanded, onDismissRequest = { isExpanded = false }) {
            TangemMenu.Item(
                label = resourceReference(R.string.collectibles_main_menu_get_assistance),
                iconStart = Icons.ic_headphones_support_20,
                onClick = {
                    isExpanded = false
                    state.onGetAssistanceClick()
                },
            )
        }
    }
}

@Composable
private fun DetailsContent(state: CollectiblesActivityDetailsUM) {
    val isAmount = state.description != null

    TangemModalStatus(
        variant = TangemModalStatus.Variant.Neutral,
        title = state.headline.orMaskWithStars(state.isBalanceHidden && isAmount),
        description = state.description?.orMaskWithStars(state.isBalanceHidden),
        titleStyle = TangemModalStatus.TitleStyle.Amount,
        asset = {
            TangemAvatar(
                state = TangemAvatar.UiState.Transaction(
                    imageVector = state.icon,
                    status = TangemAvatar.Status.Finished,
                ),
                size = TangemAvatar.Size.X72,
            )
        },
        details = {
            StatusBanner(status = state.status, modifier = Modifier.padding(bottom = 8.dp))
            state.rows.fastForEachIndexed { index, row ->
                DetailsRow(row = row, hasDivider = index < state.rows.lastIndex)
            }
        },
    )
}

@Composable
private fun StatusBanner(status: StatusUM, modifier: Modifier = Modifier) {
    val color = when (status) {
        StatusUM.Completed -> TangemTheme.colors3.text.status.success
        StatusUM.Refunded -> TangemTheme.colors3.text.status.info
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(
                when (status) {
                    StatusUM.Completed -> TangemTheme.colors3.bg.status.successSubtle
                    StatusUM.Refunded -> TangemTheme.colors3.bg.status.infoSubtle
                },
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = resourceReference(
                when (status) {
                    StatusUM.Completed -> R.string.collectibles_activity_log_completed
                    StatusUM.Refunded -> R.string.collectibles_activity_log_refunded_message
                },
            ).resolveReference(),
            style = TangemTheme.typography3.body.medium,
            color = color,
            modifier = Modifier.weight(1f),
        )
        Icon(
            imageVector = when (status) {
                StatusUM.Completed -> Icons.ic_success_20
                StatusUM.Refunded -> Icons.ic_info_20
            },
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun DetailsRow(row: RowUM, hasDivider: Boolean) {
    val onExploreClick = row.onExploreClick
    val onCopyClick = row.onCopyClick

    if (onExploreClick != null) {
        ExplorableDetailsRow(
            row = row,
            hasDivider = hasDivider,
            onExploreClick = onExploreClick,
            onCopyClick = onCopyClick,
        )
        return
    }

    TangemRow(
        divider = hasDivider,
        contentLead = TangemRowContentLead.End,
        onClick = onCopyClick,
        titleSlot = { TangemRowText(text = row.title, role = TangemRowTextRole.Title) },
        valueSlot = {
            Spacer(modifier = Modifier.width(16.dp))
            DetailsRowValue(value = row.value)
        },
        endSlot = onCopyClick?.let { { CopyIcon() } },
    )
}

/** [TangemRow] has one click per row; here the title explores and the value copies, each over its full height. */
@Composable
private fun ExplorableDetailsRow(
    row: RowUM,
    hasDivider: Boolean,
    onExploreClick: () -> Unit,
    onCopyClick: (() -> Unit)?,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
    ) {
        TangemSurface(
            color = Color.Transparent,
            shape = RectangleShape,
            onClick = onExploreClick,
            modifier = Modifier.fillMaxHeight(),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 16.dp, end = 8.dp),
            ) {
                TangemRowText(text = row.title, role = TangemRowTextRole.Title)
                Spacer(modifier = Modifier.width(4.dp))
                Icon(
                    imageVector = Icons.ic_arrow_top_right_20,
                    contentDescription = null,
                    tint = TangemTheme.colors3.icon.primary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        TangemSurface(
            color = Color.Transparent,
            shape = RectangleShape,
            onClick = onCopyClick,
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.End,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 8.dp, top = 16.dp, bottom = 16.dp, end = 16.dp),
            ) {
                DetailsRowValue(value = row.value)
                if (onCopyClick != null) {
                    Spacer(modifier = Modifier.width(12.dp))
                    CopyIcon()
                }
            }
        }
    }
    if (hasDivider) DividerWithPadding(horizontal = 16.dp)
}

@Composable
private fun RowScope.DetailsRowValue(value: TextReference) {
    Text(
        text = value.resolveReference(),
        style = TangemTheme.typography3.body.medium,
        color = TangemTheme.colors3.text.secondary,
        textAlign = TextAlign.End,
        maxLines = 1,
        overflow = TextOverflow.MiddleEllipsis,
        modifier = Modifier.weight(weight = 1f, fill = false),
    )
}

@Composable
private fun CopyIcon() {
    Icon(
        imageVector = Icons.ic_copy_20,
        contentDescription = null,
        tint = TangemTheme.colors3.icon.secondary,
        modifier = Modifier.size(20.dp),
    )
}

@Preview(name = "Light", showBackground = true, widthDp = 390)
@Preview(name = "Dark", showBackground = true, widthDp = 390, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun CollectiblesActivityDetailsContentPreview(
    @PreviewParameter(CollectiblesActivityDetailsStateProvider::class) state: CollectiblesActivityDetailsUM,
) {
    TangemThemePreviewRedesign {
        Column(modifier = Modifier.background(TangemTheme.colors3.bg.primary)) {
            DetailsTopNavigation(state = state, onCloseClick = {})
            DetailsContent(state = state)
        }
    }
}

private class CollectiblesActivityDetailsStateProvider : PreviewParameterProvider<CollectiblesActivityDetailsUM> {
    override val values = CollectiblesActivityDetailsPreviewData.all.asSequence()
}