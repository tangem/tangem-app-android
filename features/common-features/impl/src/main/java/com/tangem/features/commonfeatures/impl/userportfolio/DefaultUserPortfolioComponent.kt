package com.tangem.features.commonfeatures.impl.userportfolio

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tangem.common.ui.markets.tokenselector.TokenSelectorSectionsColumn
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.model.getOrCreateModel
import com.tangem.core.ui.components.bottomsheets.LocalTangemBottomSheetContentBottomInset
import com.tangem.features.commonfeatures.impl.userportfolio.model.UserPortfolioModel
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject

internal class DefaultUserPortfolioComponent @AssistedInject constructor(
    @Assisted context: AppComponentContext,
    @Assisted params: UserPortfolioComponent.Params,
) : UserPortfolioComponent, AppComponentContext by context {

    private val model: UserPortfolioModel = getOrCreateModel(params)

    @Composable
    override fun Content(modifier: Modifier) {
        val stateFlow = model.state.collectAsStateWithLifecycle()
        val state = stateFlow.value ?: return
        // The add-to-portfolio modal sizes itself from intrinsics, which a lazy list can't answer
        TokenSelectorSectionsColumn(
            sections = state.content.sections,
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = LocalTangemBottomSheetContentBottomInset.current),
        )
    }

    @AssistedFactory
    interface Factory : UserPortfolioComponent.Factory {
        override fun create(
            context: AppComponentContext,
            params: UserPortfolioComponent.Params,
        ): DefaultUserPortfolioComponent
    }
}