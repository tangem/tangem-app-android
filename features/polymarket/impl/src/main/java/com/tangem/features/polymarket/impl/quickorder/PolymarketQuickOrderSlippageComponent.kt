package com.tangem.features.polymarket.impl.quickorder

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.router.slot.SlotNavigation
import com.arkivanov.decompose.router.slot.childSlot
import com.arkivanov.decompose.router.slot.dismiss
import com.arkivanov.decompose.value.Value
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.context.childByContext
import com.tangem.core.ui.decompose.ComposableBottomSheetComponent
import com.tangem.features.polymarket.impl.placeprediction.model.PlacePredictionSlippagePicker
import com.tangem.features.polymarket.impl.quickorder.ui.PolymarketQuickOrderSlippageSheet

internal fun AppComponentContext.polymarketQuickOrderSlippageSlot(
    navigation: SlotNavigation<Unit>,
    picker: PlacePredictionSlippagePicker,
): Value<ChildSlot<Unit, PolymarketQuickOrderSlippageComponent>> = childSlot(
    source = navigation,
    serializer = null,
    key = "slippageSheet",
    handleBackButton = false,
    childFactory = { _, componentContext ->
        PolymarketQuickOrderSlippageComponent(
            appComponentContext = childByContext(componentContext),
            navigation = navigation,
            picker = picker,
        )
    },
)

internal class PolymarketQuickOrderSlippageComponent(
    appComponentContext: AppComponentContext,
    private val navigation: SlotNavigation<Unit>,
    private val picker: PlacePredictionSlippagePicker,
) : ComposableBottomSheetComponent, AppComponentContext by appComponentContext {

    override fun dismiss() {
        navigation.dismiss()
    }

    @Composable
    override fun BottomSheet() {
        val state by picker.state.collectAsStateWithLifecycle()

        PolymarketQuickOrderSlippageSheet(state = state, intents = picker)
    }
}