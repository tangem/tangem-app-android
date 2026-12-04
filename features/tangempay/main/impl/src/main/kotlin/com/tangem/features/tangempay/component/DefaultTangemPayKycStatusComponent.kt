package com.tangem.features.tangempay.component

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.arkivanov.decompose.router.slot.childSlot
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.context.childByContext
import com.tangem.core.decompose.model.getOrCreateModel
import com.tangem.core.ui.message.modal.MessageModal
import com.tangem.features.tangempay.components.PaySupportAddressComponent
import com.tangem.features.tangempay.model.TangemPayKycStatusModel
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject

internal class DefaultTangemPayKycStatusComponent @AssistedInject constructor(
    @Assisted context: AppComponentContext,
    @Assisted params: TangemPayKycStatusComponent.Params,
    paySupportAddressComponentFactory: PaySupportAddressComponent.Factory,
) : TangemPayKycStatusComponent, AppComponentContext by context {

    private val model: TangemPayKycStatusModel = getOrCreateModel(params = params)

    private val paySupportSlot = childSlot(
        source = model.paySupportSlotNavigation,
        serializer = null,
        key = PAY_SUPPORT_SLOT_KEY,
        handleBackButton = true,
        childFactory = { config, componentContext ->
            paySupportAddressComponentFactory.create(
                context = childByContext(componentContext),
                params = config,
                onDismiss = model::onPaySupportDismiss,
            )
        },
    )

    override fun dismiss() {
        model.onModalDismiss()
    }

    @Composable
    override fun BottomSheet() {
        val modal by model.modal.collectAsStateWithLifecycle()
        modal?.let { state -> MessageModal(state = state, onDismissRequest = model::onModalDismiss) }
        val paySupportSheet by paySupportSlot.subscribeAsState()
        paySupportSheet.child?.instance?.BottomSheet()
    }

    @AssistedFactory
    interface Factory : TangemPayKycStatusComponent.Factory {
        override fun create(
            context: AppComponentContext,
            params: TangemPayKycStatusComponent.Params,
        ): DefaultTangemPayKycStatusComponent
    }

    private companion object {
        const val PAY_SUPPORT_SLOT_KEY = "paySupportSlot"
    }
}