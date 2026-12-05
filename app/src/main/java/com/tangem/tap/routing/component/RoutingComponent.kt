package com.tangem.tap.routing.component

import android.content.Intent
import androidx.compose.runtime.Immutable
import com.tangem.features.introduction.InitScreenLaunchMode
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.ui.decompose.ComposableContentComponent
import kotlinx.coroutines.flow.StateFlow

internal interface RoutingComponent : ComposableContentComponent {

    /** Becomes `true` once the first screen, the start route or a startup gate, can replace the splash screen */
    val isInitialized: StateFlow<Boolean>

    @Immutable
    sealed class Child {

        // TODO: Remove and find initial intent in RoutingComponent: [REDACTED_JIRA]
        data object Initial : Child()

        data class LegacyIntent(val intent: Intent) : Child()

        data class ComposableComponent(
            val component: ComposableContentComponent,
        ) : Child()

        data object DummyComponent : Child()
    }

    interface Factory {
        fun create(context: AppComponentContext, launchMode: InitScreenLaunchMode): RoutingComponent
    }
}