package com.tangem.features.allservices.impl.entries.model

import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.features.allservices.api.AllServicesFeatureToggles
import com.tangem.features.allservices.api.AllServicesIntroFeatureEntry
import com.tangem.features.allservices.impl.analytics.AllServicesAnalyticsSender
import com.tangem.features.allservices.impl.intro.AllServicesMarket
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

@ModelScoped
internal class MarketEntryModel @Inject constructor(
    override val dispatchers: CoroutineDispatcherProvider,
    paramsContainer: ParamsContainer,
    allServicesFeatureToggles: AllServicesFeatureToggles,
    private val router: Router,
    private val analyticsSender: AllServicesAnalyticsSender,
) : Model() {

    private val market = paramsContainer.require<AllServicesMarket>()

    val isVisible: StateFlow<Boolean> = MutableStateFlow(allServicesFeatureToggles.isPhaseTwoEnabled)

    fun onClick() {
        analyticsSender.itemClicked(market.item)
        router.openService(
            when (market) {
                AllServicesMarket.Crypto -> AllServicesIntroFeatureEntry.Cryptocurrencies
                AllServicesMarket.RealWorldAssets -> AllServicesIntroFeatureEntry.RealWorldAssets
            },
        )
    }
}