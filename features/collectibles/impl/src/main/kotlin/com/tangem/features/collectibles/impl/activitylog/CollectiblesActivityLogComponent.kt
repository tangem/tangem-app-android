package com.tangem.features.collectibles.impl.activitylog

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.model.getOrCreateModel
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.features.collectibles.impl.activitylog.model.CollectiblesActivityLogModel
import com.tangem.features.collectibles.impl.activitylog.ui.CollectiblesActivityLogScreen

internal class CollectiblesActivityLogComponent(
    context: AppComponentContext,
    params: Params,
) : ComposableContentComponent, AppComponentContext by context {

    private val model: CollectiblesActivityLogModel = getOrCreateModel(params)

    @Composable
    override fun Content(modifier: Modifier) {
        val state by model.uiState.collectAsStateWithLifecycle()
        CollectiblesActivityLogScreen(state = state, modifier = modifier)
    }

    data class Params(val userWalletId: UserWalletId)
}