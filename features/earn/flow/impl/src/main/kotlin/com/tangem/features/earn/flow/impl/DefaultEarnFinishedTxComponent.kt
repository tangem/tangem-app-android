package com.tangem.features.earn.flow.impl

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arkivanov.essenty.backhandler.BackCallback
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.model.getOrCreateModel
import com.tangem.features.earn.flow.api.EarnFinishedTxComponent
import com.tangem.features.earn.flow.impl.model.EarnFinishedTxModel
import com.tangem.features.earn.flow.impl.ui.EarnFlowLoadingContent
import com.tangem.features.earn.flow.impl.ui.EarnResultContent
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject

internal class DefaultEarnFinishedTxComponent @AssistedInject constructor(
    @Assisted appComponentContext: AppComponentContext,
    @Assisted params: EarnFinishedTxComponent.Params,
) : EarnFinishedTxComponent, AppComponentContext by appComponentContext {

    private val model: EarnFinishedTxModel = getOrCreateModel(params)

    init {
        backHandler.register(BackCallback(onBack = model::onBack))
    }

    @Composable
    override fun Content(modifier: Modifier) {
        val result by model.result.collectAsStateWithLifecycle()
        result?.let { um -> EarnResultContent(state = um, modifier = modifier) }
            ?: EarnFlowLoadingContent(modifier)
    }

    @AssistedFactory
    interface Factory : EarnFinishedTxComponent.Factory {
        override fun create(
            context: AppComponentContext,
            params: EarnFinishedTxComponent.Params,
        ): DefaultEarnFinishedTxComponent
    }
}