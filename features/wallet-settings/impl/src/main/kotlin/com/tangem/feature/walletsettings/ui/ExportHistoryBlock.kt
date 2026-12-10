package com.tangem.feature.walletsettings.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import com.tangem.core.ui.components.block.BlockCard
import com.tangem.core.ui.ds2.button.TangemButton
import com.tangem.core.ui.ds2.image.TangemIconUM
import com.tangem.core.ui.ds2.loader.TangemLoader
import com.tangem.core.ui.ds2.loader.TangemLoaderSize
import com.tangem.core.ui.extensions.resolveReference
import com.tangem.core.ui.extensions.stringResourceSafe
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_arrow_refresh_20
import com.tangem.core.ui.res.generated.icons.ic_share_android_20
import com.tangem.feature.walletsettings.entity.WalletSettingsItemUM.ExportHistory
import com.tangem.feature.walletsettings.entity.WalletSettingsItemUM.ExportHistory.State
import com.tangem.feature.walletsettings.impl.R

@Composable
internal fun ExportHistoryBlock(model: ExportHistory, modifier: Modifier = Modifier) {
    val state = model.state
    val onBlockClick = state.onBlockClick

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        BlockCard(
            modifier = Modifier.fillMaxWidth(),
            enabled = onBlockClick != null,
            colors = walletSettingsBlockCardColors,
            onClick = { onBlockClick?.invoke() },
        ) {
            ExportHistoryContent(state)
        }

        ExportHistoryDescription(state)
    }
}

@Composable
private fun ExportHistoryContent(state: State) {
    when (state) {
        is State.Available -> BlockTitle(
            text = state.title.resolveReference(),
            color = TangemTheme.colors3.text.brand,
        )
        is State.Unavailable -> BlockTitle(
            text = state.title.resolveReference(),
            color = TangemTheme.colors3.text.tertiary,
        )
        is State.InProgress -> Row(
            modifier = Modifier.padding(all = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TangemLoader(
                color = TangemTheme.colors3.icon.brand,
                size = TangemLoaderSize.X20,
            )
            Text(
                text = state.title.resolveReference(),
                color = TangemTheme.colors3.text.secondary,
                style = TangemTheme.typography3.body.medium,
            )
        }
        is State.Failed -> BlockWithButton(
            title = state.title.resolveReference(),
            titleColor = TangemTheme.colors3.text.status.error,
            subtitle = state.subtitle.resolveReference(),
            button = {
                TangemButton(
                    variant = TangemButton.Variant.Secondary,
                    size = TangemButton.Size.X8,
                    iconStart = TangemIconUM.Icon(Icons.ic_arrow_refresh_20),
                    contentDescription = stringResourceSafe(R.string.common_retry),
                    onClick = state.onRetryClick,
                )
            },
        )
        is State.Exported -> BlockWithButton(
            title = state.fileName,
            titleColor = TangemTheme.colors3.text.primary,
            subtitle = state.label.resolveReference(),
            isSubtitleFirst = true,
            button = {
                TangemButton(
                    variant = TangemButton.Variant.Secondary,
                    size = TangemButton.Size.X8,
                    iconStart = TangemIconUM.Icon(Icons.ic_share_android_20),
                    contentDescription = stringResourceSafe(R.string.common_share),
                    onClick = state.onShareClick,
                )
            },
        )
    }
}

@Composable
private fun BlockTitle(text: String, color: Color) {
    Text(
        modifier = Modifier
            .fillMaxWidth()
            .padding(all = 12.dp),
        text = text,
        color = color,
        style = TangemTheme.typography3.body.medium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun BlockWithButton(
    title: String,
    titleColor: Color,
    subtitle: String,
    isSubtitleFirst: Boolean = false,
    button: @Composable () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(all = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            if (isSubtitleFirst) BlockSubtitle(subtitle)
            Text(
                text = title,
                color = titleColor,
                style = TangemTheme.typography3.body.medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!isSubtitleFirst) BlockSubtitle(subtitle)
        }
        button()
    }
}

@Composable
private fun BlockSubtitle(text: String) {
    Text(
        text = text,
        color = TangemTheme.colors3.text.tertiary,
        style = TangemTheme.typography3.caption.medium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun ExportHistoryDescription(state: State) {
    val modifier = Modifier.padding(horizontal = 12.dp)
    val color = TangemTheme.colors3.text.tertiary
    val style = TangemTheme.typography3.caption.medium

    if (state is State.Exported) {
        val description = state.description.resolveReference()
        val exportAgain = state.exportAgain.resolveReference()
        val linkStyles = TextLinkStyles(style = SpanStyle(color = TangemTheme.colors3.text.brand))

        Text(
            modifier = modifier,
            text = buildAnnotatedString {
                append(description)
                append(" ")
                withLink(
                    LinkAnnotation.Clickable(
                        tag = EXPORT_AGAIN_TAG,
                        styles = linkStyles,
                        linkInteractionListener = { state.onExportAgainClick() },
                    ),
                ) {
                    append(exportAgain)
                }
            },
            color = color,
            style = style,
        )
    } else {
        Text(
            modifier = modifier,
            text = state.description.resolveReference(),
            color = color,
            style = style,
        )
    }
}

private val State.onBlockClick: (() -> Unit)?
    get() = when (this) {
        is State.Available -> onClick
        is State.Failed -> onRetryClick
        is State.Unavailable,
        is State.InProgress,
        is State.Exported,
        -> null
    }

private const val EXPORT_AGAIN_TAG = "export_again"