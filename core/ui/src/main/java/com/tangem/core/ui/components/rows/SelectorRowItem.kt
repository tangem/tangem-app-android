package com.tangem.core.ui.components.rows

import android.content.res.Configuration
import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tangem.core.ui.R
import com.tangem.core.ui.components.atoms.text.EllipsisText
import com.tangem.core.ui.components.atoms.text.TextEllipsis
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resolveReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreview
import com.tangem.utils.StringsSigns
import com.tangem.core.res.R as CoreResR

@Composable
fun SelectorRowItem(
    title: TextReference,
    @DrawableRes iconRes: Int,
    modifier: Modifier = Modifier,
    paddingValues: PaddingValues = PaddingValues(12.dp),
    preDot: TextReference? = null,
    postDot: TextReference? = null,
    ellipsizeOffset: Int? = null,
    isSelected: Boolean = false,
    showDivider: Boolean = true,
    showSelectedAppearance: Boolean = true,
    onSelect: (() -> Unit)? = null,
) {
    val iconTint by animateColorAsState(
        targetValue = if (isSelected) {
            TangemTheme.colors3.icon.accent.blue
        } else {
            TangemTheme.colors3.icon.secondary
        },
        label = "Selector icon tint change",
    )
    val textStyle = if (isSelected && showSelectedAppearance) {
        TangemTheme.typography.subtitle2
    } else {
        TangemTheme.typography.body1
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (onSelect != null) {
                    Modifier.clickable { onSelect() }
                } else {
                    Modifier
                },
            ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(paddingValues),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painter = painterResource(iconRes),
                tint = iconTint,
                contentDescription = null,
            )
            Text(
                text = title.resolveReference(),
                style = textStyle,
                color = TangemTheme.colors3.text.primary,
                modifier = Modifier.padding(start = 8.dp),
            )
            if (preDot != null) {
                SelectorValueContent(
                    preDot = preDot,
                    postDot = postDot,
                    ellipsizeOffset = ellipsizeOffset,
                    textStyle = textStyle,
                )
            }
        }
        if (showDivider) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .padding(horizontal = 12.dp)
                    .background(TangemTheme.colors3.border.secondary)
                    .align(Alignment.BottomCenter),
            )
        }
    }
}

@Composable
private fun RowScope.SelectorValueContent(
    preDot: TextReference,
    postDot: TextReference?,
    textStyle: TextStyle,
    ellipsizeOffset: Int? = null,
) {
    val ellipsis = if (ellipsizeOffset == null) {
        TextEllipsis.End
    } else {
        TextEllipsis.OffsetEnd(ellipsizeOffset)
    }
    EllipsisText(
        text = preDot.resolveReference(),
        style = textStyle,
        color = TangemTheme.colors3.text.primary,
        textAlign = TextAlign.End,
        ellipsis = ellipsis,
        modifier = Modifier
            .weight(1f)
            .padding(start = 4.dp),
    )
    if (postDot != null) {
        Text(
            text = StringsSigns.DOT,
            style = TangemTheme.typography.caption2,
            color = TangemTheme.colors3.text.primary,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        Text(
            text = postDot.resolveReference(),
            style = TangemTheme.typography.body2,
            color = TangemTheme.colors3.text.secondary,
        )
    }
}

@Preview
@Preview(uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun SelectorRowItemPreview() {
    TangemThemePreview {
        SelectorRowItem(
            title = resourceReference(CoreResR.string.common_fee_selector_option_slow),
            iconRes = R.drawable.ic_tortoise_24,
            preDot = TextReference.Str("1000 ETH"),
            postDot = TextReference.Str("1000 $"),
            ellipsizeOffset = 4,
            isSelected = true,
            onSelect = { },
        )
    }
}