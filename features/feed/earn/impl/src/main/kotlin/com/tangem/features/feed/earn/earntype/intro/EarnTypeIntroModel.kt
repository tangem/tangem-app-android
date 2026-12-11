package com.tangem.features.feed.earn.earntype.intro

import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.domain.models.earn.PreselectedEarnType
import com.tangem.domain.staking.analytics.StakingAnalyticsEvent
import com.tangem.features.feed.earn.EarnTypeComponent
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
}