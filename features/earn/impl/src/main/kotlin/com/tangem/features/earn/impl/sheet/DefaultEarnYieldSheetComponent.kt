package com.tangem.features.earn.impl.sheet

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.model.getOrCreateModel
import com.tangem.features.earn.api.EarnYieldSheetComponent
import com.tangem.features.earn.impl.sheet.model.EarnYieldSheetModel
import com.tangem.features.earn.impl.sheet.ui.EarnYieldSheetContent
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject

internal class DefaultEarnYieldSheetComponent @AssistedInject constructor(
    @Assisted context: AppComponentContext,
    @Assisted params: EarnYieldSheetComponent.Params,
) : EarnYieldSheetComponent, AppComponentContext by context {

    private val model: EarnYieldSheetModel = getOrCreateModel(params)

    override fun dismiss() {
        model.onDismissClick()
    }

    @Composable
    override fun BottomSheet() {
        val state by model.uiState.collectAsStateWithLifecycle()

        EarnYieldSheetContent(state = state)
    }

    @AssistedFactory
    interface Factory : EarnYieldSheetComponent.Factory {
        override fun create(
            context: AppComponentContext,
            params: EarnYieldSheetComponent.Params,
        ): DefaultEarnYieldSheetComponent
    }
}