package com.tangem.features.earn.vault.impl.unwrap

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.model.getOrCreateModel
import com.tangem.features.earn.api.EarnUnwrapNoticeComponent
import com.tangem.features.earn.vault.impl.unwrap.model.VaultUnwrapNoticeModel
import com.tangem.features.earn.vault.impl.unwrap.ui.VaultUnwrapNotice
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject

internal class DefaultEarnUnwrapNoticeComponent @AssistedInject constructor(
    @Assisted context: AppComponentContext,
    @Assisted params: EarnUnwrapNoticeComponent.Params,
) : EarnUnwrapNoticeComponent, AppComponentContext by context {

    private val model: VaultUnwrapNoticeModel = getOrCreateModel(params)

    @Composable
    override fun Content(modifier: Modifier) {
        val state by model.uiState.collectAsStateWithLifecycle()

        VaultUnwrapNotice(state = state, modifier = modifier)
    }

    @AssistedFactory
    interface Factory : EarnUnwrapNoticeComponent.Factory {
        override fun create(
            context: AppComponentContext,
            params: EarnUnwrapNoticeComponent.Params,
        ): DefaultEarnUnwrapNoticeComponent
    }
}