package com.tangem.features.tokenreceive.ui

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.tangem.core.ui.components.currency.icon.CurrencyIcon
import com.tangem.core.ui.components.currency.icon.CurrencyIconState
import com.tangem.core.ui.ds.image.TangemIconUM
import com.tangem.core.ui.ds2.badge.TangemBadge
import com.tangem.core.ui.ds2.button.TangemButton
import com.tangem.core.ui.ds2.glowring.TangemGlowRing
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resolveReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.haptic.TangemHapticEffect
import com.tangem.core.ui.res.LocalHapticManager
import com.tangem.core.ui.res.LocalIsInDarkTheme
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemeRedesign
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_arrow_split_top_16
import com.tangem.core.ui.res.generated.icons.ic_copy_16
import com.tangem.features.tokenreceive.entity.ReceiveExtrasHint
import com.tangem.features.tokenreceive.entity.receiveAddressDimmedRange
import com.tangem.features.tokenreceive.impl.R
import com.tangem.features.tokenreceive.ui.state.ReceiveAddressUM
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Suppress("MagicNumber")
@Composable
internal fun rememberNoticeReveal(): () -> Float {
    val reveal = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        val revealDelayMillis = 350L
        val revealDurationMillis = 500
        val revealEasing = CubicBezierEasing(a = 0.8f, b = 0f, c = 0.2f, d = 1f)
        delay(revealDelayMillis)
        reveal.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = revealDurationMillis, easing = revealEasing),
        )
    }
    return remember(reveal) { { reveal.value } }
}

@Suppress("LongParameterList")
@Composable
internal fun ReceiveAddressCard(
    address: ReceiveAddressUM,
    iconState: CurrencyIconState,
    extrasHint: ReceiveExtrasHint,
    networkNotice: TextReference,
    reveal: () -> Float,
    onCopyEnsClick: () -> Unit,
    modifier: Modifier = Modifier,
    pressDelayMillis: Long = 0L,
) {
    val squeeze = rememberSqueezeState()

    CardWithNotice(
        reveal = reveal,
        modifier = modifier.graphicsLayer {
            scaleX = squeeze.scale
            scaleY = squeeze.scale
        },
        plate = {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp, bottomEnd = 28.dp, bottomStart = 28.dp))
                    .background(TangemTheme.colors3.bg.status.infoSubtle),
            ) {
                TangemGlowRing(
                    modifier = Modifier
                        .matchParentSize()
                        .graphicsLayer { alpha = reveal() },
                    variant = TangemGlowRing.Variant.Info,
                    cornerRadius = 28.dp,
                )
            }
        },
        notice = {
            Text(
                text = networkNotice.resolveReference(),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                style = TangemTheme.typography3.caption.medium,
                color = TangemTheme.colors3.text.status.info,
                textAlign = TextAlign.Center,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        },
        card = {
            CardFace(
                address = address,
                iconState = iconState,
                extrasHint = extrasHint,
                squeeze = squeeze,
                pressDelayMillis = pressDelayMillis,
                onCopyEnsClick = onCopyEnsClick,
            )
        },
    )
}

@Suppress("LongParameterList")
@Composable
private fun CardFace(
    address: ReceiveAddressUM,
    iconState: CurrencyIconState,
    extrasHint: ReceiveExtrasHint,
    squeeze: SqueezeState,
    pressDelayMillis: Long,
    onCopyEnsClick: () -> Unit,
) {
    val ensName = address.ensName
    Column(
        modifier = Modifier
            .width(274.dp)
            .background(TangemTheme.colors3.icon.staticDark, RoundedCornerShape(32.dp)),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(32.dp))
                .squeezeClick(state = squeeze, pressDelayMillis = pressDelayMillis, onClick = address.onCopyClick)
                .padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = if (ensName != null) 8.dp else 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f),
                contentAlignment = Alignment.Center,
            ) {
                ReceiveQrCode(
                    content = address.value,
                    color = TangemTheme.colors3.icon.staticLight,
                    modifier = Modifier.matchParentSize(),
                )
                CurrencyIcon(
                    state = iconState,
                    iconSize = 56.dp,
                    networkBadgeSize = 20.dp,
                    networkBadgeBackground = TangemTheme.colors3.icon.staticDark,
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = styledAddress(address.value),
                    modifier = Modifier.fillMaxWidth(),
                    style = TangemTheme.typography3.subheading.medium,
                    textAlign = TextAlign.Center,
                )
                ExtrasHintBadge(extrasHint)
                AddressLabelBadge(address)
            }
        }
        if (ensName != null) EnsButton(ensName = ensName, onCopyClick = onCopyEnsClick)
    }
}

@Composable
private fun EnsButton(ensName: String, onCopyClick: () -> Unit) {
    val hapticManager = LocalHapticManager.current
    LightPalette {
        TangemButton(
            text = stringReference(ensName),
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            variant = TangemButton.Variant.Secondary,
            size = TangemButton.Size.X7,
            iconEnd = TangemIconUM.Icon(Icons.ic_copy_16),
            onClick = {
                hapticManager.perform(TangemHapticEffect.View.LongPress)
                onCopyClick()
            },
        )
    }
}

@Composable
private fun ExtrasHintBadge(extrasHint: ReceiveExtrasHint) {
    val text = when (extrasHint) {
        ReceiveExtrasHint.None -> return
        ReceiveExtrasHint.NoMemo -> R.string.receive_bottom_sheet_no_memo_required_message
        ReceiveExtrasHint.NoTag -> R.string.receive_no_tag_required
    }
    LightPalette {
        TangemBadge(
            text = resourceReference(text),
            size = TangemBadge.Size.X6,
            status = TangemBadge.Status.Warning,
        )
    }
}

@Composable
private fun AddressLabelBadge(address: ReceiveAddressUM) {
    val label = address.label ?: return
    LightPalette {
        TangemBadge(
            text = label,
            size = TangemBadge.Size.X6,
            status = if (address.isDynamic) TangemBadge.Status.Info else TangemBadge.Status.Neutral,
            iconStart = if (address.isDynamic) TangemIconUM.Icon(Icons.ic_arrow_split_top_16) else null,
        )
    }
}

@Composable
private fun LightPalette(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalIsInDarkTheme provides false) {
        TangemThemeRedesign(content = content)
    }
}

@Composable
private fun styledAddress(address: String): AnnotatedString {
    val primary = TangemTheme.colors3.text.staticLight.primary
    val secondary = TangemTheme.colors3.text.staticLight.secondary
    return remember(address, primary, secondary) {
        val dimmed = receiveAddressDimmedRange(address)
        if (dimmed == null) {
            AnnotatedString(text = address, spanStyle = SpanStyle(color = primary))
        } else {
            buildAnnotatedString {
                withStyle(SpanStyle(color = primary)) { append(address.substring(0, dimmed.first)) }
                withStyle(SpanStyle(color = secondary)) { append(address.substring(dimmed)) }
                withStyle(SpanStyle(color = primary)) { append(address.substring(dimmed.last + 1)) }
            }
        }
    }
}

@Suppress("MagicNumber")
@Composable
private fun CardWithNotice(
    reveal: () -> Float,
    modifier: Modifier = Modifier,
    plate: @Composable () -> Unit,
    notice: @Composable () -> Unit,
    card: @Composable () -> Unit,
) {
    Layout(contents = listOf(plate, notice, card), modifier = modifier) { measurables, constraints ->
        val (plateMeasurable, noticeMeasurable, cardMeasurable) = measurables.map { it.single() }
        val cardPlaceable = cardMeasurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
        val noticePlaceable = noticeMeasurable.measure(Constraints.fixedWidth(cardPlaceable.width))
        val platePlaceable = plateMeasurable.measure(
            Constraints.fixed(width = cardPlaceable.width, height = cardPlaceable.height),
        )
        val noticeHeight = noticePlaceable.height.toFloat()

        layout(width = cardPlaceable.width, height = cardPlaceable.height + noticePlaceable.height) {
            val hiddenOffset = { (1f - reveal()) * noticeHeight / 2 }
            val plateOffset = { hiddenOffset() + reveal() * noticeHeight }
            platePlaceable.placeRelativeWithLayer(x = 0, y = 0) {
                translationY = plateOffset()
                val plateHiddenScale = 0.96f
                val scale = lerp(start = plateHiddenScale, stop = 1f, fraction = reveal())
                scaleX = scale
                scaleY = scale
            }
            noticePlaceable.placeRelativeWithLayer(x = 0, y = cardPlaceable.height - noticePlaceable.height) {
                translationY = plateOffset()
                alpha = reveal().coerceIn(0f, 1f)
            }
            cardPlaceable.placeRelativeWithLayer(x = 0, y = 0) {
                translationY = hiddenOffset()
            }
        }
    }
}

@Suppress("MagicNumber")
@Stable
private class SqueezeState(private val animatable: Animatable<Float, *>) {
    val scale: Float get() = animatable.value

    suspend fun press() {
        val squeezeScale = 0.97f
        val squeezeIn = spring<Float>(dampingRatio = 0.7f, stiffness = 815f)
        animatable.animateTo(targetValue = squeezeScale, animationSpec = squeezeIn)
    }

    suspend fun release() {
        val squeezeOut = spring<Float>(dampingRatio = 0.48f, stiffness = 273f)
        animatable.animateTo(targetValue = 1f, animationSpec = squeezeOut)
    }
}

@Composable
private fun rememberSqueezeState(): SqueezeState = remember { SqueezeState(Animatable(1f)) }

@Suppress("MagicNumber")
@Composable
private fun Modifier.squeezeClick(state: SqueezeState, pressDelayMillis: Long, onClick: () -> Unit): Modifier {
    val scope = rememberCoroutineScope()
    val hapticManager = LocalHapticManager.current
    val currentOnClick by rememberUpdatedState(onClick)
    return this
        .pointerInput(state) {
            detectTapGestures(
                onPress = {
                    val pressedAt = SystemClock.uptimeMillis()
                    val squeeze = scope.launch {
                        delay(pressDelayMillis)
                        state.press()
                    }
                    val isReleased = tryAwaitRelease()
                    scope.launch {
                        if (isReleased) {
                            val squeezeMinHoldMillis = 120L
                            delay(squeezeMinHoldMillis - (SystemClock.uptimeMillis() - pressedAt))
                        }
                        squeeze.cancel()
                        state.release()
                    }
                },
                onTap = {
                    hapticManager.perform(TangemHapticEffect.View.LongPress)
                    currentOnClick()
                },
            )
        }
        .semantics {
            role = Role.Button
            onClick {
                currentOnClick()
                true
            }
        }
}