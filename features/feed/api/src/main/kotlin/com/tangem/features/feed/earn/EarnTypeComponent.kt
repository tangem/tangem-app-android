package com.tangem.features.feed.earn

import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.decompose.factory.ComponentFactory
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.domain.models.earn.PreselectedEarnType

/** Earn locked to one [Params.type]: its intro first, then the Featured and Earn assets of that type only. */
interface EarnTypeComponent : ComposableContentComponent {

    data class Params(val type: PreselectedEarnType, val source: AnalyticsParam.ScreensSources?)

    interface Factory : ComponentFactory<Params, EarnTypeComponent>
}