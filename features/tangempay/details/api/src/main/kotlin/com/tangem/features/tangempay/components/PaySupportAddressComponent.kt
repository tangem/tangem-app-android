package com.tangem.features.tangempay.components

import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.ui.decompose.ComposableBottomSheetComponent

interface PaySupportAddressComponent : ComposableBottomSheetComponent {

    data class Params(val address: String, val sourceId: String, val logsPath: String?)

    interface Factory {
        fun create(context: AppComponentContext, params: Params, onDismiss: () -> Unit): PaySupportAddressComponent
    }
}