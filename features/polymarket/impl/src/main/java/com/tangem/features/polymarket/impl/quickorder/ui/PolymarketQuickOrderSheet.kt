package com.tangem.features.polymarket.impl.quickorder.ui

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import androidx.compose.ui.unit.dp
import com.tangem.core.res.R
import com.tangem.core.ui.components.bottomsheets.TangemBottomSheetConfig
import com.tangem.core.ui.components.bottomsheets.TangemBottomSheetConfigContent
import com.tangem.core.ui.ds2.badge.TangemBadge
import com.tangem.core.ui.ds2.button.Close
import com.tangem.core.ui.ds2.button.TangemButton
import com.tangem.core.ui.ds2.fade.TangemFade
import com.tangem.core.ui.ds2.footer.TangemFooter
import com.tangem.core.ui.ds2.image.TangemIconUM
import com.tangem.core.ui.ds2.modal.TangemModal
import com.tangem.core.ui.ds2.modal.TopNavigation
import com.tangem.core.ui.ds2.modalstatus.TangemModalStatus
import com.tangem.core.ui.ds2.topnavigation.TangemTopNavigation
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.stringResourceSafe
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_dot_12_filled
import com.tangem.features.polymarket.impl.common.PolymarketLegalLine
import com.tangem.features.polymarket.impl.placeprediction.entity.AmountPresetUM
import com.tangem.features.polymarket.impl.placeprediction.entity.isPlaceButtonEnabled
import com.tangem.features.polymarket.impl.placeprediction.entity.PlaceButtonStyleUM
import com.tangem.features.polymarket.impl.placeprediction.entity.PlacePredictionUM
import com.tangem.features.polymarket.impl.placeprediction.entity.PredictionNotificationUM
import com.tangem.features.polymarket.impl.placeprediction.entity.QuoteUM
import com.tangem.features.polymarket.impl.placeprediction.entity.SubmitUM
import com.tangem.features.polymarket.impl.placeprediction.entity.canShowFeeBreakdown
import com.tangem.features.polymarket.impl.placeprediction.entity.side
import com.tangem.features.polymarket.impl.placeprediction.ui.components.PredictionNotificationsBlock
import com.tangem.features.polymarket.impl.placeprediction.ui.components.PredictionOrderDetailsCard
import com.tangem.features.polymarket.impl.placeprediction.ui.components.PredictionOrderHeader
import com.tangem.features.polymarket.impl.placeprediction.ui.components.PredictionPlaceButton
import com.tangem.features.polymarket.impl.placeprediction.ui.preview.PlacePredictionOrderPreviewProvider
import com.tangem.features.polymarket.impl.placeprediction.ui.preview.PreviewAmountPresets
import com.tangem.features.polymarket.impl.placeprediction.ui.isTotalLoading
import com.tangem.features.polymarket.impl.placeprediction.ui.totalText
import com.tangem.features.polymarket.impl.quickorder.entity.PolymarketQuickOrderUM
import com.tangem.features.polymarket.impl.quickorder.model.PolymarketQuickOrderIntents
import kotlinx.collections.immutable.toImmutableList

@Composable
internal fun PolymarketQuickOrderSheet(state: PolymarketQuickOrderUM, intents: PolymarketQuickOrderIntents) {
    val isIdle = state.order.submit is SubmitUM.Idle

    TangemModal<TangemBottomSheetConfigContent.Empty>(
        config = TangemBottomSheetConfig(
            isShown = true,
            onDismissRequest = intents::onCloseClick,
            content = TangemBottomSheetConfigContent.Empty,
        ),
        dismissOnClickOutside = isIdle || state.isStillProcessing,
        scrollableContent = false,
        showDragIndicator = false,
        title = { QuickOrderTitle(state = state, onCloseClick = intents::onCloseClick) },
    ) {
        if (state.isStillProcessing) {
            StillProcessing(onCloseClick = intents::onCloseClick)
        } else {
            OrderForm(state = state, intents = intents)
        }
    }
}

@Composable
private fun QuickOrderTitle(state: PolymarketQuickOrderUM, onCloseClick: () -> Unit) {
    TangemModal.TopNavigation(
        modifier = Modifier.padding(bottom = 16.dp),
        contentAlign = TangemTopNavigation.ContentAlign.Start,
        endButton = { TangemButton.Close(onClick = onCloseClick) },
        contentColumn = if (state.isStillProcessing) {
            null
        } else {
            {
                val market = remember(state.order.market, state.eventTitle) {
                    state.order.market.copy(title = state.eventTitle)
                }
                PredictionOrderHeader(
                    market = market,
                    trailingBadge = state.countdown?.let { countdown ->
                        {
                            TangemBadge(
                                text = countdown,
                                status = TangemBadge.Status.Warning,
                                size = TangemBadge.Size.X4,
                            )
                        }
                    },
                )
            }
        },
    )
}

@Composable
private fun ColumnScope.OrderForm(state: PolymarketQuickOrderUM, intents: PolymarketQuickOrderIntents) {
    val order = state.order
    val isIdle = order.submit is SubmitUM.Idle

    Column(modifier = Modifier.weight(weight = 1f, fill = false)) {
        Column(
            modifier = Modifier
                .weight(weight = 1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(space = 8.dp),
        ) {
            PolymarketQuickOrderAmount(state = state, isAdjustable = state.isAdjustable, intents = intents)
            if (!state.isExpired) {
                OrderDetails(
                    order = order,
                    hidesMarketClosed = state.hasWindow,
                    isAdjustable = state.isAdjustable,
                    intents = intents,
                )
            }
        }
        if (state.isExpired && isIdle) {
            ExpiredFooter(state = state, intents = intents)
        } else {
            PlaceFooter(order = order, intents = intents)
        }
    }
}

@Composable
private fun OrderDetails(
    order: PlacePredictionUM,
    hidesMarketClosed: Boolean,
    isAdjustable: Boolean,
    intents: PolymarketQuickOrderIntents,
) {
    val notifications = remember(order.notifications, hidesMarketClosed) {
        if (hidesMarketClosed) {
            order.notifications.filterNot { it is PredictionNotificationUM.MarketClosed }.toImmutableList()
        } else {
            order.notifications
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(space = 8.dp)) {
        PredictionOrderDetailsCard(
            slippage = order.slippage,
            total = order.totalText(),
            isTotalLoading = order.isTotalLoading(),
            onSlippageClick = intents::onSlippageClick.takeIf { isAdjustable },
            onTotalClick = intents::onFeeClick.takeIf { isAdjustable && order.canShowFeeBreakdown() },
        )
        PredictionNotificationsBlock(
            notifications = notifications,
            side = order.order.side,
            onRetryClick = intents::onQuoteRetryClick.takeIf { isAdjustable },
        )
    }
}

@Composable
private fun PlaceFooter(order: PlacePredictionUM, intents: PolymarketQuickOrderIntents) {
    val focusManager = LocalFocusManager.current

    SheetFooter(
        extraTop = {
            PolymarketLegalLine(
                onPolymarketTermsClick = intents::onPolymarketTermsClick,
                onTangemTermsClick = intents::onTangemTermsClick,
            )
        },
    ) {
        PredictionPlaceButton(
            order = order.order,
            isLoading = order.submit !is SubmitUM.Idle,
            isEnabled = order.isPlaceButtonEnabled,
            onClick = { confirmedWith ->
                focusManager.clearFocus()
                intents.onPlaceClick(confirmedWith = confirmedWith, displayedQuote = order.quote)
            },
            style = order.placeButtonStyle,
            holdResetKey = order.holdResetKey,
        )
    }
}

@Composable
private fun ExpiredFooter(state: PolymarketQuickOrderUM, intents: PolymarketQuickOrderIntents) {
    SheetFooter(
        extraTop = {
            Text(
                modifier = Modifier.fillMaxWidth(),
                text = stringResourceSafe(R.string.prediction_quick_trade_market_expired) + "\n" + state.eventTitle,
                style = TangemTheme.typography3.caption.medium,
                color = TangemTheme.colors3.text.secondary,
                textAlign = TextAlign.Center,
            )
        },
    ) {
        if (state.canGoToLiveMarket) {
            TangemButton(
                modifier = Modifier.fillMaxWidth(),
                variant = TangemButton.Variant.Secondary,
                size = TangemButton.Size.X12,
                iconStart = TangemIconUM.Icon(Icons.ic_dot_12_filled),
                text = resourceReference(R.string.prediction_crypto_go_to_live_market),
                onClick = intents::onLiveMarketClick,
            )
        } else {
            CloseButton(onClick = intents::onCloseClick)
        }
    }
}

@Composable
private fun ColumnScope.StillProcessing(onCloseClick: () -> Unit) {
    Column(modifier = Modifier.weight(weight = 1f, fill = false)) {
        TangemModalStatus(
            modifier = Modifier
                .weight(weight = 1f, fill = false)
                .verticalScroll(rememberScrollState()),
            variant = TangemModalStatus.Variant.Info,
            title = resourceReference(R.string.prediction_place_delayed_timeout_title),
            description = resourceReference(R.string.prediction_place_delayed_timeout_description),
        )
        SheetFooter { CloseButton(onClick = onCloseClick) }
    }
}

@Composable
private fun SheetFooter(extraTop: (@Composable () -> Unit)? = null, button: @Composable () -> Unit) {
    TangemFooter(
        modifier = Modifier.fillMaxWidth(),
        windowInsets = TangemFooter.ModalWindowInsets,
        fadeVariant = TangemFade.Variant.Hard,
        fadeEnabled = false,
        extraTop = extraTop,
    ) {
        button()
    }
}

@Composable
private fun CloseButton(onClick: () -> Unit) {
    TangemButton(
        modifier = Modifier.fillMaxWidth(),
        variant = TangemButton.Variant.Secondary,
        size = TangemButton.Size.X12,
        text = resourceReference(R.string.common_close),
        onClick = onClick,
    )
}

@Preview(name = "Light", widthDp = 360, heightDp = 800)
@Preview(name = "Dark", widthDp = 360, heightDp = 800, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PolymarketQuickOrderSheetPreview(
    @PreviewParameter(PolymarketQuickOrderPreviewProvider::class) state: PolymarketQuickOrderUM,
) {
    TangemThemePreviewRedesign {
        PolymarketQuickOrderSheet(state = state, intents = PolymarketQuickOrderPreviewIntents)
    }
}

private class PolymarketQuickOrderPreviewProvider : PreviewParameterProvider<PolymarketQuickOrderUM> {

    private val order = PlacePredictionOrderPreviewProvider().values.first()
    private val expired = order.copy(isMarketAcceptingOrders = false)
    private val sell = PlacePredictionOrderPreviewProvider().values.elementAt(2)

    private val live = PolymarketQuickOrderUM(
        eventTitle = "BTC Up or Down 5 min",
        order = order,
        presets = PreviewAmountPresets,
        countdown = stringReference("Left: 4:33"),
        canGoToLiveMarket = false,
        hasWindow = true,
        isStillProcessing = false,
    )

    override val values = sequenceOf(
        live,
        live.copy(order = expired, countdown = null, canGoToLiveMarket = true),
        live.copy(order = expired, countdown = null),
        live.copy(order = sell),
        live.copy(countdown = null, isStillProcessing = true),
        live.copy(eventTitle = "Arsenal vs Chelsea", countdown = null, hasWindow = false),
        live.copy(eventTitle = "Arsenal vs Chelsea", order = expired, countdown = null, hasWindow = false),
    )
}

private object PolymarketQuickOrderPreviewIntents : PolymarketQuickOrderIntents {
    override fun onAmountChange(value: String) = Unit
    override fun onPresetClick(preset: AmountPresetUM) = Unit
    override fun onMaxClick() = Unit
    override fun onSlippageClick() = Unit
    override fun onFeeClick() = Unit
    override fun onQuoteRetryClick() = Unit
    override fun onPlaceClick(confirmedWith: PlaceButtonStyleUM, displayedQuote: QuoteUM) = Unit
    override fun onLiveMarketClick() = Unit
    override fun onPolymarketTermsClick() = Unit
    override fun onTangemTermsClick() = Unit
    override fun onCloseClick() = Unit
}