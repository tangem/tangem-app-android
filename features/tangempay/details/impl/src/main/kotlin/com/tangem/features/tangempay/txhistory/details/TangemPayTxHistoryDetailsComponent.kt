package com.tangem.features.tangempay.txhistory.details

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.arkivanov.decompose.router.slot.childSlot
import com.arkivanov.decompose.router.slot.dismiss
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.context.childByContext
import com.tangem.core.decompose.model.getOrCreateModel
import com.tangem.features.tangempay.components.TangemPayTransactionBottomSheetComponent
import com.tangem.features.tangempay.support.DefaultPaySupportAddressComponent
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject

internal class TangemPayTxHistoryDetailsComponent @AssistedInject constructor(
    @Assisted appComponentContext: AppComponentContext,
    @Assisted private val params: TangemPayTransactionBottomSheetComponent.Params,
) : TangemPayTransactionBottomSheetComponent, AppComponentContext by appComponentContext {

    private val model: TangemPayTxHistoryDetailsModel = getOrCreateModel(params = params)

    private val paySupportSlot = childSlot(
        source = model.paySupportSlotNavigation,
        serializer = null,
        key = PAY_SUPPORT_SLOT_KEY,
        handleBackButton = false,
        childFactory = { config, componentContext ->
            DefaultPaySupportAddressComponent(
                appComponentContext = childByContext(componentContext),
                params = config,
                onDismiss = model.paySupportSlotNavigation::dismiss,
            )
        },
    )

    override fun dismiss() {
        model.dismiss()
    }

    @Composable
    override fun BottomSheet() {
        val state by model.uiState.collectAsStateWithLifecycle()
        val paySupportSheet by paySupportSlot.subscribeAsState()
        TangemPayTxHistoryDetailsContent(state = state)
        paySupportSheet.child?.instance?.BottomSheet()
    }

    @AssistedFactory
    interface Factory : TangemPayTransactionBottomSheetComponent.Factory {
        override fun create(
            context: AppComponentContext,
            params: TangemPayTransactionBottomSheetComponent.Params,
        ): TangemPayTxHistoryDetailsComponent
    }

    private companion object {
        const val PAY_SUPPORT_SLOT_KEY = "paySupportSlot"
    }
}