package com.tangem.features.moneyaccount.main.component

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.model.getOrCreateModel
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.res.TangemThemeRedesign
import com.tangem.features.moneyaccount.main.model.MoneyAccountEurVerifiedModel
import com.tangem.features.moneyaccount.main.ui.MoneyAccountEurVerifiedScreen
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject

internal class DefaultMoneyAccountEurVerifiedComponent @AssistedInject constructor(
    @Assisted context: AppComponentContext,
    @Assisted entry: MoneyAccountEurVerifiedFeatureEntry,
) : ComposableContentComponent, AppComponentContext by context {

    private val model: MoneyAccountEurVerifiedModel = getOrCreateModel(params = entry)

    @Composable
    override fun Content(modifier: Modifier) {
        val state by model.uiState.collectAsStateWithLifecycle()
        TangemThemeRedesign {
            MoneyAccountEurVerifiedScreen(state = state, animated = true, modifier = modifier)
        }
    }

    @AssistedFactory
    interface Factory {
        fun create(
            context: AppComponentContext,
            entry: MoneyAccountEurVerifiedFeatureEntry,
        ): DefaultMoneyAccountEurVerifiedComponent
    }
}