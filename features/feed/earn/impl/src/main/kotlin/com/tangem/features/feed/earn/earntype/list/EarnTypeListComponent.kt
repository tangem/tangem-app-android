@file:RemoveWithToggle(
    toggleName = "TWI_2020_ALL_SERVICES_PHASE_TWO_ENABLED",
    description = "The locked-type Earn list is replaced by the Earn tab of the shtorka",
)

package com.tangem.features.feed.earn.earntype.list

import androidx.compose.foundation.lazy.rememberLazyListState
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
import com.tangem.core.res.R
import com.tangem.core.ui.decompose.ComposableBottomSheetComponent
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.domain.models.earn.PreselectedEarnType
import com.tangem.features.commonfeatures.api.addtoportfolio.AddToPortfolioComponent
import com.tangem.features.feed.earn.EarnTypeComponent
import com.tangem.features.feed.earn.components.EarnBottomSheetRoute
import com.tangem.features.feed.earn.components.EarnNetworkFilterComponent
import com.tangem.features.feed.earn.components.EarnTypeFilterComponent
import com.tangem.utils.annotations.RemoveWithToggle
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject

internal class EarnTypeListComponent @AssistedInject constructor(
    @Assisted context: AppComponentContext,
    @Assisted private val params: EarnTypeComponent.Params,
    private val addToPortfolioComponentFactory: AddToPortfolioComponent.Factory,
) : ComposableContentComponent, AppComponentContext by context {

    private val model: EarnTypeModel = getOrCreateModel(params = params)

    private val title = when (params.type) {
        PreselectedEarnType.Staking -> resourceReference(R.string.common_staking)
        PreselectedEarnType.Yield -> resourceReference(R.string.common_yield_mode)
    }

    private val bottomSheetSlot = childSlot(
        source = model.bottomSheetNavigation,
        serializer = null,
        handleBackButton = false,
        childFactory = ::bottomSheetChild,
    )

    @Composable
    override fun Content(modifier: Modifier) {
        val state by model.state.collectAsStateWithLifecycle()
        val bottomSheet by bottomSheetSlot.subscribeAsState()

        EarnTypeScreen(
            title = title,
            state = state,
            listState = rememberLazyListState(),
            onCloseClick = model::onCloseClick,
            modifier = modifier,
        )
        bottomSheet.child?.instance?.BottomSheet()
    }

    private fun bottomSheetChild(
        config: EarnBottomSheetRoute,
        componentContext: ComponentContext,
    ): ComposableBottomSheetComponent = when (config) {
        is EarnBottomSheetRoute.AddToPortfolio -> addToPortfolioComponentFactory.create(
            context = childByContext(componentContext),
            params = AddToPortfolioComponent.Params(addToPortfolioManager = config.manager),
        )
        is EarnBottomSheetRoute.NetworkFilter -> EarnNetworkFilterComponent(
            context = childByContext(componentContext),
            params = config.params,
        )
        is EarnBottomSheetRoute.TypeFilter -> EarnTypeFilterComponent(
            context = childByContext(componentContext),
            params = config.params,
        )
    }

    @AssistedFactory
    interface Factory {
        fun create(context: AppComponentContext, params: EarnTypeComponent.Params): EarnTypeListComponent
    }
}