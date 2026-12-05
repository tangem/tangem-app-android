package com.tangem.features.feed.components.v2.blocks.model

import androidx.compose.runtime.Stable
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.features.polymarket.api.PredictionsAvailability
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@Stable
@ModelScoped
internal class PredictionsBlockModel @Inject constructor(
    override val dispatchers: CoroutineDispatcherProvider,
    private val predictionsAvailability: PredictionsAvailability,
) : Model() {

    val isVisible: StateFlow<Boolean>
        field = MutableStateFlow(false)

    init {
        refreshVisibility()
    }

    fun refreshVisibility() {
        modelScope.launch {
            isVisible.value = predictionsAvailability.isAvailable()
        }
    }
}