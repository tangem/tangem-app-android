package com.tangem.features.collectibles.impl.activitylog.model

import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.decompose.navigation.Router
import com.tangem.domain.collectibles.models.CollectibleActivityEvent
import com.tangem.domain.collectibles.usecase.GetCollectiblesActivityLogUseCase
import com.tangem.features.collectibles.impl.activitylog.CollectiblesActivityLogComponent
import com.tangem.features.collectibles.impl.activitylog.model.converter.CollectiblesActivityItemsConverter
import com.tangem.features.collectibles.impl.activitylog.ui.state.CollectiblesActivityLogUM
import com.tangem.features.collectibles.impl.activitylog.ui.state.CollectiblesActivityLogUM.ContentUM
import com.tangem.features.collectibles.impl.common.time.CollectiblesClock
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@ModelScoped
internal class CollectiblesActivityLogModel @Inject constructor(
    paramsContainer: ParamsContainer,
    private val router: Router,
    clock: CollectiblesClock,
    private val getActivityLogUseCase: GetCollectiblesActivityLogUseCase,
    override val dispatchers: CoroutineDispatcherProvider,
) : Model() {

    private val params = paramsContainer.require<CollectiblesActivityLogComponent.Params>()

    private val itemsConverter = CollectiblesActivityItemsConverter(onEventClick = ::onEventClick, clock = clock)

    val uiState: StateFlow<CollectiblesActivityLogUM>
        field = MutableStateFlow(
            CollectiblesActivityLogUM(content = ContentUM.Loading, onCloseClick = ::onCloseClick),
        )

    init {
        load()
    }

    private fun load() {
        uiState.update { state -> state.copy(content = ContentUM.Loading) }
        modelScope.launch {
            getActivityLogUseCase(params.userWalletId).fold(
                ifLeft = { error ->
                    TangemLogger.e("Collectibles: activity log failed to load", error.cause)
                    uiState.update { state -> state.copy(content = ContentUM.Error(onReloadClick = ::load)) }
                },
                ifRight = { events ->
                    val items = itemsConverter.convert(events)
                    uiState.update { state -> state.copy(content = ContentUM.Content(items = items)) }
                },
            )
        }
    }

    @Suppress("UnusedParameter", "EmptyFunctionBlock")
    private fun onEventClick(event: CollectibleActivityEvent) {
        // TODO([REDACTED_TASK_KEY]): open the event details sheet
    }

    private fun onCloseClick() {
        router.pop()
    }
}