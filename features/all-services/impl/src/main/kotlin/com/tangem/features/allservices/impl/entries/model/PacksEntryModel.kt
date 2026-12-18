package com.tangem.features.allservices.impl.entries.model

import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.navigation.Router
import com.tangem.features.allservices.api.AllServicesFeatureToggles
import com.tangem.features.allservices.impl.analytics.AllServicesAnalyticsEvent
import com.tangem.features.allservices.impl.analytics.AllServicesAnalyticsSender
import com.tangem.features.collectibles.api.CollectiblesChooseWalletFeatureEntry
import com.tangem.features.collectibles.api.CollectiblesEntrySource
import com.tangem.features.collectibles.api.CollectiblesFeatureToggles
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

/** Pushed rather than replacing the catalog: closing the Packs onboarding goes back to All Services. */
@ModelScoped
internal class PacksEntryModel @Inject constructor(
    override val dispatchers: CoroutineDispatcherProvider,
    allServicesFeatureToggles: AllServicesFeatureToggles,
    collectiblesFeatureToggles: CollectiblesFeatureToggles,
    private val router: Router,
    private val analyticsSender: AllServicesAnalyticsSender,
) : Model() {

    val isVisible: StateFlow<Boolean> = MutableStateFlow(
        allServicesFeatureToggles.isPhaseTwoEnabled && collectiblesFeatureToggles.isCollectiblesEnabled,
    )

    fun onClick() {
        analyticsSender.itemClicked(AllServicesAnalyticsEvent.Item.Packs)
        router.push(CollectiblesChooseWalletFeatureEntry(source = CollectiblesEntrySource.AllServices))
    }
}