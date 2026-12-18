package com.tangem.features.feed.earn.earntype.intro

import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.domain.models.earn.PreselectedEarnType
import com.tangem.domain.staking.analytics.StakingAnalyticsEvent
import com.tangem.features.feed.earn.EarnTypeComponent
import com.tangem.features.feed.v2.FeedEntryController
import com.tangem.features.feed.v2.FeedEntryRequest
import com.tangem.features.feed.v2.FeedSection
import com.tangem.features.yield.supply.api.analytics.YieldSupplyAnalytics
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import javax.inject.Inject

/**
 * The intro stands in for the staking / Yield Mode info screen when the type is opened on its own, so it sends that
 * screen's event. No token is chosen yet, hence no per-token params.
 */
@ModelScoped
internal class EarnTypeIntroModel @Inject constructor(
    override val dispatchers: CoroutineDispatcherProvider,
    paramsContainer: ParamsContainer,
    analyticsEventHandler: AnalyticsEventHandler,
    private val router: Router,
    private val feedEntryController: FeedEntryController,
) : Model() {

    private val params = paramsContainer.require<EarnTypeComponent.Params>()

    init {
        val event = when (params.type) {
            PreselectedEarnType.Staking -> StakingAnalyticsEvent.StakingInfoScreenOpened(
                validatorsCount = null,
                source = params.source,
            )
            PreselectedEarnType.Yield -> YieldSupplyAnalytics.EarningScreenInfoOpened(
                token = null,
                blockchain = null,
                source = params.source,
            )
        }
        analyticsEventHandler.send(event)
    }

    /**
     * The hub lives in the wallet screen this one was opened over, so the request is parked before closing: the
     * hub picks it up as the wallet comes back.
     */
    fun continueInFeed() {
        feedEntryController.request(
            FeedEntryRequest(
                section = FeedSection.Earn,
                earnType = params.type,
                shouldResetFilters = true,
                source = params.source,
                shouldCollapseTopBlocks = true,
            ),
        )
        router.pop()
    }
}