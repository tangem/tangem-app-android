package com.tangem.features.collectibles.impl.activitylog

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
import com.tangem.features.collectibles.impl.activitylog.model.CollectiblesActivityLogBottomSheetConfig
import com.tangem.features.collectibles.impl.activitylog.model.CollectiblesActivityLogModel
import com.tangem.features.collectibles.impl.activitylog.details.CollectiblesActivityDetailsComponent
import com.tangem.features.collectibles.impl.activitylog.ui.CollectiblesActivityLogScreen

internal class CollectiblesActivityLogComponent(
    context: AppComponentContext,
    private val params: Params,
) : ComposableContentComponent, AppComponentContext by context {

    private val model: CollectiblesActivityLogModel = getOrCreateModel(params)

    private val bottomSheetSlot = childSlot(
        source = model.bottomSheetNavigation,
        serializer = CollectiblesActivityLogBottomSheetConfig.serializer(),
        key = "bottomSheet",
        handleBackButton = false,
        childFactory = ::bottomSheetChild,
    )

    @Composable
    override fun Content(modifier: Modifier) {
        val state by model.uiState.collectAsStateWithLifecycle()
        val bottomSheet by bottomSheetSlot.subscribeAsState()

        CollectiblesActivityLogScreen(state = state, modifier = modifier)

        bottomSheet.child?.instance?.BottomSheet()
    }

    private fun bottomSheetChild(
        config: CollectiblesActivityLogBottomSheetConfig,
        componentContext: ComponentContext,
    ): ComposableBottomSheetComponent = when (config) {
        is CollectiblesActivityLogBottomSheetConfig.Details -> CollectiblesActivityDetailsComponent(
            appComponentContext = childByContext(componentContext),
            params = CollectiblesActivityDetailsComponent.Params(
                userWalletId = params.userWalletId,
                eventId = config.eventId,
                callback = model,
            ),
            onDismiss = { dismissBottomSheet(config) },
        )
    }

    // A sheet's dismissal arrives twice; the late one must not close a sheet opened since
    private fun dismissBottomSheet(config: CollectiblesActivityLogBottomSheetConfig) {
        if (bottomSheetSlot.value.child?.configuration == config) model.onDetailsDismissRequest()
    }

    data class Params(val userWalletId: UserWalletId)
}