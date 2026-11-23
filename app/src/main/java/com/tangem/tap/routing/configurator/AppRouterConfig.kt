package com.tangem.tap.routing.configurator

import kotlinx.coroutines.flow.MutableStateFlow

internal interface AppRouterConfig {

    val initializedState: MutableStateFlow<Boolean>
}