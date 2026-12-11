package com.tangem.features.allservices.impl.entries.model

import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.navigation.Router
import com.tangem.features.allservices.api.AllServicesFeatureToggles
import com.tangem.features.allservices.impl.analytics.AllServicesAnalyticsEvent
import com.tangem.features.allservices.impl.analytics.AllServicesAnalyticsSender
import com.tangem.features.polymarket.api.PolymarketEntrySource
import com.tangem.features.polymarket.api.PolymarketFeatureEntry
import com.tangem.features.polymarket.api.PredictionsAvailability
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Hidden until Predictions confirms it is available: its A/B answer is only read asynchronously, so the row may
 * appear a moment after the catalog. Pushed rather than replacing the catalog, so closing the onboarding goes back
 * to All Services.
 */
@ModelScoped
internal class PredictionsEntryModel @Inject constructor(
    override val dispatchers: CoroutineDispatcherProvider,
    allServicesFeatureToggles: AllServicesFeatureToggles,
    predictionsAvailability: PredictionsAvailability,
    private val router: Router,
    private val analyticsSender: AllServicesAnalyticsSender,
) : Model() {

    val isVisible: StateFlow<Boolean>
        field = MutableStateFlow(false)

    init {
        if (allServicesFeatureToggles.isPhaseTwoEnabled) {
            modelScope.launch { isVisible.value = predictionsAvailability.isAvailable() }
        }
    }

    fun onClick() {
        analyticsSender.itemClicked(AllServicesAnalyticsEvent.Item.Predictions)
        router.push(
            PolymarketFeatureEntry(
                entrySource = PolymarketEntrySource.ALL_SERVICES,
                welcomeFirstSource = AnalyticsParam.ScreensSources.AllServices,
            ),
        )
    }
}