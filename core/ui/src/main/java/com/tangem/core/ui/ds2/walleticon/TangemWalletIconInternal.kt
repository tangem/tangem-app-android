@file:Suppress("MagicNumber")

package com.tangem.core.ui.ds2.walleticon

import androidx.compose.foundation.Image
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.group
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_cloud_16_filled
import com.tangem.core.ui.res.generated.icons.ic_cloud_20_filled
import com.tangem.core.ui.res.generated.icons.ic_cloud_24_filled

private const val INNER_BORDER_STROKE_WIDTH = 2f

@Immutable
private data class WalletIconSizeTokens(
    val size: Dp,
    val card: DpSize,
    val cardEdge: DpSize,
    val ringWithCard: DpSize,
    val letter: DpSize,
    val cloud: ImageVector,
)

private fun TangemWalletIcon.Size.tokens(): WalletIconSizeTokens = when (this) {
    TangemWalletIcon.Size.X16 -> WalletIconSizeTokens(
        size = 16.dp,
        card = DpSize(12.dp, 9.dp),
        cardEdge = DpSize(2.dp, 9.dp),
        ringWithCard = DpSize(13.dp, 10.5.dp),
        letter = DpSize(3.dp, 4.dp),
        cloud = Icons.ic_cloud_16_filled,
    )
    TangemWalletIcon.Size.X20 -> WalletIconSizeTokens(
        size = 20.dp,
        card = DpSize(15.dp, 11.25.dp),
        cardEdge = DpSize(2.5.dp, 11.25.dp),
        ringWithCard = DpSize(16.25.dp, 13.125.dp),
        letter = DpSize(3.75.dp, 5.dp),
        cloud = Icons.ic_cloud_20_filled,
    )
    TangemWalletIcon.Size.X24 -> WalletIconSizeTokens(
        size = 24.dp,
        card = DpSize(18.dp, 13.5.dp),
        cardEdge = DpSize(3.dp, 13.5.dp),
        ringWithCard = DpSize(19.5.dp, 15.75.dp),
        letter = DpSize(4.5.dp, 6.dp),
        cloud = Icons.ic_cloud_24_filled,
    )
}

@Immutable
private data class WalletIconColors(val neutral: Color, val border: Color, val letter: Color) {
    fun fill(color: Color): Color = color.takeOrElse { neutral }
}

@Composable
internal fun TangemWalletIconContent(
    state: TangemWalletIcon.UiState,
    size: TangemWalletIcon.Size,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
) {
    val tokens = size.tokens()
    val colors = WalletIconColors(
        neutral = TangemTheme.colors3.icon.accent.neutral,
        border = TangemTheme.colors3.border.tertiary,
        letter = TangemTheme.colors3.icon.staticDark.primary,
    )

    if (state is TangemWalletIcon.UiState.MobileWallet) {
        Icon(
            imageVector = tokens.cloud,
            contentDescription = contentDescription,
            tint = colors.neutral,
            modifier = modifier,
        )
        return
    }

    val imageVector = remember(state, size, colors) {
        ImageVector.Builder(
            defaultWidth = tokens.size,
            defaultHeight = tokens.size,
            viewportWidth = tokens.size.value,
            viewportHeight = tokens.size.value,
        ).apply {
            when (state) {
                is TangemWalletIcon.UiState.Card -> addCard(state, tokens, colors)
                is TangemWalletIcon.UiState.Ring -> addRing(
                    state = state,
                    size = size,
                    tokens = tokens,
                    colors = colors,
                )
                TangemWalletIcon.UiState.MobileWallet -> Unit
            }
        }.build()
    }
    Image(imageVector = imageVector, contentDescription = contentDescription, modifier = modifier)
}

private fun ImageVector.Builder.addCard(
    state: TangemWalletIcon.UiState.Card,
    tokens: WalletIconSizeTokens,
    colors: WalletIconColors,
) {
    val edgeColors = listOfNotNull(
        state.secondCardColor,
        state.thirdCardColor.takeIf { state.secondCardColor != null },
    )
    val groupWidth = tokens.card.width.value + edgeColors.size * tokens.cardEdge.width.value
    val startX = (tokens.size.value - groupWidth) / 2
    val top = (tokens.size.value - tokens.card.height.value) / 2

    addPart(
        path = card,
        x = startX,
        y = top,
        width = tokens.card.width,
        fill = colors.fill(state.color),
        border = colors.border,
    )
    edgeColors.forEachIndexed { index, color ->
        addPart(
            path = cardEdge,
            x = startX + tokens.card.width.value + index * tokens.cardEdge.width.value,
            y = top,
            width = tokens.cardEdge.width,
            fill = colors.fill(color),
            border = colors.border,
        )
    }
    if (state.isFallback) {
        addPart(
            path = letter,
            x = startX + (tokens.card.width.value - tokens.letter.width.value) / 2,
            y = (tokens.size.value - tokens.letter.height.value) / 2,
            width = tokens.letter.width,
            fill = colors.letter,
        )
    }
}

private fun ImageVector.Builder.addRing(
    state: TangemWalletIcon.UiState.Ring,
    size: TangemWalletIcon.Size,
    tokens: WalletIconSizeTokens,
    colors: WalletIconColors,
) {
    val cardColor = state.cardColor
    if (cardColor == null) {
        addPart(path = size.singleRing, x = 0f, y = 0f, width = tokens.size, fill = colors.fill(state.color))
        return
    }

    val secondCardColor = state.secondCardColor
    val edgeWidth = if (secondCardColor != null) tokens.cardEdge.width.value else 0f
    val startX = (tokens.size.value - tokens.ringWithCard.width.value - edgeWidth) / 2
    val top = (tokens.size.value - tokens.ringWithCard.height.value) / 2

    addPart(
        path = ringBesideCard,
        x = startX,
        y = top,
        width = tokens.ringWithCard.width,
        fill = colors.fill(state.color),
    )
    addPart(
        path = cardBesideRing,
        x = startX,
        y = top,
        width = tokens.ringWithCard.width,
        fill = colors.fill(cardColor),
        border = colors.border,
    )
    if (secondCardColor != null) {
        addPart(
            path = cardEdge,
            x = startX + tokens.ringWithCard.width.value,
            y = top,
            width = tokens.cardEdge.width,
            fill = colors.fill(secondCardColor),
            border = colors.border,
        )
    }
}

private fun ImageVector.Builder.addPart(
    path: WalletIconPath,
    x: Float,
    y: Float,
    width: Dp,
    fill: Color,
    border: Color? = null,
) {
    val scale = width.value / path.viewportWidth
    group(translationX = x, translationY = y, scaleX = scale, scaleY = scale) {
        addPath(pathData = path.nodes, pathFillType = path.fillType, fill = SolidColor(fill))
        if (border != null) {
            group(clipPathData = path.nodes) {
                addPath(
                    pathData = path.nodes,
                    stroke = SolidColor(border),
                    strokeLineWidth = INNER_BORDER_STROKE_WIDTH / scale,
                )
            }
        }
    }
}

private val TangemWalletIcon.Size.singleRing: WalletIconPath
    get() = when (this) {
        TangemWalletIcon.Size.X16 -> singleRing16
        TangemWalletIcon.Size.X20 -> singleRing20
        TangemWalletIcon.Size.X24 -> singleRing24
    }