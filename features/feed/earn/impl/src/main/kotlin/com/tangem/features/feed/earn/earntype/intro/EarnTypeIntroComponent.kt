package com.tangem.features.feed.earn.earntype.intro

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.model.getOrCreateModel
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.features.feed.earn.EarnTypeComponent

internal class EarnTypeIntroComponent(
    context: AppComponentContext,
    private val params: EarnTypeComponent.Params,
    private val onContinue: () -> Unit,
    private val onClose: () -> Unit,
) : ComposableContentComponent, AppComponentContext by context {

    private val model: EarnTypeIntroModel = getOrCreateModel(params = params)

    private val state = earnTypeIntroUM(params.type)

    @Composable
    override fun Content(modifier: Modifier) {
        EarnTypeIntroScreen(
            state = state,
            onContinueClick = if (params.shouldContinueInFeed) model::continueInFeed else onContinue,
            onCloseClick = onClose,
            modifier = modifier,
        )
    }
}