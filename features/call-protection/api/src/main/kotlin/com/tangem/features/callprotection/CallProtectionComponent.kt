package com.tangem.features.callprotection

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.tangem.core.decompose.factory.ComponentFactory

/**
 * Warns that Tangem never calls its users while a phone or messenger call is active.
 *
 * Wraps the app content: while a call is active a banner slides in above it and pushes it down. The banner takes
 * over the status-bar inset, so [Content] hands `content` a modifier that has to be applied to its root.
 */
interface CallProtectionComponent {

    @Composable
    fun Content(modifier: Modifier, content: @Composable (Modifier) -> Unit)

    interface Factory : ComponentFactory<Unit, CallProtectionComponent>
}