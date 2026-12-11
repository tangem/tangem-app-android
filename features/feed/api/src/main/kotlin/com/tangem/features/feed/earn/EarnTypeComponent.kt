package com.tangem.features.feed.earn

import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.decompose.factory.ComponentFactory
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.domain.models.earn.PreselectedEarnType
import com.tangem.utils.annotations.RemoveWithToggle

/**
 * Earn locked to one [Params.type]: its intro first, then the Featured and Earn assets of that type only — or, with
 * [Params.shouldContinueInFeed], the Earn tab of the feed hub filtered by that type.
 */
interface EarnTypeComponent : ComposableContentComponent {

    data class Params(
        val type: PreselectedEarnType,
        val source: AnalyticsParam.ScreensSources?,
        @RemoveWithToggle(toggleName = "TWI_2020_ALL_SERVICES_PHASE_TWO_ENABLED", description = "Always true")
        val shouldContinueInFeed: Boolean = false,
    )

    interface Factory : ComponentFactory<Params, EarnTypeComponent>
}