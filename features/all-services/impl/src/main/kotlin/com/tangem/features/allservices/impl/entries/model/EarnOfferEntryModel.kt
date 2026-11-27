package com.tangem.features.allservices.impl.entries.model

import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.decompose.navigation.Router
import com.tangem.core.ui.format.bigdecimal.format
import com.tangem.core.ui.format.bigdecimal.percent
import com.tangem.domain.earn.usecase.GetBestEarnOfferUseCase
import com.tangem.domain.models.earn.EarnType
import com.tangem.domain.models.earn.PreselectedEarnType
import com.tangem.features.allservices.impl.analytics.AllServicesAnalyticsEvent
import com.tangem.features.allservices.impl.analytics.AllServicesAnalyticsSender
import com.tangem.features.feed.entry.components.FeedFeatureEntry
import com.tangem.utils.StringsSigns.PERCENT
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Best APY Earn offers for one [EarnType], formatted for an entry's subtitle; `null` until loaded and when
 * there is no offer or the request fails — the entry then shows no rate rather than a wrong one.
 */
@ModelScoped
internal class EarnOfferEntryModel @Inject constructor(
    override val dispatchers: CoroutineDispatcherProvider,
    paramsContainer: ParamsContainer,
    private val router: Router,
    private val analyticsSender: AllServicesAnalyticsSender,
    private val getBestEarnOfferUseCase: GetBestEarnOfferUseCase,
) : Model() {

    private val type = paramsContainer.require<EarnType>()

    val bestApy: StateFlow<String?>
        field = MutableStateFlow(null)

    init {
        modelScope.launch {
            getBestEarnOfferUseCase(type)
                .onLeft { TangemLogger.e("All Services: failed to load the best $type offer", it) }
                .onRight { offer ->
                    // The Earn list reports a fraction (`0.0384` is 3.84%)
                    bestApy.value = offer?.apy?.toBigDecimalOrNull()
                        ?.format { percent(withPercentSign = false) }
                        ?.plus(PERCENT)
                }
        }
    }

    fun onClick() {
        val (preselectedType, item) = when (type) {
            EarnType.STAKING -> PreselectedEarnType.Staking to AllServicesAnalyticsEvent.Item.Staking
            EarnType.YIELD -> PreselectedEarnType.Yield to AllServicesAnalyticsEvent.Item.YieldMode
            EarnType.VAULT -> return
        }
        analyticsSender.itemClicked(item)
        router.openService(
            FeedFeatureEntry.Earn(
                preselectedEarnType = preselectedType,
                isTypeLocked = true,
                source = AnalyticsParam.ScreensSources.AllServices,
            ),
        )
    }
}