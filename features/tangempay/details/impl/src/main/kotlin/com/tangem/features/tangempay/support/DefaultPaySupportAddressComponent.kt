package com.tangem.features.tangempay.support

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.model.getOrCreateModel
import com.tangem.features.tangempay.components.PaySupportAddressComponent
import com.tangem.features.tangempay.support.model.PaySupportAddressModel
import com.tangem.features.tangempay.support.ui.PaySupportAddressSheet
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject

internal class DefaultPaySupportAddressComponent @AssistedInject constructor(
    @Assisted appComponentContext: AppComponentContext,
    @Assisted params: PaySupportAddressComponent.Params,
    @Assisted private val onDismiss: () -> Unit,
) : PaySupportAddressComponent, AppComponentContext by appComponentContext {

    private val model: PaySupportAddressModel = getOrCreateModel(params = params)
    private var isDismissed = false

    override fun dismiss() {
        if (isDismissed) return
        isDismissed = true
        onDismiss()
    }

    @Composable
    override fun BottomSheet() {
        val state by model.uiState.collectAsStateWithLifecycle()
        PaySupportAddressSheet(state = state, onDismiss = ::dismiss)
    }

    @AssistedFactory
    interface Factory : PaySupportAddressComponent.Factory {
        override fun create(
            context: AppComponentContext,
            params: PaySupportAddressComponent.Params,
            onDismiss: () -> Unit,
        ): DefaultPaySupportAddressComponent
    }
}