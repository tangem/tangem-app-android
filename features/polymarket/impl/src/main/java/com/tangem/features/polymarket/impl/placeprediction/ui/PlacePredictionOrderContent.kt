package com.tangem.features.polymarket.impl.placeprediction.ui

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.dp
import com.tangem.core.ui.components.ClearFocusOnKeyboardHidden
import com.tangem.core.ui.ds2.button.Close
import com.tangem.core.ui.ds2.button.TangemButton
import com.tangem.core.ui.ds2.scaffold.TangemTopBarScaffold
import com.tangem.core.ui.ds2.topnavigation.TangemTopNavigation
import com.tangem.core.ui.extensions.copy
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.core.ui.test.PredictionTestTags
import com.tangem.features.polymarket.impl.common.formatPolymarketMoney
import com.tangem.features.polymarket.impl.placeprediction.entity.AmountPresetUM
import com.tangem.features.polymarket.impl.placeprediction.entity.OrderSideUM
import com.tangem.features.polymarket.impl.placeprediction.entity.isPlaceButtonEnabled
import com.tangem.features.polymarket.impl.placeprediction.entity.PlacePredictionUM
import com.tangem.features.polymarket.impl.placeprediction.entity.side
import com.tangem.features.polymarket.impl.placeprediction.entity.QuoteUM
import com.tangem.features.polymarket.impl.placeprediction.entity.SellPositionUM
import com.tangem.features.polymarket.impl.placeprediction.entity.SubmitUM
import com.tangem.features.polymarket.impl.placeprediction.entity.canShowFeeBreakdown
import com.tangem.features.polymarket.impl.placeprediction.entity.enteredAmount
import com.tangem.features.polymarket.impl.placeprediction.entity.isTradable
import com.tangem.features.polymarket.impl.placeprediction.entity.orderTotal
import com.tangem.features.polymarket.impl.placeprediction.model.PlacePredictionOrderIntents
import com.tangem.features.polymarket.impl.placeprediction.ui.components.PredictionAmountCaptionStyle
import com.tangem.features.polymarket.impl.placeprediction.ui.components.PredictionAmountPresets
import com.tangem.features.polymarket.impl.placeprediction.ui.components.PredictionNotificationsBlock
import com.tangem.features.polymarket.impl.placeprediction.ui.components.PredictionOrderAmountInput
import com.tangem.features.polymarket.impl.placeprediction.ui.components.PredictionOrderDetailsCard
import com.tangem.features.polymarket.impl.placeprediction.ui.components.PredictionOrderHeader
import com.tangem.features.polymarket.impl.placeprediction.ui.components.PredictionPlaceButton
import com.tangem.features.polymarket.impl.placeprediction.ui.components.PredictionPlaceFooter
import com.tangem.features.polymarket.impl.placeprediction.ui.components.PredictionUntradableSheet
import com.tangem.features.polymarket.impl.placeprediction.ui.preview.PlacePredictionOrderPreviewProvider
import com.tangem.features.polymarket.impl.placeprediction.ui.preview.PlacePredictionPreviewIntents
import com.tangem.features.polymarket.impl.placeprediction.ui.preview.PreviewAmountPresets
import com.tangem.utils.StringsSigns.DASH_SIGN
import kotlinx.collections.immutable.ImmutableList

@Composable
internal fun PlacePredictionOrderContent(
    state: PlacePredictionUM,
    presets: ImmutableList<AmountPresetUM>,
    intents: PlacePredictionOrderIntents,
    modifier: Modifier = Modifier,
) {
    var footerHeight by remember { mutableIntStateOf(0) }
    val isIdle = state.submit is SubmitUM.Idle
    val focusManager = LocalFocusManager.current

    ClearFocusOnKeyboardHidden()

    TangemTopBarScaffold(
        modifier = modifier.testTag(PredictionTestTags.PLACE_PREDICTION_SCREEN),
        topBar = {
            TangemTopNavigation(
                endButton = { TangemButton.Close(onClick = intents::onCloseClick) },
                contentColumn = { PredictionOrderHeader(market = state.market) },
            )
        },
        overlay = { _ ->
            PredictionPlaceFooter(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .imePadding()
                    .onSizeChanged { footerHeight = it.height },
                onPolymarketTermsClick = { if (isIdle) intents.onPolymarketTermsClick() },
                onTangemTermsClick = { if (isIdle) intents.onTangemTermsClick() },
            ) {
                PredictionPlaceButton(
                    order = state.order,
                    isLoading = !isIdle,
                    isEnabled = state.isPlaceButtonEnabled,
                    onClick = { confirmedWith ->
                        focusManager.clearFocus()
                        intents.onPlaceClick(confirmedWith = confirmedWith)
                    },
                    style = state.placeButtonStyle,
                    holdResetKey = state.holdResetKey,
                )
            }
        },
    ) { contentPadding ->
        OrderBody(
            state = state,
            presets = presets,
            intents = intents,
            contentPadding = contentPadding,
            footerHeight = footerHeight,
        )
    }

    PredictionUntradableSheet(priceError = state.priceError, onDismiss = intents::onUntradableSheetDismiss)
}

@Composable
private fun OrderBody(
    state: PlacePredictionUM,
    presets: ImmutableList<AmountPresetUM>,
    intents: PlacePredictionOrderIntents,
    contentPadding: PaddingValues,
    footerHeight: Int,
) {
    val isIdle = state.submit is SubmitUM.Idle
    val isAdjustable = isIdle && state.isTradable()
    val focusManager = LocalFocusManager.current
    val dismissKeyboardOnDrag = remember(focusManager) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y != 0f) {
                    focusManager.clearFocus()
                }
                return Offset.Zero
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .nestedScroll(dismissKeyboardOnDrag)
            .verticalScroll(rememberScrollState())
            .padding(contentPadding.copy(bottom = 0.dp)),
        verticalArrangement = Arrangement.spacedBy(space = 8.dp),
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp)) {
            PredictionOrderAmountInput(
                state = state,
                onAmountChange = intents::onAmountChange,
                onAddFundsClick = intents::onAddFundsClick,
                isEnabled = if (state.order is OrderSideUM.Sell) isAdjustable else isIdle,
                presets = if (presets.isEmpty()) {
                    null
                } else {
                    {
                        PredictionAmountPresets(
                            modifier = Modifier.padding(top = 12.dp, bottom = 16.dp),
                            presets = presets,
                            isEnabled = isAdjustable,
                            isMaxEnabled = state.isMaxPresetEnabled(),
                            onPresetClick = intents::onPresetClick,
                            onMaxClick = intents::onMaxClick,
                        )
                    }
                },
                isCalculatorDivided = true,
                captionStyle = PredictionAmountCaptionStyle.Order,
            )
        }
        Column(
            modifier = Modifier.padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(space = 8.dp),
        ) {
            PredictionOrderDetailsCard(
                slippage = state.slippage,
                total = state.totalText(),
                isTotalLoading = state.isTotalLoading(),
                onSlippageClick = intents::onSlippageClick.takeIf { isIdle },
                onTotalClick = intents::onFeeClick.takeIf { state.canShowFeeBreakdown() },
            )
            PredictionNotificationsBlock(
                notifications = state.notifications,
                side = state.order.side,
                onRetryClick = intents::onQuoteRetryClick.takeIf { isIdle },
                onLiveMarketClick = intents::onLiveMarketClick.takeIf { state.liveWindowEventId != null },
            )
        }
        Spacer(
            modifier = Modifier.height(with(LocalDensity.current) { footerHeight.toDp() } + FOOTER_FADE_HEIGHT),
        )
    }
}

private val FOOTER_FADE_HEIGHT = 16.dp

internal fun PlacePredictionUM.isTotalLoading(): Boolean =
    quote is QuoteUM.Loading || (order as? OrderSideUM.Sell)?.position is SellPositionUM.Loading

internal fun PlacePredictionUM.totalText(): String? = when {
    isTotalLoading() -> DASH_SIGN
    enteredAmount() == null -> null
    else -> orderTotal()?.formatPolymarketMoney() ?: DASH_SIGN
}

internal fun PlacePredictionUM.isMaxPresetEnabled(): Boolean = when (val order = order) {
    is OrderSideUM.Buy -> order.balance != null && order.balance.signum() > 0
    is OrderSideUM.Sell -> true
}

@Preview(showBackground = true, widthDp = 360, heightDp = 800)
@Preview(showBackground = true, widthDp = 360, heightDp = 800, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PlacePredictionOrderContentPreview(
    @PreviewParameter(PlacePredictionOrderPreviewProvider::class) state: PlacePredictionUM,
) {
    TangemThemePreviewRedesign {
        PlacePredictionOrderContent(
            state = state,
            presets = PreviewAmountPresets,
            intents = PlacePredictionPreviewIntents,
        )
    }
}