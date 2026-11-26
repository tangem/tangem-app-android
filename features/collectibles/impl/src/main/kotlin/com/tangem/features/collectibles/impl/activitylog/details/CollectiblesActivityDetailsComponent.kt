package com.tangem.features.collectibles.impl.activitylog.details

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.model.getOrCreateModel
import com.tangem.core.ui.decompose.ComposableBottomSheetComponent
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.features.collectibles.impl.activitylog.details.model.CollectiblesActivityDetailsModel
import com.tangem.features.collectibles.impl.activitylog.details.ui.CollectiblesActivityDetailsSheet

internal class CollectiblesActivityDetailsComponent(
    appComponentContext: AppComponentContext,
    params: Params,
    private val onDismiss: () -> Unit,
) : ComposableBottomSheetComponent, AppComponentContext by appComponentContext {

    private val model: CollectiblesActivityDetailsModel = getOrCreateModel(params)

    override fun dismiss() {
        onDismiss()
    }

    @Composable
    override fun BottomSheet() {
        val state by model.uiState.collectAsStateWithLifecycle()

        CollectiblesActivityDetailsSheet(state = state, onDismiss = onDismiss)
    }

    data class Params(val userWalletId: UserWalletId, val eventId: String, val callback: ModelCallback)

    interface ModelCallback {
        fun onDetailsDismissRequest()
    }
}