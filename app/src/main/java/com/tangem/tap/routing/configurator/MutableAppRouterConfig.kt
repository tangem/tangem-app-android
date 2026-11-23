package com.tangem.tap.routing.configurator

import kotlinx.coroutines.flow.MutableStateFlow

internal class MutableAppRouterConfig : AppRouterConfig {
    override val initializedState: MutableStateFlow<Boolean> = MutableStateFlow(false)
}