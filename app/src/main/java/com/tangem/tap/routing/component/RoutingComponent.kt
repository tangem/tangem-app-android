package com.tangem.tap.routing.component

import com.tangem.features.introduction.InitScreenLaunchMode
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.ui.decompose.ComposableContentComponent
import kotlinx.coroutines.flow.StateFlow

internal interface RoutingComponent : ComposableContentComponent {

    /** Becomes `true` once the first screen, the start route or a startup gate, can replace the splash screen */
    val isInitialized: StateFlow<Boolean>

    interface Factory {
        fun create(context: AppComponentContext, launchMode: InitScreenLaunchMode): RoutingComponent
    }
}