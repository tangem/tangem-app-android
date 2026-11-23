package com.tangem.tap.routing.configurator

import com.tangem.common.routing.AppRoute
import com.tangem.tap.common.SnackbarHandler
import kotlinx.coroutines.flow.MutableStateFlow

internal interface AppRouterConfig {

    var stack: List<AppRoute>?
    val initializedState: MutableStateFlow<Boolean>

    // TODO: Replace with UI message handler: [REDACTED_JIRA]
    var snackbarHandler: SnackbarHandler?
}