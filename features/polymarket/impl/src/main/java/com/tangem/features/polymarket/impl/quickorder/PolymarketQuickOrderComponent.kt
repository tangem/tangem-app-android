package com.tangem.features.polymarket.impl.quickorder

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.router.slot.SlotNavigation
import com.arkivanov.decompose.router.slot.childSlot
import com.arkivanov.decompose.router.slot.dismiss
import com.arkivanov.decompose.value.Value
import com.arkivanov.essenty.lifecycle.doOnPause
import com.arkivanov.essenty.lifecycle.doOnResume
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.context.childByContext
import com.tangem.core.decompose.model.getOrCreateModel
import com.tangem.core.ui.decompose.ComposableBottomSheetComponent
import com.tangem.features.polymarket.impl.placeprediction.PlacePredictionComponent
import com.tangem.features.polymarket.impl.placeprediction.feesheet.predictionFeeSheetSlot
import com.tangem.features.polymarket.impl.quickorder.model.PolymarketQuickOrderModel
import com.tangem.features.polymarket.impl.quickorder.ui.PolymarketQuickOrderSheet

/**
 * @property order what is bought or sold; a purchase may come with its amount
 * @property windowEndMillis end of the crypto Up/Down window the order belongs to, by the backend's clock; null for a
 *  market with no window
 */
internal data class PolymarketQuickOrderConfig(
    val order: PlacePredictionComponent.Params,
    val eventTitle: String,
    val windowEndMillis: Long?,
)

/**
 * @param hasLiveMarket whether the screen underneath has a live window to show
 * @param onLiveMarketClick shows that window on the screen underneath; the sheet closes itself after it
 */
internal fun AppComponentContext.polymarketQuickOrderSlot(
    navigation: SlotNavigation<PolymarketQuickOrderConfig>,
    hasLiveMarket: () -> Boolean,
    onLiveMarketClick: () -> Unit,
): Value<ChildSlot<PolymarketQuickOrderConfig, PolymarketQuickOrderComponent>> = childSlot(
    source = navigation,
    serializer = null,
    key = "quickOrder",
    handleBackButton = false,
    childFactory = { config, componentContext ->
        PolymarketQuickOrderComponent(
            appComponentContext = childByContext(componentContext),
            params = PolymarketQuickOrderComponent.Params(
                config = config,
                onDismiss = { navigation.dismiss() },
                hasLiveMarket = hasLiveMarket,
                onLiveMarketClick = onLiveMarketClick,
            ),
        )
    },
)

internal class PolymarketQuickOrderComponent(
    appComponentContext: AppComponentContext,
    params: Params,
) : ComposableBottomSheetComponent, AppComponentContext by appComponentContext {

    private val model: PolymarketQuickOrderModel = getOrCreateModel(params = params)

    private val feeSheetSlot = predictionFeeSheetSlot(feeSheet = model.feeSheet)

    private val slippageSlot = polymarketQuickOrderSlippageSlot(
        navigation = model.slippageNavigation,
        picker = model.slippagePicker,
    )

    init {
        lifecycle.doOnResume { model.onResume() }
        lifecycle.doOnPause { model.onPause() }
    }

    override fun dismiss() {
        model.onCloseClick()
    }

    @Composable
    override fun BottomSheet() {
        val state by model.uiState.collectAsStateWithLifecycle()
        val feeSheet by feeSheetSlot.subscribeAsState()
        val slippage by slippageSlot.subscribeAsState()

        PolymarketQuickOrderSheet(state = state, intents = model)

        feeSheet.child?.instance?.BottomSheet()
        slippage.child?.instance?.BottomSheet()
    }

    data class Params(
        val config: PolymarketQuickOrderConfig,
        val onDismiss: () -> Unit,
        val hasLiveMarket: () -> Boolean,
        val onLiveMarketClick: () -> Unit,
    )
}