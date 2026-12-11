package com.tangem.features.polymarket.impl.quickorder.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.tangem.core.res.R
import com.tangem.core.ui.ds2.surface.TangemSurface
import com.tangem.core.ui.extensions.stringResourceSafe
import com.tangem.core.ui.res.TangemTheme
import com.tangem.features.polymarket.impl.common.ui.PolymarketCardShape
import com.tangem.features.polymarket.impl.placeprediction.entity.OrderSideUM
import com.tangem.features.polymarket.impl.placeprediction.ui.components.PredictionAmountCaption
import com.tangem.features.polymarket.impl.placeprediction.ui.components.PredictionAmountCaptionStyle
import com.tangem.features.polymarket.impl.placeprediction.ui.components.PredictionAmountField
import com.tangem.features.polymarket.impl.placeprediction.ui.components.PredictionAmountPresets
import com.tangem.features.polymarket.impl.placeprediction.ui.components.PredictionSharesBlock
import com.tangem.features.polymarket.impl.placeprediction.ui.isMaxPresetEnabled
import com.tangem.features.polymarket.impl.quickorder.entity.PolymarketQuickOrderUM
import com.tangem.features.polymarket.impl.quickorder.model.PolymarketQuickOrderIntents
import java.math.BigDecimal

private const val EXPIRED_ALPHA = 0.4f
private val CaptionHeight = 36.dp

@Composable
internal fun PolymarketQuickOrderAmount(
    state: PolymarketQuickOrderUM,
    isAdjustable: Boolean,
    intents: PolymarketQuickOrderIntents,
    modifier: Modifier = Modifier,
) {
    when (val order = state.order.order) {
        is OrderSideUM.Buy -> BuyAmount(
            modifier = modifier,
            state = state,
            isAdjustable = isAdjustable,
            intents = intents,
        )
        is OrderSideUM.Sell -> PredictionSharesBlock(
            modifier = modifier,
            selected = state.order.amountValue.toBigDecimalOrNull() ?: BigDecimal.ZERO,
            position = order.position,
            proceeds = order.proceeds,
            isBalanceHidden = state.order.isBalanceHidden,
            isEnabled = isAdjustable,
            isCalculatorDivided = true,
            onAmountChange = intents::onAmountChange,
        )
    }
}

/** Heights are fixed: the modal sizes itself by intrinsic height, which the auto-sizing field cannot report. */
@Composable
private fun BuyAmount(
    state: PolymarketQuickOrderUM,
    isAdjustable: Boolean,
    intents: PolymarketQuickOrderIntents,
    modifier: Modifier = Modifier,
) {
    val order = state.order
    val fieldHeight = with(LocalDensity.current) { TangemTheme.typography3.display.medium.lineHeight.toDp() }

    TangemSurface(modifier = modifier, color = TangemTheme.colors3.bg.secondary, shape = PolymarketCardShape) {
        Column {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .alpha(alpha = if (state.isExpired) EXPIRED_ALPHA else 1f)
                    .padding(start = 16.dp, top = 24.dp, end = 16.dp, bottom = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = stringResourceSafe(R.string.prediction_place_you_will_pay),
                    style = TangemTheme.typography3.caption.medium,
                    color = TangemTheme.colors3.text.secondary,
                )
                PredictionAmountField(
                    modifier = Modifier
                        .padding(top = 12.dp)
                        .height(fieldHeight),
                    amountValue = order.amountValue,
                    isAmountFromFraction = order.isAmountFromFraction,
                    isEnabled = isAdjustable,
                    onAmountChange = intents::onAmountChange,
                )
                Box(modifier = Modifier.heightIn(min = CaptionHeight), contentAlignment = Alignment.TopCenter) {
                    if (!state.isExpired) {
                        PredictionAmountCaption(
                            amountCaption = order.amountCaption,
                            style = PredictionAmountCaptionStyle.Order,
                        )
                    }
                }
            }
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 16.dp),
                color = TangemTheme.colors3.border.secondary,
            )
            PredictionAmountPresets(
                modifier = Modifier.padding(top = 12.dp, bottom = 16.dp),
                presets = state.presets,
                isEnabled = isAdjustable,
                isMaxEnabled = order.isMaxPresetEnabled(),
                onPresetClick = intents::onPresetClick,
                onMaxClick = intents::onMaxClick,
            )
        }
    }
}