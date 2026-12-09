package com.tangem.features.foryou.impl.toggles

import com.tangem.core.configtoggle.FeatureToggles
import com.tangem.core.configtoggle.feature.FeatureTogglesManager
import javax.inject.Inject

internal interface ForYouFeatureToggles {

    /** Token outlook: (i) informer and the "Not enough indicators" / "Can't load data" states */
    val isTokenOutlookStatesEnabled: Boolean

    /** Period dropdown instead of the segmented control, and the expandable "Other" row. */
    val isPeriodDropdownEnabled: Boolean

    /** "Go to token summary" button on the token outlook and the direct jump to Market data for tokens without one. */
    val isTokenSummaryButtonEnabled: Boolean

    val isEarnOpportunitiesChartEnabled: Boolean

    /**
     * "Go to swap" on the token outlook narrows the holdings down to the accounts selected in Portfolio review and
     * to the ones available for swap.
     */
    val isSwapTokenFilterEnabled: Boolean
}

internal class DefaultForYouFeatureToggles @Inject constructor(
    private val featureTogglesManager: FeatureTogglesManager,
) : ForYouFeatureToggles {

    override val isTokenOutlookStatesEnabled: Boolean
        get() = featureTogglesManager.isFeatureEnabled(FeatureToggles.AND_19864_TOKEN_OUTLOOK_STATES_ENABLED)

    override val isPeriodDropdownEnabled: Boolean
        get() = featureTogglesManager.isFeatureEnabled(FeatureToggles.AND_19861_FOR_YOU_PERIOD_DROPDOWN_ENABLED)

    override val isTokenSummaryButtonEnabled: Boolean
        get() = featureTogglesManager.isFeatureEnabled(FeatureToggles.AND_19865_TOKEN_SUMMARY_BUTTON_ENABLED)

    override val isEarnOpportunitiesChartEnabled: Boolean
        get() = featureTogglesManager.isFeatureEnabled(FeatureToggles.AND_19862_EARN_OPPORTUNITIES_CHART_ENABLED)

    override val isSwapTokenFilterEnabled: Boolean
        get() = featureTogglesManager.isFeatureEnabled(FeatureToggles.AND_19866_FOR_YOU_SWAP_TOKEN_FILTER_ENABLED)
}