package com.tangem.features.allservices.api

import com.tangem.core.decompose.factory.ComponentFactory
import com.tangem.core.ui.decompose.ComposableContentComponent

interface AllServicesComponent : ComposableContentComponent {

    data class Params(val scrollTo: AllServicesCategory?)

    interface Factory : ComponentFactory<Params, AllServicesComponent>
}