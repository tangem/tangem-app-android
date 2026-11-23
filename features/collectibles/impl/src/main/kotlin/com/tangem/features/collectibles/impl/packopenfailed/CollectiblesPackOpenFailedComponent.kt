package com.tangem.features.collectibles.impl.packopenfailed

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.arkivanov.essenty.backhandler.BackCallback
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.model.getOrCreateModel
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.features.collectibles.impl.packopenfailed.model.CollectiblesPackOpenFailedModel
import com.tangem.features.collectibles.impl.packopenfailed.ui.CollectiblesPackOpenFailedScreen

/** A terminal failure of the pack opening: it replaces the confirm order, so both close and back leave for main. */
internal class CollectiblesPackOpenFailedComponent(
    context: AppComponentContext,
    params: Params,
) : ComposableContentComponent, AppComponentContext by context {

    private val model: CollectiblesPackOpenFailedModel = getOrCreateModel(params)

    init {
        backHandler.register(BackCallback(onBack = model::onCloseClick))
    }

    @Composable
    override fun Content(modifier: Modifier) {
        CollectiblesPackOpenFailedScreen(
            onGetAssistanceClick = model::onGetAssistanceClick,
            onCloseClick = model::onCloseClick,
            modifier = modifier,
        )
    }

    /** @property txId the purchase that failed to open */
    data class Params(val userWalletId: UserWalletId, val txId: String)
}