package com.tangem.features.foryou.impl.toggles

import com.tangem.core.configtoggle.FeatureToggles
import com.tangem.core.configtoggle.feature.FeatureTogglesManager
import javax.inject.Inject

internal interface ForYouFeatureToggles {

    /** Token outlook: (i) informer and the "Not enough indicators" / "Can't load data" states */
    val isTokenOutlookStatesEnabled: Boolean

    /** Period dropdown instead of the segmented control, and the expandable "Other" row. */
    val isPeriodDropdownEnabled: Boolean
}

internal class DefaultForYouFeatureToggles @Inject constructor(
    private val featureTogglesManager: FeatureTogglesManager,
) : ForYouFeatureToggles {

    override val isTokenOutlookStatesEnabled: Boolean
        get() = featureTogglesManager.isFeatureEnabled(FeatureToggles.AND_19864_TOKEN_OUTLOOK_STATES_ENABLED)

    override val isPeriodDropdownEnabled: Boolean
        get() = featureTogglesManager.isFeatureEnabled(FeatureToggles.AND_19861_FOR_YOU_PERIOD_DROPDOWN_ENABLED)
}