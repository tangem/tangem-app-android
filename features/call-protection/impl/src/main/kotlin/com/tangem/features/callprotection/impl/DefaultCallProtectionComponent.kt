package com.tangem.features.callprotection.impl

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.model.getOrCreateModel
import com.tangem.features.callprotection.CallProtectionComponent
import com.tangem.features.callprotection.impl.model.CallProtectionModel
import com.tangem.features.callprotection.impl.ui.CallProtectionContent
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject

internal class DefaultCallProtectionComponent @AssistedInject constructor(
    @Assisted appComponentContext: AppComponentContext,
    @Assisted params: Unit,
) : CallProtectionComponent, AppComponentContext by appComponentContext {

    private val model: CallProtectionModel = getOrCreateModel(params)

    @Composable
    override fun Content(modifier: Modifier, content: @Composable (Modifier) -> Unit) {
        val state by model.state.collectAsStateWithLifecycle()
        CallProtectionContent(state = state, modifier = modifier, content = content)
    }

    @AssistedFactory
    interface Factory : CallProtectionComponent.Factory {
        override fun create(context: AppComponentContext, params: Unit): DefaultCallProtectionComponent
    }
}