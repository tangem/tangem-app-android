package com.tangem.features.polymarket.impl.placeprediction.ui.components

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tangem.core.res.R
import com.tangem.core.ui.ds2.row.TangemRow
import com.tangem.core.ui.ds2.row.TangemRowContentLead
import com.tangem.core.ui.ds2.row.TangemRowText
import com.tangem.core.ui.ds2.row.TangemRowTextRole
import com.tangem.core.ui.ds2.row.TangemRowVerticalAlignment
import com.tangem.core.ui.ds2.surface.TangemSurface
import com.tangem.core.ui.extensions.stringResourceSafe
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_chevron_double_vertical_16
import com.tangem.features.polymarket.impl.common.formatSlippagePercent
import com.tangem.features.polymarket.impl.common.ui.PolymarketCardShape
import com.tangem.features.polymarket.impl.placeprediction.entity.DEFAULT_SLIPPAGE_PERCENT
import com.tangem.features.polymarket.impl.placeprediction.entity.SlippageUM
import java.math.BigDecimal

/**
 * The slippage line of the place-prediction flow.
 */
@Composable
internal fun PredictionSlippageRow(
    slippage: SlippageUM,
    modifier: Modifier = Modifier,
    divider: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    TangemRow(
        modifier = modifier,
        divider = divider,
        contentLead = TangemRowContentLead.End,
        verticalAlignment = TangemRowVerticalAlignment.Center,
        titleSlot = {
            TangemRowText(
                modifier = Modifier.padding(end = 8.dp),
                text = stringResourceSafe(R.string.prediction_place_slippage),
                role = TangemRowTextRole.Title,
            )
        },
        valueSlot = {
            Row(
                modifier = Modifier.semantics(mergeDescendants = true) {},
                horizontalArrangement = Arrangement.spacedBy(space = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SlippageValue(slippage = slippage)
                if (onClick != null) {
                    Icon(
                        imageVector = Icons.ic_chevron_double_vertical_16,
                        contentDescription = null,
                        tint = TangemTheme.colors3.icon.tertiary,
                    )
                }
            }
        },
        onClick = onClick,
    )
}

@Composable
private fun RowScope.SlippageValue(slippage: SlippageUM) {
    val formattedPercent = slippage.percent.formatSlippagePercent()
    val style = TangemTheme.typography3.body.medium
    val color = TangemTheme.colors3.text.secondary

    if (slippage.isDefault) {
        val template = stringResourceSafe(R.string.prediction_place_slippage_default, PERCENT_PLACEHOLDER)
        val prefix = template.substringBefore(PERCENT_PLACEHOLDER).trim()
        val suffix = template.substringAfter(PERCENT_PLACEHOLDER, missingDelimiterValue = "").trim()

        if (prefix.isNotEmpty()) {
            Text(
                modifier = Modifier.weight(weight = 1f, fill = false),
                text = prefix,
                style = style,
                color = color,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = formattedPercent,
            style = style,
            color = color,
            maxLines = 1,
        )
        if (suffix.isNotEmpty()) {
            Text(
                modifier = Modifier.weight(weight = 1f, fill = false),
                text = suffix,
                style = style,
                color = color,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    } else {
        Text(
            text = formattedPercent,
            style = style,
            color = color,
            maxLines = 1,
        )
    }
}

private const val PERCENT_PLACEHOLDER = "\uFFFC"

@Preview(name = "Light", showBackground = true, widthDp = 360)
@Preview(name = "Dark", showBackground = true, widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(
    name = "Dark (ru)",
    showBackground = true,
    widthDp = 360,
    locale = "ru",
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Preview(
    name = "Dark (ru, 1.5x)",
    showBackground = true,
    widthDp = 360,
    locale = "ru",
    fontScale = 1.5f,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Preview(
    name = "Dark (de, 1.5x)",
    showBackground = true,
    widthDp = 360,
    locale = "de",
    fontScale = 1.5f,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun PredictionSlippageRowPreview() {
    TangemThemePreviewRedesign {
        Column(
            modifier = Modifier
                .background(TangemTheme.colors3.bg.primary)
                .padding(all = 16.dp),
            verticalArrangement = Arrangement.spacedBy(space = 12.dp),
        ) {
            PreviewSurface {
                PredictionSlippageRow(
                    slippage = SlippageUM(percent = DEFAULT_SLIPPAGE_PERCENT, isDefault = true),
                    onClick = {},
                )
            }
            PreviewSurface {
                PredictionSlippageRow(
                    slippage = SlippageUM(percent = DEFAULT_SLIPPAGE_PERCENT, isDefault = true),
                )
            }
            PreviewSurface {
                PredictionSlippageRow(
                    slippage = SlippageUM(percent = BigDecimal("5"), isDefault = false),
                    onClick = {},
                )
            }
            PreviewSurface {
                PredictionSlippageRow(
                    slippage = SlippageUM(percent = BigDecimal("5"), isDefault = false),
                )
            }
        }
    }
}

@Composable
private fun PreviewSurface(content: @Composable () -> Unit) {
    TangemSurface(color = TangemTheme.colors3.bg.secondary, shape = PolymarketCardShape, content = content)
}