package com.tangem.features.tangempay.components

import com.tangem.features.tangempay.ui.TangemPayOnboardingScreenState
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.arkivanov.decompose.router.slot.childSlot
import com.arkivanov.decompose.ComponentContext
import com.arkivanov.essenty.lifecycle.doOnPause
import com.arkivanov.essenty.lifecycle.doOnResume
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.context.childByContext
import com.tangem.core.decompose.model.getOrCreateModel
import com.tangem.core.ui.decompose.ComposableBottomSheetComponent
import com.tangem.features.tangempay.eligibility.TangemPayWalletSelectorComponent
import com.tangem.features.tangempay.model.TangemPayOnboardingModel
import com.tangem.features.tangempay.ui.TangemPayOnboardingNavigation
import com.tangem.features.tangempay.ui.TangemPayOnboardingScreen
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject

internal class DefaultTangemPayOnboardingComponent @AssistedInject constructor(
    @Assisted appComponentContext: AppComponentContext,
    @Assisted params: TangemPayOnboardingComponent.Params,
    private val walletSelectorComponentFactory: TangemPayWalletSelectorComponent.Factory,
) : TangemPayOnboardingComponent, AppComponentContext by appComponentContext {

    private val model: TangemPayOnboardingModel = getOrCreateModel(params)

    private val bottomSheetSlot = childSlot(
        source = model.bottomSheetNavigation,
        serializer = TangemPayOnboardingNavigation.serializer(),
        handleBackButton = false,
        childFactory = ::bottomSheetChild,
    )

    init {
        lifecycle.doOnResume { model.setVideoRunning(isRunning = true) }
        lifecycle.doOnPause { model.setVideoRunning(isRunning = false) }
    }

    @Composable
    override fun Content(modifier: Modifier) {
        val state by model.uiState.collectAsStateWithLifecycle()
        val video = model.videoState.collectAsStateWithLifecycle().value
        val bottomSheet by bottomSheetSlot.subscribeAsState()
        BackHandler(enabled = state is TangemPayOnboardingScreenState.IssuingUsdAccount, onBack = state.onBack)
        TangemPayOnboardingScreen(modifier = modifier, state = state, video = video.surface)
        bottomSheet.child?.instance?.BottomSheet()
    }

    private fun bottomSheetChild(
        navigation: TangemPayOnboardingNavigation,
        componentContext: ComponentContext,
    ): ComposableBottomSheetComponent {
        val context = childByContext(componentContext)
        return when (navigation) {
            is TangemPayOnboardingNavigation.WalletSelector -> walletSelectorComponentFactory.create(
                context = context,
                params = TangemPayWalletSelectorComponent.Params(
                    listener = model,
                    walletsIds = navigation.walletsIds,
                    addedWalletsIds = navigation.addedWalletsIds,
                ),
            )
        }
    }

    @AssistedFactory
    interface Factory : TangemPayOnboardingComponent.Factory {
        override fun create(
            context: AppComponentContext,
            params: TangemPayOnboardingComponent.Params,
        ): DefaultTangemPayOnboardingComponent
    }
}