package com.tangem.features.feed.components.v2.blocks.model

import androidx.compose.runtime.Stable
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.domain.polymarket.usecase.ObservePredictionsFeedAvailabilityUseCase
import com.tangem.features.polymarket.api.PredictionsAvailability
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import javax.inject.Inject

@Stable
@ModelScoped
@OptIn(ExperimentalCoroutinesApi::class)
internal class PredictionsBlockModel @Inject constructor(
    override val dispatchers: CoroutineDispatcherProvider,
    private val predictionsAvailability: PredictionsAvailability,
    private val observePredictionsFeedAvailability: ObservePredictionsFeedAvailabilityUseCase,
) : Model() {

    val isVisible: StateFlow<Boolean>
        field = MutableStateFlow(false)

    private val isExperimentOn = MutableStateFlow(false)

    init {
        isExperimentOn
            .flatMapLatest(observePredictionsFeedAvailability::invoke)
            .onEach { isVisible.value = it }
            .launchIn(modelScope)
        refreshVisibility()
    }

    fun refreshVisibility() {
        modelScope.launch {
            isExperimentOn.value = predictionsAvailability.isAvailable()
        }
    }
}