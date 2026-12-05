package com.tangem.features.walletconnect.components

import com.tangem.core.decompose.factory.ComponentFactory
import com.tangem.core.ui.decompose.ComposableContentComponent

interface WcRoutingComponent : ComposableContentComponent {

    /** While requests are not allowed, new ones wait and the one on screen is closed. */
    fun onRootScreenChange(isRequestAllowed: Boolean)

    interface Factory : ComponentFactory<Unit, WcRoutingComponent>
}