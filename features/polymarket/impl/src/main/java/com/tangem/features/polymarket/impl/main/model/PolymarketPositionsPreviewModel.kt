package com.tangem.features.polymarket.impl.main.model

import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.domain.balancehiding.GetBalanceHidingSettingsUseCase
import com.tangem.domain.polymarket.model.PolymarketPosition
import com.tangem.domain.polymarket.model.PolymarketPositionsTab
import com.tangem.features.polymarket.api.PolymarketFeatureToggles
import com.tangem.features.polymarket.impl.main.PolymarketPositionsPreviewComponent
import com.tangem.features.polymarket.impl.main.ui.state.PolymarketPositionsPreviewUM
import com.tangem.features.polymarket.impl.main.ui.state.PolymarketPositionsSectionUM
import com.tangem.features.polymarket.impl.navigation.PolymarketRoute
import com.tangem.features.polymarket.impl.positionresult.model.canOpenPositionResult
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@ModelScoped
@Suppress("LongParameterList")
internal class PolymarketPositionsPreviewModel @Inject constructor(
    paramsContainer: ParamsContainer,
    private val router: Router,
    override val dispatchers: CoroutineDispatcherProvider,
    private val loader: PolymarketPositionsPreviewLoader,
    private val myPredictionsLoader: PolymarketMyPredictionsLoader,
    private val toggles: PolymarketFeatureToggles,
    getBalanceHidingSettingsUseCase: GetBalanceHidingSettingsUseCase,
) : Model() {

    private val params = paramsContainer.require<PolymarketPositionsPreviewComponent.Params>()

    private val isCompactRowEnabled = MutableStateFlow(toggles.isPolymarketMainScreenEnabled)

    val uiState: StateFlow<PolymarketPositionsSectionUM> = combine(
        flow = isCompactRowEnabled,
        flow2 = loader.state,
        flow3 = myPredictionsLoader.state,
        flow4 = getBalanceHidingSettingsUseCase.isBalanceHidden(),
    ) { isCompact, previewState, rowState, isBalanceHidden ->
        when {
            isCompact -> PolymarketPositionsSectionUM.Summary(rowState.copy(isBalanceHidden = isBalanceHidden))
            previewState is PolymarketPositionsPreviewUM.Content -> PolymarketPositionsSectionUM.Legacy(
                previewState.copy(isBalanceHidden = isBalanceHidden),
            )
            else -> PolymarketPositionsSectionUM.Legacy(previewState)
        }
    }.stateIn(
        scope = modelScope,
        started = SharingStarted.Eagerly,
        initialValue = if (isCompactRowEnabled.value) {
            PolymarketPositionsSectionUM.Summary(myPredictionsLoader.state.value)
        } else {
            PolymarketPositionsSectionUM.Legacy(loader.state.value)
        },
    )

    init {
        params.blocksRefresh.register {
            if (isCompactRowEnabled.value) {
                myPredictionsLoader.refresh(modelScope, params.userWalletId)
            } else {
                loader.refresh(modelScope, params.userWalletId, ::openPosition)
            }
        }
    }

    fun onResume() {
        val isCompact = toggles.isPolymarketMainScreenEnabled
        isCompactRowEnabled.value = isCompact
        if (isCompact) {
            loader.pause()
            myPredictionsLoader.resume(modelScope, params.userWalletId)
        } else {
            myPredictionsLoader.pause()
            loader.resume(modelScope, params.userWalletId, ::openPosition)
        }
    }

    fun onPause() {
        loader.pause()
        myPredictionsLoader.pause()
    }

    fun onActiveClick() {
        openPositions(PolymarketPositionsTab.ACTIVE)
    }

    fun onFinishedClick() {
        openPositions(PolymarketPositionsTab.FINISHED)
    }

    private fun openPositions(tab: PolymarketPositionsTab) {
        router.push(PolymarketRoute.Positions(userWalletId = params.userWalletId, initialTab = tab))
    }

    private fun openPosition(position: PolymarketPosition.Open) {
        val route = if (position.canOpenPositionResult) {
            PolymarketRoute.PositionResult(params.userWalletId, position)
        } else {
            PolymarketRoute.PositionDetails(params.userWalletId, position.id)
        }
        router.push(route)
    }
}