package com.tangem.features.collectibles.impl.activitylog.model

import com.arkivanov.decompose.router.slot.SlotNavigation
import com.arkivanov.decompose.router.slot.activate
import com.arkivanov.decompose.router.slot.dismiss
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.decompose.navigation.Router
import com.tangem.domain.balancehiding.GetBalanceHidingSettingsUseCase
import com.tangem.domain.collectibles.models.CollectibleActivityEvent
import com.tangem.domain.collectibles.usecase.GetCollectiblesActivityLogUseCase
import com.tangem.features.collectibles.impl.activitylog.CollectiblesActivityLogComponent
import com.tangem.features.collectibles.impl.activitylog.details.CollectiblesActivityDetailsComponent
import com.tangem.features.collectibles.impl.activitylog.model.converter.CollectiblesActivityItemsConverter
import com.tangem.features.collectibles.impl.activitylog.ui.state.CollectiblesActivityLogUM
import com.tangem.features.collectibles.impl.activitylog.ui.state.CollectiblesActivityLogUM.ContentUM
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@ModelScoped
internal class CollectiblesActivityLogModel @Inject constructor(
    paramsContainer: ParamsContainer,
    private val router: Router,
    private val getActivityLogUseCase: GetCollectiblesActivityLogUseCase,
    getBalanceHidingSettingsUseCase: GetBalanceHidingSettingsUseCase,
    override val dispatchers: CoroutineDispatcherProvider,
) : Model(), CollectiblesActivityDetailsComponent.ModelCallback {

    private val params = paramsContainer.require<CollectiblesActivityLogComponent.Params>()

    private val itemsConverter = CollectiblesActivityItemsConverter(onEventClick = ::onEventClick)

    private val content = MutableStateFlow<ContentUM>(ContentUM.Loading)

    val uiState: StateFlow<CollectiblesActivityLogUM> = combine(
        flow = content,
        flow2 = getBalanceHidingSettingsUseCase.isBalanceHidden(),
    ) { contentUM, isBalanceHidden ->
        CollectiblesActivityLogUM(content = contentUM, isBalanceHidden = isBalanceHidden, onCloseClick = ::onCloseClick)
    }.stateIn(
        scope = modelScope,
        started = SharingStarted.Eagerly,
        initialValue = CollectiblesActivityLogUM(
            content = ContentUM.Loading,
            isBalanceHidden = false,
            onCloseClick = ::onCloseClick,
        ),
    )

    val bottomSheetNavigation = SlotNavigation<CollectiblesActivityLogBottomSheetConfig>()

    init {
        load()
    }

    override fun onDetailsDismissRequest() {
        bottomSheetNavigation.dismiss()
    }

    private fun load() {
        content.value = ContentUM.Loading
        modelScope.launch {
            getActivityLogUseCase(params.userWalletId).fold(
                ifLeft = { error ->
                    TangemLogger.e("Collectibles: activity log failed to load", error.cause)
                    content.value = ContentUM.Error(onReloadClick = ::load)
                },
                ifRight = { events -> content.value = ContentUM.Content(items = itemsConverter.convert(events)) },
            )
        }
    }

    private fun onEventClick(event: CollectibleActivityEvent) {
        bottomSheetNavigation.activate(CollectiblesActivityLogBottomSheetConfig.Details(eventId = event.id))
    }

    private fun onCloseClick() {
        router.pop()
    }
}