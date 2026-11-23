package com.tangem.features.feed.earn

import com.tangem.core.decompose.factory.ComponentFactory
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.domain.models.earn.PreselectedEarnType

/** Earn locked to one [Params.type]: its intro first, then the Featured and Earn assets of that type only. */
interface EarnTypeComponent : ComposableContentComponent {

    data class Params(val type: PreselectedEarnType)

    interface Factory : ComponentFactory<Params, EarnTypeComponent>
}