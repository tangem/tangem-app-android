package com.tangem.tap.routing.configurator

import com.tangem.common.routing.AppRoute
import com.tangem.tap.common.SnackbarHandler
import kotlinx.coroutines.flow.MutableStateFlow

internal class MutableAppRouterConfig : AppRouterConfig {
    @Volatile
    override var stack: List<AppRoute>? = null
    override var snackbarHandler: SnackbarHandler? = null
    override val initializedState: MutableStateFlow<Boolean> = MutableStateFlow(false)
}