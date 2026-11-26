package com.tangem.features.tangempay.card.activation

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.model.getOrCreateModel
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.domain.models.tangempay.TangemPayCard
import com.tangem.domain.models.wallet.UserWalletId

internal class TangemPayCardActivationComponent(
    private val appComponentContext: AppComponentContext,
    private val params: Params,
) : AppComponentContext by appComponentContext, ComposableContentComponent {

    private val model: TangemPayCardActivationModel = getOrCreateModel(params)

    @Composable
    override fun Content(modifier: Modifier) {
        val state by model.uiState.collectAsStateWithLifecycle()
        BackHandler(onBack = router::pop)
        TangemPayCardActivationScreen(state = state, modifier = modifier, isRedesigned = params.isRedesigned)
    }

    data class Params(
        val card: TangemPayCard,
        val userWalletId: UserWalletId,
        val isRedesigned: Boolean = false,
    )
}