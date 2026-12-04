package com.tangem.features.collectibles.impl.main

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.arkivanov.decompose.router.slot.childSlot
import com.arkivanov.essenty.backhandler.BackCallback
import com.arkivanov.essenty.lifecycle.doOnResume
import com.arkivanov.essenty.lifecycle.subscribe
import com.tangem.core.ui.components.containers.pullToRefresh.PullToRefreshConfig
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.context.child
import com.tangem.core.decompose.context.childByContext
import com.tangem.core.decompose.model.getOrCreateModel
import com.tangem.core.ui.decompose.ComposableBottomSheetComponent
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.features.collectibles.api.CollectiblesEntrySource
import com.tangem.features.collectibles.impl.common.ui.CollectiblesRegionRestrictionsSheetComponent
import com.tangem.features.collectibles.impl.addfunds.CollectiblesAddFundsComponent
import com.tangem.features.collectibles.impl.discovery.CollectiblesDiscoveryComponent
import com.tangem.features.collectibles.impl.main.model.CollectiblesMainModel
import com.tangem.features.collectibles.impl.main.sheet.CollectiblesPackUnopenedSheetComponent
import com.tangem.features.collectibles.impl.main.sheet.CollectiblesPaymentInProgressSheetComponent
import com.tangem.features.collectibles.impl.main.ui.CollectiblesMainScreen
import com.tangem.features.tokenreceive.TokenReceiveComponent
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject

/** The Collectibles catalogue: balance, actions and — via the embedded discovery component — the packs on sale. */
internal class CollectiblesMainComponent @AssistedInject constructor(
    @Assisted context: AppComponentContext,
    @Assisted params: Params,
    discoveryComponentFactory: CollectiblesDiscoveryComponent.Factory,
    private val tokenReceiveComponentFactory: TokenReceiveComponent.Factory,
) : ComposableContentComponent, AppComponentContext by context {

    private val model: CollectiblesMainModel = getOrCreateModel(params = params)

    private val discoveryComponent = discoveryComponentFactory.create(
        context = child(key = "discovery"),
        params = CollectiblesDiscoveryComponent.Params(
            modelCallbacks = object : CollectiblesDiscoveryComponent.ModelCallbacks {
                override fun onPackClick(externalId: String) {
                    model.onPackClick(externalId)
                }
            },
        ),
    )

    init {
        // Onboarding installs Main under Stories, so the screen is seen only on its first resume
        lifecycle.doOnResume(isOneTime = true, block = model::onScreenShown)
        lifecycle.subscribe(onResume = model::onScreenResumed, onPause = model::onScreenPaused)
        backHandler.register(BackCallback(onBack = ::onBack))
    }

    private val bottomSheetSlot = childSlot(
        source = model.bottomSheetNavigation,
        serializer = CollectiblesMainBottomSheetConfig.serializer(),
        key = "bottomSheet",
        handleBackButton = false,
        childFactory = ::bottomSheetChild,
    )

    @Composable
    override fun Content(modifier: Modifier) {
        val state by model.uiState.collectAsStateWithLifecycle()
        val discoveryState by discoveryComponent.uiState.collectAsStateWithLifecycle()
        val bottomSheet by bottomSheetSlot.subscribeAsState()

        val pullToRefresh = remember(state.isBalanceRefreshing) {
            PullToRefreshConfig(isRefreshing = state.isBalanceRefreshing, onRefresh = { onRefresh() })
        }

        CollectiblesMainScreen(
            state = state,
            pullToRefresh = pullToRefresh,
            discoveryComponent = discoveryComponent,
            discoveryState = discoveryState,
            onBackClick = ::onBack,
            modifier = modifier,
        )

        bottomSheet.child?.instance?.BottomSheet()
    }

    private fun bottomSheetChild(
        config: CollectiblesMainBottomSheetConfig,
        componentContext: ComponentContext,
    ): ComposableBottomSheetComponent = when (config) {
        is CollectiblesMainBottomSheetConfig.Receive -> tokenReceiveComponentFactory.create(
            context = childByContext(componentContext),
            params = TokenReceiveComponent.Params(
                config = config.config,
                onDismiss = { dismissBottomSheet(config) },
            ),
        )
        CollectiblesMainBottomSheetConfig.PaymentInProgress -> CollectiblesPaymentInProgressSheetComponent(
            appComponentContext = childByContext(componentContext),
            onDismiss = { dismissBottomSheet(config) },
        )
        is CollectiblesMainBottomSheetConfig.RegionRestricted -> CollectiblesRegionRestrictionsSheetComponent(
            appComponentContext = childByContext(componentContext),
            countryCode = config.countryCode,
            onDismiss = { dismissBottomSheet(config) },
        )
        is CollectiblesMainBottomSheetConfig.PackUnopened -> CollectiblesPackUnopenedSheetComponent(
            appComponentContext = childByContext(componentContext),
            onOpenPackClick = { model.onOpenUnopenedPack(config) },
            onDismiss = { dismissBottomSheet(config) },
        )
        CollectiblesMainBottomSheetConfig.TopUp -> CollectiblesAddFundsComponent(
            appComponentContext = childByContext(componentContext),
            params = CollectiblesAddFundsComponent.Params(
                callback = object : CollectiblesAddFundsComponent.Callback {
                    override fun onFromTangemWalletClick() {
                        model.onFromTangemWalletClick()
                    }

                    override fun onFromAnotherWalletClick() {
                        model.onFromAnotherWalletClick()
                    }

                    override fun onDismissAddFunds() {
                        dismissBottomSheet(config)
                    }
                },
            ),
        )
    }

    private fun dismissBottomSheet(config: CollectiblesMainBottomSheetConfig) {
        if (bottomSheetSlot.value.child?.configuration == config) model.onDismissBottomSheet()
    }

    private fun onBack() {
        if (!discoveryComponent.closeSearch()) model.onBackClick()
    }

    private fun onRefresh() {
        model.onRefresh()
        discoveryComponent.onRefresh()
    }

    data class Params(val userWalletId: UserWalletId, val entrySource: CollectiblesEntrySource)

    @AssistedFactory
    interface Factory {
        fun create(context: AppComponentContext, params: Params): CollectiblesMainComponent
    }
}