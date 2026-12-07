package com.tangem.features.allservices.impl.intro

import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.features.allservices.impl.analytics.AllServicesIntroOpenedEvent
import com.tangem.features.feed.v2.FeedEntryController
import com.tangem.features.feed.v2.FeedEntryRequest
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import javax.inject.Inject

@ModelScoped
internal class AllServicesIntroModel @Inject constructor(
    override val dispatchers: CoroutineDispatcherProvider,
    paramsContainer: ParamsContainer,
    analyticsEventHandler: AnalyticsEventHandler,
    private val router: Router,
    private val feedEntryController: FeedEntryController,
) : Model() {

    private val market = paramsContainer.require<AllServicesMarket>()

    init {
        analyticsEventHandler.send(
            AllServicesIntroOpenedEvent(category = market.analyticsCategory, source = SOURCE),
        )
    }

    /**
     * The shtorka lives in the wallet screen All Services was opened over, so the request is parked before the
     * intro closes: the shtorka picks it up as the wallet comes back.
     */
    fun onContinueClick() {
        feedEntryController.request(
            FeedEntryRequest(
                section = market.section,
                shouldResetFilters = true,
                source = SOURCE,
                shouldCollapseTopBlocks = true,
            ),
        )
        router.pop()
    }

    fun onCloseClick() {
        router.pop()
    }

    private companion object {
        val SOURCE = AnalyticsParam.ScreensSources.AllServices
    }
}