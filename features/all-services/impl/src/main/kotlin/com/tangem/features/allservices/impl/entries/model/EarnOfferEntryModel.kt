package com.tangem.features.allservices.impl.entries.model

import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.format.bigdecimal.format
import com.tangem.core.ui.format.bigdecimal.percent
import com.tangem.domain.earn.usecase.GetBestEarnOfferUseCase
import com.tangem.domain.models.earn.EarnType
import com.tangem.domain.models.earn.PreselectedEarnType
import com.tangem.features.allservices.api.AllServicesFeatureToggles
import com.tangem.features.allservices.impl.R
import com.tangem.features.allservices.impl.analytics.AllServicesAnalyticsEvent
import com.tangem.features.allservices.impl.analytics.AllServicesAnalyticsSender
import com.tangem.features.feed.entry.components.FeedFeatureEntry
import com.tangem.utils.StringsSigns.PERCENT
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.math.BigDecimal
import javax.inject.Inject

/**
 * Subtitle of an Earn entry for one [EarnType]: the best APY across its offers, or a generic description of the
 * type when there is no positive rate or the request fails, so the entry never shows a wrong rate.
 */
@ModelScoped
internal class EarnOfferEntryModel @Inject constructor(
    override val dispatchers: CoroutineDispatcherProvider,
    paramsContainer: ParamsContainer,
    private val router: Router,
    private val analyticsSender: AllServicesAnalyticsSender,
    private val getBestEarnOfferUseCase: GetBestEarnOfferUseCase,
    private val allServicesFeatureToggles: AllServicesFeatureToggles,
) : Model() {

    private val type = paramsContainer.require<EarnType>()

    /** `null` while the best offer is loading. */
    val subtitle: StateFlow<TextReference?>
        field = MutableStateFlow(null)

    init {
        modelScope.launch {
            val bestApy = getBestEarnOfferUseCase(type)
                .onLeft { TangemLogger.e("All Services: failed to load the best $type offer", it) }
                .getOrNull()
                ?.apy
                ?.toBigDecimalOrNull()
                ?.takeIf { it > BigDecimal.ZERO }

            subtitle.value = bestApy?.let(::rateSubtitle) ?: fallbackSubtitle()
        }
    }

    private fun rateSubtitle(apy: BigDecimal): TextReference? {
        // The Earn list reports a fraction (`0.0384` is 3.84%)
        val rate = wrappedList<Any>(apy.format { percent(withPercentSign = false) } + PERCENT)
        return when (type) {
            EarnType.STAKING -> resourceReference(R.string.all_services_staking_subtitle, rate)
            EarnType.YIELD -> resourceReference(R.string.all_services_yield_mode_subtitle, rate)
            EarnType.VAULT -> null
        }
    }

    private fun fallbackSubtitle(): TextReference? = when (type) {
        EarnType.STAKING -> resourceReference(R.string.earn_filter_staking_type_text)
        EarnType.YIELD -> resourceReference(R.string.earn_filter_yield_type_text)
        EarnType.VAULT -> null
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
                shouldContinueInFeed = allServicesFeatureToggles.isPhaseTwoEnabled,
                source = AnalyticsParam.ScreensSources.AllServices,
            ),
        )
    }
}