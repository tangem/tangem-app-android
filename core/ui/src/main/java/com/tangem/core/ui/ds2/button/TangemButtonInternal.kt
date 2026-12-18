package com.tangem.core.ui.ds2.button

import androidx.compose.animation.*
import androidx.compose.animation.core.EaseIn
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tangem.core.res.R
import com.tangem.core.ui.ds2.animation.TangemAnimationSpec
import com.tangem.core.ui.ds2.animation.TangemTransition
import com.tangem.core.ui.ds2.image.TangemIcon
import com.tangem.core.ui.ds2.image.TangemIconUM
import com.tangem.core.ui.ds2.loader.TangemLoader
import com.tangem.core.ui.ds2.loader.TangemLoaderSize
import com.tangem.core.ui.ds2.surface.TangemSurface
import com.tangem.core.ui.extensions.*
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.test.BaseButtonTestTags

/**
 * Shared body of [TangemButton] and [TangemButton.HoldToConfirm]: the [TangemSurface] shell with
 * semantics, focus ring and disabled fade around [TangemButtonInternal].
 *
 * Exactly one of [onClick] and [hold] drives the interaction. With [hold] the surface is not
 * clickable (no press ripple — the hold overlay is the press feedback), the background is painted
 * here so the overlay can sit between it and the content, and the confirm action is exposed to
 * accessibility services as the click action.
 */
@Suppress("LongParameterList", "LongMethod")
@Composable
internal fun TangemButtonContainer(
    variant: TangemButton.Variant,
    size: TangemButton.Size,
    isLoading: Boolean,
    isEnabled: Boolean,
    isDimmed: Boolean,
    iconStart: TangemIconUM?,
    iconEnd: TangemIconUM?,
    text: TextReference?,
    loadingText: TextReference?,
    contentDescription: String?,
    interactionSource: MutableInteractionSource,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    hold: HoldToConfirmSpec? = null,
) {
    val isLoaderInline = isLoading && loadingText != null
    val isIconOnly = text == null && !isLoaderInline
    val shouldShowLoader = isLoading || iconStart == null && iconEnd == null && text == null
    val colorTokens = variant.tokens()
    val sizeTokens = size.tokens()
    val isFocused by interactionSource.collectIsFocusedAsState()

    val hasEnabledAppearance = isEnabled && !isDimmed
    val disabledAlpha = if (hasEnabledAppearance) 1f else colorTokens.disabledAlpha
    val backgroundColor =
        if (hasEnabledAppearance) colorTokens.backgroundColor else colorTokens.disabledBackgroundColor
    val accessibilityLabel = resolveAccessibilityLabel(
        description = contentDescription,
        isLoaderOverlay = shouldShowLoader && !isLoaderInline,
        text = text,
    )
    val loadingStateDescription = if (isLoading) stringResourceSafe(R.string.common_in_progress) else null

    TangemSurface(
        modifier = modifier
            .then(hold.shakeModifier())
            .buttonSemantics(
                isEnabled = isEnabled,
                label = accessibilityLabel,
                stateDescription = loadingStateDescription,
                hold = hold,
            )
            .conditional(isFocused) {
                border(width = 2.dp, color = colorTokens.focusRingColor, shape = CircleShape)
            }
            .alpha(disabledAlpha)
            .then(hold.chromeModifier(backgroundColor, isEnabled, interactionSource)),
        onClick = onClick,
        onLongClick = onLongClick,
        enabled = isEnabled,
        color = if (hold != null) Color.Transparent else backgroundColor,
        border = colorTokens.defaultBorderColor?.let { BorderStroke(width = 1.dp, color = it) },
        shape = CircleShape,
        interactionSource = interactionSource,
        isMaterial = variant == TangemButton.Variant.Material,
    ) {
        TangemButtonInternal(
            isIconOnly = isIconOnly,
            isEnabled = hasEnabledAppearance,
            isLoading = shouldShowLoader,
            isLoaderInline = isLoaderInline,
            iconStart = iconStart,
            iconEnd = iconEnd,
            text = if (isLoaderInline) loadingText else text,
            hint = hold.visibleHint(text),
            colorTokens = colorTokens,
            sizeTokens = sizeTokens,
        )
    }
}

private fun HoldToConfirmSpec?.shakeModifier(): Modifier = if (this == null) Modifier else Modifier.holdShake(state)

private fun HoldToConfirmSpec?.chromeModifier(
    backgroundColor: Color,
    isEnabled: Boolean,
    interactionSource: MutableInteractionSource,
): Modifier = if (this == null) {
    Modifier
} else {
    Modifier.holdChrome(
        hold = this,
        backgroundColor = backgroundColor,
        isEnabled = isEnabled,
        interactionSource = interactionSource,
    )
}

/** The hold hint while it's due on screen; icon-only buttons have no label to swap, so never get one. */
private fun HoldToConfirmSpec?.visibleHint(text: TextReference?): TextReference? =
    this?.hint?.takeIf { state.isHintVisible && text != null }

private fun Modifier.buttonSemantics(
    isEnabled: Boolean,
    label: String?,
    stateDescription: String?,
    hold: HoldToConfirmSpec?,
): Modifier = semantics(mergeDescendants = true) {
    role = Role.Button
    if (!isEnabled) disabled()
    label?.let { contentDescription = it }
    stateDescription?.let { this.stateDescription = it }
    if (hold?.isActionEnabled == true) {
        onClick(
            action = {
                hold.onConfirm()
                true
            },
        )
    }
}

/**
 * While the centered loader covers the content, the label is drawn fully transparent and Compose drops
 * it from the accessibility tree, so it is restored as the content description. An inline loading
 * message stays visible and is read on its own — labelling it again would make TalkBack say it twice.
 */
@Composable
private fun resolveAccessibilityLabel(description: String?, isLoaderOverlay: Boolean, text: TextReference?): String? {
    if (description != null) return description
    return if (isLoaderOverlay) text?.resolveReference() else null
}

/**
 * Inner content of [TangemButton]: an icon-text-icon row with a cross-fading loader overlay. With
 * [isLoaderInline] the loader takes the trailing icon slot instead, after the loading message.
 *
 * Designed to be hosted inside a [com.tangem.core.ui.ds2.surface.TangemSurface] which owns sizing,
 * shape, color, border and click handling. This composable only renders the content.
 */
@Suppress("LongParameterList")
@Composable
internal fun TangemButtonInternal(
    isIconOnly: Boolean,
    isEnabled: Boolean,
    isLoading: Boolean,
    isLoaderInline: Boolean,
    iconStart: TangemIconUM?,
    iconEnd: TangemIconUM?,
    text: TextReference?,
    colorTokens: ColorTokens,
    sizeTokens: SizeTokens,
    modifier: Modifier = Modifier,
    hint: TextReference? = null,
) {
    val resolvedIconStart = iconStart?.resolveTint(colorTokens, isEnabled)
    val resolvedIconEnd = iconEnd?.resolveTint(colorTokens, isEnabled)

    val isLoaderOverlay = isLoading && !isLoaderInline
    val contentAlpha by animateFloatAsState(if (isLoaderOverlay) 0f else 1f, label = "contentAlpha")
    val loaderAlpha by animateFloatAsState(if (isLoaderOverlay) 1f else 0f, label = "loaderAlpha")
    val loaderColor = if (isEnabled) colorTokens.iconTint else colorTokens.disabledIconTint

    // Animated rather than switched, so the pill follows its slots when a label comes or goes. Fixing the
    // icon-only width instead would snap the surface while the slots are still animating.
    val minContainerWidth by animateDpAsState(
        targetValue = if (isIconOnly) sizeTokens.minSizeIconOnly else sizeTokens.minWidth,
        animationSpec = TangemAnimationSpec.Width,
        label = "minContainerWidth",
    )

    Box(
        modifier = modifier
            .testTag(BaseButtonTestTags.BUTTON)
            .height(sizeTokens.minHeight)
            .widthIn(min = minContainerWidth),
        contentAlignment = Alignment.Center,
    ) {
        ContentRow(
            modifier = Modifier
                .alpha(contentAlpha)
                .padding(
                    horizontal = sizeTokens.containerHorizontalPadding,
                    vertical = sizeTokens.containerVerticalPadding,
                ),
            isEnabled = isEnabled,
            isLoaderInline = isLoaderInline,
            loaderColor = loaderColor,
            iconStart = resolvedIconStart,
            iconEnd = resolvedIconEnd,
            text = text,
            hint = hint,
            colorTokens = colorTokens,
            sizeTokens = sizeTokens,
        )

        if (loaderAlpha > 0f) {
            TangemLoader(
                modifier = Modifier
                    .align(Alignment.Center)
                    .alpha(loaderAlpha),
                color = loaderColor,
            )
        }
    }
}

/**
 * Row of `[iconStart] [text] [iconEnd]` where each slot animates in/out independently. With
 * [isLoaderInline] the end slot shows the loader and the start slot is hidden.
 *
 * Last non-null values are cached so that `AnimatedVisibility` exit transitions still have content
 * to render once the caller flips a slot back to `null`.
 */
@Suppress("LongParameterList")
@Composable
private fun ContentRow(
    isEnabled: Boolean,
    isLoaderInline: Boolean,
    loaderColor: Color,
    iconStart: TangemIconUM?,
    iconEnd: TangemIconUM?,
    text: TextReference?,
    hint: TextReference?,
    colorTokens: ColorTokens,
    sizeTokens: SizeTokens,
    modifier: Modifier = Modifier,
) {
    val displayedIconStart = rememberLastNonNull(iconStart)
    val displayedIconEnd = rememberLastNonNull(iconEnd)
    val displayedText = rememberLastNonNull(text)
    val displayedHint = rememberLastNonNull(hint)

    Layout(
        modifier = modifier,
        measurePolicy = ContentRowMeasurePolicy,
        content = {
            Box(Modifier.layoutId(ContentSlot.IconStart)) {
                AnimatedVisibility(
                    visible = iconStart != null && !isLoaderInline,
                    enter = TangemTransition.SlotEnterHorizontally,
                    exit = TangemTransition.SlotExitHorizontally,
                ) {
                    displayedIconStart?.let { icon ->
                        TangemIcon(
                            modifier = Modifier.size(sizeTokens.iconSize),
                            tangemIconUM = icon,
                        )
                    }
                }
            }
            Box(Modifier.layoutId(ContentSlot.Label)) {
                AnimatedVisibility(
                    visible = text != null,
                    enter = TangemTransition.SlotEnterHorizontally,
                    exit = TangemTransition.SlotExitHorizontally,
                ) {
                    displayedText?.let { textRef ->
                        AnimatedContent(
                            targetState = hint != null,
                            transitionSpec = { labelHintCrossfade(isToHint = targetState) },
                            contentAlignment = Alignment.Center,
                            label = "labelHint",
                        ) { isHint ->
                            ButtonLabel(
                                text = if (isHint) displayedHint ?: textRef else textRef,
                                isEnabled = isEnabled,
                                colorTokens = colorTokens,
                                sizeTokens = sizeTokens,
                            )
                        }
                    }
                }
            }
            Box(Modifier.layoutId(ContentSlot.IconEnd)) {
                AnimatedVisibility(
                    visible = iconEnd != null || isLoaderInline,
                    enter = TangemTransition.SlotEnterHorizontally,
                    exit = TangemTransition.SlotExitHorizontally,
                ) {
                    if (isLoaderInline) {
                        TangemLoader(color = loaderColor, size = sizeTokens.loaderSize)
                    } else {
                        displayedIconEnd?.let { icon ->
                            TangemIcon(
                                modifier = Modifier.size(sizeTokens.iconSize),
                                tangemIconUM = icon,
                            )
                        }
                    }
                }
            }
        },
    )
}

private enum class ContentSlot { IconStart, Label, IconEnd }

/**
 * Lays the slots out in a row, centered vertically. The icons are measured first and the label gets the
 * width that is left, so a long label ellipsizes instead of pushing an icon out. A `weight` can't do this:
 * under an unbounded width (a button in a horizontally scrolling row) `Row` hands weighted children zero.
 */
private object ContentRowMeasurePolicy : MeasurePolicy {

    override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        val slotConstraints = constraints.copy(minWidth = 0, minHeight = 0)
        val iconStart = measurables.slot(ContentSlot.IconStart).measure(slotConstraints)
        val iconEnd = measurables.slot(ContentSlot.IconEnd).measure(slotConstraints)
        val labelMaxWidth = labelMaxWidth(
            maxWidth = constraints.maxWidth,
            hasBoundedWidth = constraints.hasBoundedWidth,
            iconsWidth = iconStart.width + iconEnd.width,
        )
        val label = measurables.slot(ContentSlot.Label).measure(slotConstraints.copy(maxWidth = labelMaxWidth))
        val placeables = listOf(iconStart, label, iconEnd)
        val width = constraints.constrainWidth(placeables.sumOf { it.width })
        val height = constraints.constrainHeight(placeables.maxOf { it.height })
        return layout(width, height) {
            var x = 0
            placeables.forEach { placeable ->
                placeable.placeRelative(x = x, y = (height - placeable.height) / 2)
                x += placeable.width
            }
        }
    }

    private fun List<Measurable>.slot(slot: ContentSlot): Measurable = first { it.layoutId == slot }
}

internal fun labelMaxWidth(maxWidth: Int, hasBoundedWidth: Boolean, iconsWidth: Int): Int =
    if (hasBoundedWidth) (maxWidth - iconsWidth).coerceAtLeast(0) else Constraints.Infinity

/**
 * Hold hint ↔ label swap from the Figma "Hold and release" animation: a synced crossfade — the
 * outgoing text fades out while the incoming one fades in over the same [HINT_FADE_MS], and the
 * hugging width follows — ease in towards the hint, ease out back to the label.
 */
private fun labelHintCrossfade(isToHint: Boolean): ContentTransform {
    val spec = tween<Float>(HINT_FADE_MS, easing = if (isToHint) EaseIn else EaseOut)
    return ContentTransform(
        targetContentEnter = fadeIn(spec),
        initialContentExit = fadeOut(spec),
        sizeTransform = SizeTransform(clip = false) { _, _ ->
            tween(HINT_FADE_MS, easing = if (isToHint) EaseIn else EaseOut)
        },
    )
}

@Composable
private fun ButtonLabel(text: TextReference, isEnabled: Boolean, colorTokens: ColorTokens, sizeTokens: SizeTokens) {
    CompositionLocalProvider(LocalDensity provides cappedFontScaleDensity()) {
        Text(
            modifier = Modifier
                .padding(horizontal = sizeTokens.textPadding)
                .wrapContentHeight(unbounded = true)
                .testTag(BaseButtonTestTags.TEXT),
            text = text.resolveReference(),
            textAlign = TextAlign.Center,
            color = if (isEnabled) colorTokens.textColor else colorTokens.disabledTextColor,
            style = sizeTokens.textStyle.copy(
                platformStyle = PlatformTextStyle(includeFontPadding = false),
                lineHeightStyle = LineHeightStyle(
                    alignment = LineHeightStyle.Alignment.Center,
                    trim = LineHeightStyle.Trim.Both,
                ),
            ),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            autoSize = TextAutoSize.StepBased(
                minFontSize = TangemTheme.typography3.caption.medium.fontSize,
                maxFontSize = sizeTokens.textStyle.fontSize,
            ),
        )
    }
}

/**
 * Returns a [Density] derived from [LocalDensity] with [Density.fontScale] capped at
 * [MAX_BUTTON_FONT_SCALE]. The button's height is fixed by design tokens, so unbounded user font
 * scales would clip the label vertically; capping the scale keeps the text visible while still
 * honoring user preferences up to a point. When the user's scale is already within the cap, the
 * current [LocalDensity] is returned unchanged.
 */
@Composable
private fun cappedFontScaleDensity(): Density {
    val baseDensity = LocalDensity.current
    return remember(baseDensity.density, baseDensity.fontScale) {
        if (baseDensity.fontScale <= MAX_BUTTON_FONT_SCALE) {
            baseDensity
        } else {
            Density(density = baseDensity.density, fontScale = MAX_BUTTON_FONT_SCALE)
        }
    }
}

private const val MAX_BUTTON_FONT_SCALE = 1.3f

/**
 * Forces the variant's icon color (or its disabled variant when [isEnabled] is `false`) onto
 * [TangemIconUM.Icon] — the button's variant always drives icon color, so any caller-supplied
 * tint is overridden. Other icon types pass through unchanged.
 *
 * Note: we cannot honor a caller-supplied tint conditionally, because [TangemIconUM.Icon]'s
 * convenience constructor defaults `tint` to a non-null `ColorReference2`, making "no tint
 * supplied" indistinguishable from "tint explicitly set" at the call site.
 */
@Composable
private fun TangemIconUM.resolveTint(colorTokens: ColorTokens, isEnabled: Boolean): TangemIconUM {
    return when (this) {
        is TangemIconUM.Icon -> copy(
            tint = ColorReference2 {
                if (isEnabled) colorTokens.iconTint else colorTokens.disabledIconTint
            },
        )
        else -> this
    }
}

/** Resolved per-variant colors used by [TangemButton]. */
internal data class ColorTokens(
    val backgroundColor: Color,
    val textColor: Color,
    val iconTint: Color,
    val disabledBackgroundColor: Color,
    val disabledTextColor: Color,
    val disabledIconTint: Color,
    val focusRingColor: Color,
    val disabledAlpha: Float = 1f,
    val defaultBorderColor: Color? = null,
)

@Suppress("LongMethod")
@Composable
@ReadOnlyComposable
internal fun TangemButton.Variant.tokens(): ColorTokens {
    return when (this) {
        TangemButton.Variant.Brand -> ColorTokens(
            backgroundColor = TangemTheme.colors3.bg.brand,
            textColor = TangemTheme.colors3.text.staticDark.primary,
            iconTint = TangemTheme.colors3.icon.staticDark.primary,
            disabledBackgroundColor = TangemTheme.colors3.bg.disabled,
            disabledTextColor = TangemTheme.colors3.text.tertiary,
            disabledIconTint = TangemTheme.colors3.icon.tertiary,
            focusRingColor = TangemTheme.colors3.interaction.focusRing.default,
        )
        TangemButton.Variant.Primary -> ColorTokens(
            backgroundColor = TangemTheme.colors3.bg.inverse,
            textColor = TangemTheme.colors3.text.inverse.primary,
            iconTint = TangemTheme.colors3.icon.inverse.primary,
            disabledBackgroundColor = TangemTheme.colors3.bg.disabled,
            disabledTextColor = TangemTheme.colors3.text.tertiary,
            disabledIconTint = TangemTheme.colors3.icon.tertiary,
            focusRingColor = TangemTheme.colors3.interaction.focusRing.brand,
        )
        TangemButton.Variant.Secondary -> ColorTokens(
            backgroundColor = TangemTheme.colors3.bg.transparent.primary,
            textColor = TangemTheme.colors3.text.primary,
            iconTint = TangemTheme.colors3.icon.primary,
            disabledBackgroundColor = TangemTheme.colors3.bg.transparent.primary,
            disabledTextColor = TangemTheme.colors3.text.primary,
            disabledIconTint = TangemTheme.colors3.icon.primary,
            focusRingColor = TangemTheme.colors3.interaction.focusRing.brand,
            disabledAlpha = 0.4f,
        )
        TangemButton.Variant.SecondaryError -> ColorTokens(
            backgroundColor = TangemTheme.colors3.bg.status.errorSubtle,
            textColor = TangemTheme.colors3.text.accent.red,
            iconTint = TangemTheme.colors3.icon.accent.red,
            disabledBackgroundColor = TangemTheme.colors3.bg.status.errorSubtle,
            disabledTextColor = TangemTheme.colors3.text.accent.red,
            disabledIconTint = TangemTheme.colors3.icon.accent.red,
            focusRingColor = TangemTheme.colors3.interaction.focusRing.brand,
            disabledAlpha = 0.4f,
        )
        TangemButton.Variant.SecondaryInfo -> ColorTokens(
            backgroundColor = TangemTheme.colors3.bg.status.infoSubtle,
            textColor = TangemTheme.colors3.text.accent.blue,
            iconTint = TangemTheme.colors3.icon.accent.blue,
            disabledBackgroundColor = TangemTheme.colors3.bg.status.infoSubtle,
            disabledTextColor = TangemTheme.colors3.text.accent.blue,
            disabledIconTint = TangemTheme.colors3.icon.accent.blue,
            focusRingColor = TangemTheme.colors3.interaction.focusRing.brand,
            disabledAlpha = 0.4f,
        )
        TangemButton.Variant.Material -> ColorTokens(
            // Background is the haze fill (FILL/MATERIAL) rendered by TangemSurface when isMaterial = true;
            // this slot is unused in that path.
            backgroundColor = Color.Transparent,
            textColor = TangemTheme.colors3.text.primary,
            iconTint = TangemTheme.colors3.icon.primary,
            disabledBackgroundColor = Color.Transparent,
            disabledTextColor = TangemTheme.colors3.text.tertiary,
            disabledIconTint = TangemTheme.colors3.icon.tertiary,
            focusRingColor = TangemTheme.colors3.interaction.focusRing.brand,
        )
        TangemButton.Variant.Success -> ColorTokens(
            backgroundColor = TangemTheme.colors3.bg.status.success,
            textColor = TangemTheme.colors3.text.staticDark.primary,
            iconTint = TangemTheme.colors3.icon.staticDark.primary,
            disabledBackgroundColor = TangemTheme.colors3.bg.status.success,
            disabledTextColor = TangemTheme.colors3.text.staticDark.primary,
            disabledIconTint = TangemTheme.colors3.icon.staticDark.primary,
            focusRingColor = TangemTheme.colors3.interaction.focusRing.default,
            disabledAlpha = 0.4f,
        )
        TangemButton.Variant.Outline -> ColorTokens(
            backgroundColor = Color.Transparent,
            textColor = TangemTheme.colors3.text.primary,
            iconTint = TangemTheme.colors3.icon.primary,
            disabledBackgroundColor = Color.Transparent,
            disabledTextColor = TangemTheme.colors3.text.primary,
            disabledIconTint = TangemTheme.colors3.icon.primary,
            focusRingColor = TangemTheme.colors3.interaction.focusRing.brand,
            disabledAlpha = 0.4f,
            defaultBorderColor = TangemTheme.colors3.border.secondary,
        )
        TangemButton.Variant.Ghost -> ColorTokens(
            backgroundColor = Color.Transparent,
            textColor = TangemTheme.colors3.text.primary,
            iconTint = TangemTheme.colors3.icon.primary,
            disabledBackgroundColor = Color.Transparent,
            disabledTextColor = TangemTheme.colors3.text.primary,
            disabledIconTint = TangemTheme.colors3.icon.primary,
            focusRingColor = TangemTheme.colors3.interaction.focusRing.brand,
            disabledAlpha = 0.4f,
        )
    }
}

/** Resolved per-size dimensions used by [TangemButton]. */
internal data class SizeTokens(
    val minHeight: Dp,
    val minWidth: Dp,
    val minSizeIconOnly: Dp,
    val textPadding: Dp,
    val textStyle: TextStyle,
    val containerHorizontalPadding: Dp,
    val containerVerticalPadding: Dp,
    val iconSize: Dp,
    val loaderSize: TangemLoaderSize,
)

@Suppress("LongMethod")
@Composable
@ReadOnlyComposable
internal fun TangemButton.Size.tokens(): SizeTokens {
    return when (this) {
        TangemButton.Size.X14 -> SizeTokens(
            minHeight = 56.dp,
            minWidth = 88.dp,
            minSizeIconOnly = 56.dp,
            textPadding = 8.dp,
            textStyle = TangemTheme.typography3.body.medium,
            containerHorizontalPadding = 16.dp,
            containerVerticalPadding = 16.dp,
            iconSize = 24.dp,
            loaderSize = TangemLoaderSize.X24,
        )
        TangemButton.Size.X12 -> SizeTokens(
            minHeight = 48.dp,
            minWidth = 80.dp,
            minSizeIconOnly = 48.dp,
            textPadding = 8.dp,
            textStyle = TangemTheme.typography3.body.medium,
            containerHorizontalPadding = 12.dp,
            containerVerticalPadding = 12.dp,
            iconSize = 24.dp,
            loaderSize = TangemLoaderSize.X24,
        )
        TangemButton.Size.X11 -> SizeTokens(
            minHeight = 44.dp,
            minWidth = 72.dp,
            minSizeIconOnly = 44.dp,
            textPadding = 6.dp,
            textStyle = TangemTheme.typography3.body.medium,
            containerHorizontalPadding = 12.dp,
            containerVerticalPadding = 12.dp,
            iconSize = 20.dp,
            loaderSize = TangemLoaderSize.X20,
        )
        TangemButton.Size.X10 -> SizeTokens(
            minHeight = 40.dp,
            minWidth = 64.dp,
            minSizeIconOnly = 40.dp,
            textPadding = 6.dp,
            textStyle = TangemTheme.typography3.body.medium,
            containerHorizontalPadding = 10.dp,
            containerVerticalPadding = 10.dp,
            iconSize = 20.dp,
            loaderSize = TangemLoaderSize.X20,
        )
        TangemButton.Size.X9 -> SizeTokens(
            minHeight = 36.dp,
            minWidth = 56.dp,
            minSizeIconOnly = 36.dp,
            textPadding = 6.dp,
            textStyle = TangemTheme.typography3.body.medium,
            containerHorizontalPadding = 8.dp,
            containerVerticalPadding = 8.dp,
            iconSize = 20.dp,
            loaderSize = TangemLoaderSize.X20,
        )
        TangemButton.Size.X8 -> SizeTokens(
            minHeight = 32.dp,
            minWidth = 48.dp,
            minSizeIconOnly = 32.dp,
            textPadding = 6.dp,
            textStyle = TangemTheme.typography3.body.medium,
            containerHorizontalPadding = 6.dp,
            containerVerticalPadding = 6.dp,
            iconSize = 20.dp,
            loaderSize = TangemLoaderSize.X20,
        )
        TangemButton.Size.X7 -> SizeTokens(
            minHeight = 28.dp,
            minWidth = 40.dp,
            minSizeIconOnly = 28.dp,
            textPadding = 4.dp,
            textStyle = TangemTheme.typography3.subheading.medium,
            containerHorizontalPadding = 6.dp,
            containerVerticalPadding = 4.dp,
            iconSize = 16.dp,
            loaderSize = TangemLoaderSize.X16,
        )
    }
}