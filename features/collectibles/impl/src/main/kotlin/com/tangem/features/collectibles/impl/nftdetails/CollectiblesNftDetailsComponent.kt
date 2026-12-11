package com.tangem.features.collectibles.impl.nftdetails

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.arkivanov.decompose.router.slot.childSlot
import com.arkivanov.essenty.backhandler.BackCallback
import com.tangem.common.ui.blockaid.BlockaidBottomSheetComponent
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.context.childByContext
import com.tangem.core.decompose.model.getOrCreateModel
import com.tangem.core.ui.decompose.ComposableBottomSheetComponent
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.domain.collectibles.models.CollectibleNftOwnership
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.features.collectibles.impl.common.ui.CollectiblesRegionRestrictionsSheetComponent
import com.tangem.features.collectibles.impl.nftdetails.model.CollectiblesNftDetailsModel
import com.tangem.features.collectibles.impl.nftdetails.physicaldelivery.CollectiblesPhysicalDeliveryComingSoonSheetComponent
import com.tangem.features.collectibles.impl.nftdetails.ui.CollectiblesNftDetailsScreen
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject

internal class CollectiblesNftDetailsComponent @AssistedInject constructor(
    @Assisted context: AppComponentContext,
    @Assisted params: Params,
) : ComposableContentComponent, AppComponentContext by context {

    private val model: CollectiblesNftDetailsModel = getOrCreateModel(params = params)

    private val bottomSheetSlot = childSlot(
        source = model.bottomSheetNavigation,
        serializer = CollectiblesNftDetailsBottomSheetConfig.serializer(),
        key = "bottomSheet",
        handleBackButton = false,
        childFactory = ::bottomSheetChild,
    )

    private val buybackBlockaidSlot = childSlot(
        source = model.buybackBlockaidNavigation,
        serializer = null,
        key = "buybackBlockaid",
        handleBackButton = false,
        childFactory = { _, _ -> BlockaidBottomSheetComponent(state = model.buybackBlockaidSheetUM) },
    )

    init {
        // Takes the system back too: leaving mid-sale would cancel it before the tx hash reaches the backend
        backHandler.register(BackCallback { model.onBackClick() })
    }

    @Composable
    override fun Content(modifier: Modifier) {
        val state by model.uiState.collectAsStateWithLifecycle()
        val bottomSheet by bottomSheetSlot.subscribeAsState()
        val buybackBlockaidSheet by buybackBlockaidSlot.subscribeAsState()

        CollectiblesNftDetailsScreen(
            state = state,
            onBackClick = model::onBackClick,
            onCloseClick = model::onCloseClick,
            onBuybackClick = model::onBuybackClick,
            onPhysicalDeliveryClick = model::onPhysicalDeliveryClick,
            onCardTap = model::onCardTap,
            modifier = modifier,
        )

        bottomSheet.child?.instance?.BottomSheet()
        buybackBlockaidSheet.child?.instance?.BottomSheet()
    }

    private fun bottomSheetChild(
        config: CollectiblesNftDetailsBottomSheetConfig,
        componentContext: ComponentContext,
    ): ComposableBottomSheetComponent = when (config) {
        is CollectiblesNftDetailsBottomSheetConfig.RegionRestricted -> CollectiblesRegionRestrictionsSheetComponent(
            appComponentContext = childByContext(componentContext),
            countryCode = config.countryCode,
            onDismiss = { dismissBottomSheet(config) },
        )
        CollectiblesNftDetailsBottomSheetConfig.PhysicalDeliveryComingSoon ->
            CollectiblesPhysicalDeliveryComingSoonSheetComponent(
                appComponentContext = childByContext(componentContext),
                onPartnerClick = model::onPhysicalDeliveryPartnerClick,
                onDismiss = { dismissBottomSheet(config) },
            )
    }

    // A sheet's dismissal arrives twice; the late one must not close a sheet opened since
    private fun dismissBottomSheet(config: CollectiblesNftDetailsBottomSheetConfig) {
        if (bottomSheetSlot.value.child?.configuration == config) model.onDismissBottomSheet()
    }

    data class Params(val userWalletId: UserWalletId, val nftAddress: String, val ownership: CollectibleNftOwnership)

    @AssistedFactory
    interface Factory {
        fun create(context: AppComponentContext, params: Params): CollectiblesNftDetailsComponent
    }
}