package com.tangem.features.collectibles.impl.onboarding

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.arkivanov.decompose.router.slot.childSlot
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.context.childByContext
import com.tangem.core.decompose.model.getOrCreateModel
import com.tangem.core.ui.decompose.ComposableBottomSheetComponent
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.features.collectibles.api.CollectiblesEntrySource
import com.tangem.features.collectibles.impl.common.ui.CollectiblesRegionRestrictionsSheetComponent
import com.tangem.features.collectibles.impl.onboarding.model.CollectiblesOnboardingModel
import com.tangem.features.collectibles.impl.onboarding.ui.CollectiblesOnboardingScreen
import com.tangem.features.commonfeatures.api.portfolioselector.PortfolioSelectorComponent
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject

/** Onboarding screen shown before the user has a Collectibles account, or before they choose the wallet. */
internal class CollectiblesOnboardingComponent @AssistedInject constructor(
    @Assisted context: AppComponentContext,
    @Assisted params: Params,
    private val portfolioSelectorComponentFactory: PortfolioSelectorComponent.Factory,
) : ComposableContentComponent, AppComponentContext by context {

    private val model: CollectiblesOnboardingModel = getOrCreateModel(params = params)

    private val bottomSheetSlot = childSlot(
        source = model.bottomSheetNavigation,
        serializer = CollectiblesOnboardingBottomSheetConfig.serializer(),
        key = "bottomSheet",
        handleBackButton = false,
        childFactory = ::bottomSheetChild,
    )

    @Composable
    override fun Content(modifier: Modifier) {
        val state by model.uiState.collectAsStateWithLifecycle()
        val bottomSheet by bottomSheetSlot.subscribeAsState()

        CollectiblesOnboardingScreen(state = state, modifier = modifier)

        bottomSheet.child?.instance?.BottomSheet()
    }

    private fun bottomSheetChild(
        config: CollectiblesOnboardingBottomSheetConfig,
        componentContext: ComponentContext,
    ): ComposableBottomSheetComponent = when (config) {
        is CollectiblesOnboardingBottomSheetConfig.RegionRestricted -> CollectiblesRegionRestrictionsSheetComponent(
            appComponentContext = childByContext(componentContext),
            countryCode = config.countryCode,
            onDismiss = model::onDismissBottomSheet,
        )
        CollectiblesOnboardingBottomSheetConfig.WalletSelector -> portfolioSelectorComponentFactory.create(
            context = childByContext(componentContext),
            params = PortfolioSelectorComponent.Params(
                portfolioFetcher = model.portfolioFetcher,
                controller = model.portfolioSelectorController,
                bsCallback = model.portfolioSelectorCallback,
                settings = PortfolioSelectorComponent.Settings(isWalletSelectionOnly = true, isDs3Modal = true),
            ),
        )
    }

    /** @property userWalletId `null` lets the user choose the wallet once they tap "Create account" */
    data class Params(val userWalletId: UserWalletId?, val entrySource: CollectiblesEntrySource)

    @AssistedFactory
    interface Factory {
        fun create(context: AppComponentContext, params: Params): CollectiblesOnboardingComponent
    }
}