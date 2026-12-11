package com.tangem.features.polymarket.impl.placeprediction.ui.components

import android.content.res.Configuration
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tangem.core.res.R
import com.tangem.core.ui.ds2.button.TangemButton
import com.tangem.core.ui.ds2.image.TangemIconUM
import com.tangem.core.ui.ds2.shimmers.TangemShimmer
import com.tangem.core.ui.ds2.surface.TangemSurface
import com.tangem.core.ui.extensions.appendStyled
import com.tangem.core.ui.extensions.orMaskWithStars
import com.tangem.core.ui.extensions.resolveAnnotatedReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringResourceSafe
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.features.polymarket.impl.common.formatPolymarketMoney
import com.tangem.features.polymarket.impl.common.formatPolymarketShares
import com.tangem.features.polymarket.impl.common.ui.PolymarketCardShape
import com.tangem.features.polymarket.impl.placeprediction.entity.AmountFractionUM
import com.tangem.features.polymarket.impl.placeprediction.entity.SellPositionUM
import com.tangem.features.polymarket.impl.placeprediction.entity.SharesProceedsUM
import com.tangem.features.polymarket.impl.placeprediction.entity.availableOrZero
import com.tangem.features.polymarket.impl.placeprediction.model.SharesCalculator
import com.tangem.utils.StringsSigns.DASH_SIGN
import java.math.BigDecimal
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_sign_minus_24
import com.tangem.core.ui.res.generated.icons.ic_sign_plus_24

@Composable
internal fun PredictionSharesBlock(
    selected: BigDecimal,
    position: SellPositionUM,
    proceeds: SharesProceedsUM,
    onAmountChange: (String) -> Unit,
    isBalanceHidden: Boolean,
    modifier: Modifier = Modifier,
    isEnabled: Boolean = true,
    isCalculatorDivided: Boolean = false,
) {
    TangemSurface(modifier = modifier, color = TangemTheme.colors3.bg.secondary, shape = PolymarketCardShape) {
        Column {
            ProceedsSection(
                selected = selected,
                position = position,
                proceeds = proceeds,
                isBalanceHidden = isBalanceHidden,
            )
            if (isCalculatorDivided) {
                HorizontalDivider(
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp),
                    color = TangemTheme.colors3.border.secondary,
                )
            }
            CalculatorRow(
                topPadding = if (isCalculatorDivided) 12.dp else 24.dp,
                selected = selected,
                position = position,
                isEnabled = isEnabled,
                onAmountChange = onAmountChange,
            )
        }
    }
}

private fun SellPositionUM.availableLabel(): String = when (this) {
    is SellPositionUM.Held -> available.formatPolymarketShares()
    SellPositionUM.Loading,
    SellPositionUM.NotHeld,
    SellPositionUM.Unreadable,
    -> DASH_SIGN
}

@Composable
private fun ProceedsSection(
    selected: BigDecimal,
    position: SellPositionUM,
    proceeds: SharesProceedsUM,
    isBalanceHidden: Boolean,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(top = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResourceSafe(R.string.prediction_close_you_will_receive),
            style = TangemTheme.typography3.caption.medium,
            color = TangemTheme.colors3.text.secondary,
        )
        ProceedsFigure(proceeds = proceeds)
        if (position is SellPositionUM.Loading) {
            TangemShimmer(
                modifier = Modifier
                    .padding(top = CAPTION_GAP)
                    .fillMaxWidth(fraction = SHIMMER_WIDTH_FRACTION),
                style = TangemTheme.typography3.caption.medium,
                textAlign = TextAlign.Center,
            )
        } else {
            Text(
                modifier = Modifier.padding(top = CAPTION_GAP),
                text = resourceReference(
                    id = R.string.prediction_close_selling_of,
                    formatArgs = wrappedList(
                        selected.formatPolymarketShares().emphasized(),
                        position.availableLabel().orMaskWithStars(isBalanceHidden).emphasized(),
                    ),
                ).resolveAnnotatedReference(),
                style = TangemTheme.typography3.caption.medium,
                color = TangemTheme.colors3.text.secondary,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
@ReadOnlyComposable
private fun String.emphasized(): AnnotatedString = buildAnnotatedString {
    appendStyled(
        text = this@emphasized,
        spanStyle = SpanStyle(color = TangemTheme.colors3.text.primary, fontWeight = FontWeight.SemiBold),
    )
}

@Composable
private fun ProceedsFigure(proceeds: SharesProceedsUM) {
    val figureStyle = TangemTheme.typography3.display.medium

    AnimatedContent(
        modifier = Modifier.padding(top = CAPTION_GAP),
        targetState = proceeds,
        transitionSpec = { fadeIn() togetherWith fadeOut() using null },
        contentAlignment = Alignment.Center,
        label = "proceedsFigure",
    ) { state ->
        when (state) {
            is SharesProceedsUM.Loading -> TangemShimmer(
                modifier = Modifier.fillMaxWidth(fraction = SHIMMER_WIDTH_FRACTION),
                style = figureStyle,
                textAlign = TextAlign.Center,
            )
            is SharesProceedsUM.Content -> Text(
                text = state.expected.formatPolymarketMoney(),
                style = figureStyle,
                color = TangemTheme.colors3.text.primary,
                textAlign = TextAlign.Center,
            )
            is SharesProceedsUM.Unavailable -> Text(
                text = DASH_SIGN,
                style = figureStyle,
                color = TangemTheme.colors3.text.tertiary,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun CalculatorRow(
    topPadding: Dp,
    selected: BigDecimal,
    position: SellPositionUM,
    isEnabled: Boolean,
    onAmountChange: (String) -> Unit,
) {
    val available = position.availableOrZero
    val isSteppable = isEnabled && position is SellPositionUM.Held && SharesCalculator.isSteppable(available)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(top = topPadding, bottom = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AmountFractionUM.entries.forEach { fraction ->
            TangemButton(
                variant = TangemButton.Variant.Secondary,
                size = TangemButton.Size.X8,
                text = fraction.label(),
                isEnabled = isSteppable,
                onClick = {
                    onAmountChange(SharesCalculator.fraction(available, fraction.percent).toPlainString())
                },
            )
        }
        TangemButton(
            variant = TangemButton.Variant.Secondary,
            size = TangemButton.Size.X8,
            iconStart = TangemIconUM.Icon(imageVector = Icons.ic_sign_minus_24),
            isEnabled = isSteppable && selected > SharesCalculator.minimum(available),
            onClick = { onAmountChange(SharesCalculator.decreased(selected, available).toPlainString()) },
        )
        TangemButton(
            variant = TangemButton.Variant.Secondary,
            size = TangemButton.Size.X8,
            iconStart = TangemIconUM.Icon(imageVector = Icons.ic_sign_plus_24),
            isEnabled = isSteppable && selected < available,
            onClick = { onAmountChange(SharesCalculator.increased(selected, available).toPlainString()) },
        )
    }
}

private val CAPTION_GAP = 12.dp
private const val SHIMMER_WIDTH_FRACTION = 0.5f

@Preview(name = "Light", widthDp = 360)
@Preview(name = "Dark", widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "Large text", widthDp = 320, fontScale = 1.5f)
@Composable
private fun PredictionSharesBlockPreview(
    @PreviewParameter(PredictionSharesBlockPreviewProvider::class) state: PredictionSharesBlockPreviewState,
) {
    TangemThemePreviewRedesign {
        PredictionSharesBlock(
            selected = state.selected,
            position = state.position,
            proceeds = state.proceeds,
            onAmountChange = {},
            isBalanceHidden = false,
        )
    }
}

private data class PredictionSharesBlockPreviewState(
    val selected: BigDecimal,
    val position: SellPositionUM,
    val proceeds: SharesProceedsUM,
)

private class PredictionSharesBlockPreviewProvider : PreviewParameterProvider<PredictionSharesBlockPreviewState> {

    override val values = sequenceOf(
        PredictionSharesBlockPreviewState(
            selected = BigDecimal("0.00"),
            position = SellPositionUM.Held(available = BigDecimal("51.23")),
            proceeds = SharesProceedsUM.Unavailable,
        ),
        PredictionSharesBlockPreviewState(
            selected = BigDecimal("12.80"),
            position = SellPositionUM.Held(available = BigDecimal("51.23")),
            proceeds = SharesProceedsUM.Loading,
        ),
        PredictionSharesBlockPreviewState(
            selected = BigDecimal("51.23"),
            position = SellPositionUM.Held(available = BigDecimal("51.23")),
            proceeds = SharesProceedsUM.Content(expected = BigDecimal("43.54")),
        ),
        PredictionSharesBlockPreviewState(
            selected = BigDecimal("0.50"),
            position = SellPositionUM.Held(available = BigDecimal("0.50")),
            proceeds = SharesProceedsUM.Unavailable,
        ),
        PredictionSharesBlockPreviewState(
            selected = BigDecimal("0.00"),
            position = SellPositionUM.Loading,
            proceeds = SharesProceedsUM.Loading,
        ),
        PredictionSharesBlockPreviewState(
            selected = BigDecimal("0.00"),
            position = SellPositionUM.Unreadable,
            proceeds = SharesProceedsUM.Unavailable,
        ),
    )
}