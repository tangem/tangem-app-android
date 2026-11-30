package com.tangem.features.onboarding.v2.common.navigation

import kotlinx.coroutines.flow.StateFlow

/**
 * Interface to provide internal navigation access from child to parent
 */
interface InnerNavigation {
    val state: StateFlow<InnerNavigationState>
    fun pop(onComplete: (Boolean) -> Unit)
}

interface InnerNavigationState {
    val stackSize: Int
    val stackMaxSize: Int?
}