package com.tangem.features.walletconnect.components

import com.tangem.core.navigation.FeatureEntry
import com.tangem.core.decompose.factory.ComponentFactory
import com.tangem.core.ui.decompose.ComposableContentComponent

interface WcRoutingComponent : ComposableContentComponent {

    fun onAppRouteChange(appRoute: FeatureEntry)

    interface Factory : ComponentFactory<Unit, WcRoutingComponent>
}