package com.tangem.features.polymarket.impl.common.ui

import android.content.res.Configuration
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.staticCompositionLocalOf
import com.tangem.core.ui.components.text.TextAnimatedCounter
import java.text.DecimalFormatSymbols
import java.util.Locale
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tangem.core.ui.ds2.surface.TangemSurface
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resolveReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.ui.semantics.stateDescription
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.stringResourceSafe
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_checkmark_20

/**
 * A market outcome button: the price is always shown whole, the title gives way and truncates with an ellipsis.
 *
 * The design-system button auto-sizes its single label, so a long outcome shrinks the text and cuts the price
 * together with the title. This button never scales its text and repeats the design-system secondary info /
 * error appearance on the shared surface. It hugs its content unless the caller constrains the width.
 *
 * @param title outcome label as served by the backend
 * @param appearance accent of the button, see [PolymarketOutcomeButton.Appearance]
 * @param size height preset, see [PolymarketOutcomeButton.Size]
 * @param price share price shown after the title, e.g. "25¢"; `null` shows the title alone
 * @param hasPrediction the user holds this outcome: a checkmark stands before the title
 * @param isEnabled `false` fades the button and ignores taps
 * @param horizontalPadding side padding instead of the one of [size]; a row of more than two buttons narrows it to
 *  leave the titles their room
 */
@Composable
internal fun PolymarketOutcomeButton(
    title: TextReference,
    appearance: PolymarketOutcomeButton.Appearance,
    size: PolymarketOutcomeButton.Size,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    price: TextReference? = null,
    hasPrediction: Boolean = false,
    isEnabled: Boolean = true,
    horizontalPadding: Dp? = null,
    label: PolymarketOutcomeButton.Label = PolymarketOutcomeButton.Label.Inline,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val colors = appearance.colors()
    val dimensions = size.dimensions()
    val predictionDescription = stringResourceSafe(R.string.prediction_crypto_your_prediction)

    TangemSurface(
        modifier = modifier
            .alpha(if (isEnabled) 1f else DISABLED_ALPHA)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                if (hasPrediction) stateDescription = predictionDescription
            },
        color = colors.background,
        border = if (isFocused) {
            BorderStroke(width = FOCUS_RING_WIDTH, color = TangemTheme.colors3.interaction.focusRing.brand)
        } else {
            null
        },
        shape = RoundedCornerShape(dimensions.height / 2),
        onClick = onClick,
        enabled = isEnabled,
        interactionSource = interactionSource,
    ) {
        CompositionLocalProvider(LocalDensity provides cappedFontScaleDensity()) {
            val contentModifier = Modifier
                .heightIn(min = dimensions.height)
                .widthIn(min = dimensions.minWidth)
                .padding(horizontal = horizontalPadding ?: dimensions.horizontalPadding)
            when (label) {
                PolymarketOutcomeButton.Label.Inline -> Row(
                    modifier = contentModifier,
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TitleLine(title = title, hasPrediction = hasPrediction, colors = colors)
                    price?.let { Price(text = it.resolveReference(), color = colors.content) }
                }
                PolymarketOutcomeButton.Label.Stacked -> Column(
                    modifier = contentModifier.padding(vertical = StackedVerticalPadding),
                    verticalArrangement = Arrangement.spacedBy(StackedLineGap, Alignment.CenterVertically),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Row(
                        modifier = Modifier.heightIn(min = PredictionMarkSize),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TitleLine(title = title, hasPrediction = hasPrediction, colors = colors)
                    }
                    price?.let { Price(text = it.resolveReference(), color = colors.content, separator = "") }
                }
            }
        }
    }
}

@Composable
private fun RowScope.TitleLine(title: TextReference, hasPrediction: Boolean, colors: AppearanceColors) {
    if (hasPrediction) PredictionMark(tint = colors.icon)
    Text(
        modifier = Modifier.weight(weight = 1f, fill = false),
        text = title.resolveReference(),
        color = colors.content,
        style = labelStyle(),
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun PredictionMark(tint: Color) {
    Icon(
        modifier = Modifier
            .padding(end = PredictionMarkGap)
            .size(PredictionMarkSize),
        imageVector = Icons.ic_checkmark_20,
        contentDescription = null,
        tint = tint,
    )
}

@Composable
private fun Price(text: String, color: Color, separator: String = PRICE_SEPARATOR) {
    if (LocalPolymarketPriceAnimationEnabled.current) {
        if (separator.isNotEmpty()) Text(text = separator, color = color, style = labelStyle(), softWrap = false)
        val locale = Locale.getDefault()
        val decimalSeparator = remember(locale) { DecimalFormatSymbols.getInstance(locale).decimalSeparator }
        TextAnimatedCounter(
            text = text,
            decimalSeparator = decimalSeparator,
            style = labelStyle().copy(color = color),
            animationSpec = tween(durationMillis = PRICE_ANIMATION_DURATION, easing = PriceAnimationEasing),
        )
    } else {
        Text(text = separator + text, color = color, style = labelStyle(), maxLines = 1, softWrap = false)
    }
}

internal object PolymarketOutcomeButton {

    /** Accent of the button: the first outcome of a market is [Info], the second is [Error]. */
    enum class Appearance {
        Info,
        Error,
        Neutral,
    }

    enum class Label {
        Inline,
        Stacked,
    }

    /** Height preset, named after the design-system button size it matches. */
    enum class Size {
        X9,
        X10,
        X11,
    }
}

private class AppearanceColors(val background: Color, val content: Color, val icon: Color)

private class SizeDimensions(val height: Dp, val minWidth: Dp, val horizontalPadding: Dp)

@Composable
@ReadOnlyComposable
private fun PolymarketOutcomeButton.Appearance.colors(): AppearanceColors = when (this) {
    PolymarketOutcomeButton.Appearance.Info -> AppearanceColors(
        background = TangemTheme.colors3.bg.status.infoSubtle,
        content = TangemTheme.colors3.text.accent.blue,
        icon = TangemTheme.colors3.icon.status.info,
    )
    PolymarketOutcomeButton.Appearance.Neutral -> AppearanceColors(
        background = TangemTheme.colors3.bg.tertiary,
        content = TangemTheme.colors3.text.primary,
        icon = TangemTheme.colors3.icon.primary,
    )
    PolymarketOutcomeButton.Appearance.Error -> AppearanceColors(
        background = TangemTheme.colors3.bg.status.errorSubtle,
        content = TangemTheme.colors3.text.accent.red,
        icon = TangemTheme.colors3.icon.status.error,
    )
}

private fun PolymarketOutcomeButton.Size.dimensions(): SizeDimensions = when (this) {
    PolymarketOutcomeButton.Size.X9 -> SizeDimensions(height = 36.dp, minWidth = 56.dp, horizontalPadding = 14.dp)
    PolymarketOutcomeButton.Size.X10 -> SizeDimensions(height = 40.dp, minWidth = 64.dp, horizontalPadding = 16.dp)
    PolymarketOutcomeButton.Size.X11 -> SizeDimensions(height = 44.dp, minWidth = 72.dp, horizontalPadding = 18.dp)
}

@Composable
@ReadOnlyComposable
private fun labelStyle(): TextStyle = TangemTheme.typography3.body.medium.copy(
    platformStyle = PlatformTextStyle(includeFontPadding = false),
    lineHeightStyle = LineHeightStyle(
        alignment = LineHeightStyle.Alignment.Center,
        trim = LineHeightStyle.Trim.Both,
    ),
)

/** The button height is fixed, so the user's font scale is honoured only up to [MAX_FONT_SCALE]. */
@Composable
private fun cappedFontScaleDensity(): Density {
    val density = LocalDensity.current
    return remember(density.density, density.fontScale) {
        if (density.fontScale <= MAX_FONT_SCALE) {
            density
        } else {
            Density(density = density.density, fontScale = MAX_FONT_SCALE)
        }
    }
}

internal val LocalPolymarketPriceAnimationEnabled = staticCompositionLocalOf { false }

private const val PRICE_ANIMATION_DURATION = 300
private val PriceAnimationEasing = CubicBezierEasing(a = 0.69f, b = 0.07f, c = 0.27f, d = 0.95f)
private const val PRICE_SEPARATOR = " • "
private const val MAX_FONT_SCALE = 1.3f
private const val DISABLED_ALPHA = 0.4f
private val FOCUS_RING_WIDTH = 2.dp
private val PredictionMarkSize = 20.dp
private val PredictionMarkGap = 6.dp
private val StackedVerticalPadding = 6.dp
private val StackedLineGap = 2.dp

@Preview(name = "Light", showBackground = true, widthDp = 360)
@Preview(name = "Dark", showBackground = true, widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PolymarketOutcomeButtonPreview() {
    TangemThemePreviewRedesign {
        Column(
            modifier = Modifier
                .background(TangemTheme.colors3.bg.primary)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PolymarketOutcomeButton(
                    title = stringReference("Yes"),
                    appearance = PolymarketOutcomeButton.Appearance.Info,
                    size = PolymarketOutcomeButton.Size.X9,
                    onClick = {},
                )
                PolymarketOutcomeButton(
                    modifier = Modifier.widthIn(max = 88.dp),
                    title = stringReference("Neymar Jr. da Silva Santos"),
                    appearance = PolymarketOutcomeButton.Appearance.Error,
                    size = PolymarketOutcomeButton.Size.X9,
                    onClick = {},
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Manchester United", "Draw", "Away").forEachIndexed { index, title ->
                    PolymarketOutcomeButton(
                        modifier = Modifier.weight(1f),
                        title = stringReference(title),
                        price = stringReference("33¢"),
                        hasPrediction = index == 1,
                        appearance = PolymarketOutcomeButton.Appearance.Neutral,
                        size = PolymarketOutcomeButton.Size.X9,
                        onClick = {},
                        horizontalPadding = 8.dp,
                        label = PolymarketOutcomeButton.Label.Stacked,
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PolymarketOutcomeButton(
                    modifier = Modifier.weight(1f),
                    title = stringReference("Yes"),
                    price = stringReference("25¢"),
                    hasPrediction = true,
                    appearance = PolymarketOutcomeButton.Appearance.Info,
                    size = PolymarketOutcomeButton.Size.X11,
                    onClick = {},
                )
                PolymarketOutcomeButton(
                    modifier = Modifier.weight(1f),
                    title = stringReference("Elon Musk becomes president"),
                    price = stringReference("74¢"),
                    appearance = PolymarketOutcomeButton.Appearance.Error,
                    size = PolymarketOutcomeButton.Size.X11,
                    onClick = {},
                )
            }
        }
    }
}