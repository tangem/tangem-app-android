package com.tangem.features.tangempay.withdraw.pending

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arkivanov.essenty.lifecycle.doOnPause
import com.arkivanov.essenty.lifecycle.doOnResume
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.model.getOrCreateModel
import com.tangem.features.tangempay.components.TangemPayPendingWithdrawalsComponent
import com.tangem.features.tangempay.withdraw.pending.model.TangemPayPendingWithdrawalsModel
import com.tangem.features.tangempay.withdraw.pending.ui.TangemPayPendingWithdrawalsBlock
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject

internal class DefaultTangemPayPendingWithdrawalsComponent @AssistedInject constructor(
    @Assisted appComponentContext: AppComponentContext,
    @Assisted params: TangemPayPendingWithdrawalsComponent.Params,
) : TangemPayPendingWithdrawalsComponent, AppComponentContext by appComponentContext {

    private val model: TangemPayPendingWithdrawalsModel = getOrCreateModel(params = params)

    init {
        lifecycle.doOnResume { model.onVisibilityChanged(isVisible = true) }
        lifecycle.doOnPause { model.onVisibilityChanged(isVisible = false) }
    }

    @Composable
    override fun Content(modifier: Modifier) {
        val state by model.uiState.collectAsStateWithLifecycle()
        TangemPayPendingWithdrawalsBlock(state = state, modifier = modifier)
    }

    @AssistedFactory
    interface Factory : TangemPayPendingWithdrawalsComponent.Factory {
        override fun create(
            context: AppComponentContext,
            params: TangemPayPendingWithdrawalsComponent.Params,
        ): DefaultTangemPayPendingWithdrawalsComponent
    }
}