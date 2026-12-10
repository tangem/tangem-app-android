package com.tangem.features.allservices.impl.intro

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.model.getOrCreateModel
import com.tangem.core.ui.decompose.ComposableContentComponent

/** Takes the place of All Services, so both closing it and Continue land on the screen All Services was opened from. */
internal class AllServicesIntroComponent(
    context: AppComponentContext,
    market: AllServicesMarket,
) : ComposableContentComponent, AppComponentContext by context {

    private val model: AllServicesIntroModel = getOrCreateModel(params = market)

    private val state = allServicesIntroUM(market)

    @Composable
    override fun Content(modifier: Modifier) {
        AllServicesIntroScreen(
            state = state,
            onContinueClick = model::onContinueClick,
            onCloseClick = model::onCloseClick,
            modifier = modifier,
        )
    }
}