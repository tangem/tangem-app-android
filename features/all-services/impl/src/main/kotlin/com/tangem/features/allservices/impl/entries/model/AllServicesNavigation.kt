package com.tangem.features.allservices.impl.entries.model

import com.tangem.core.decompose.navigation.Route
import com.tangem.core.decompose.navigation.Router

/**
 * A service opened from All services takes its place in the stack, so leaving the service — or the screens it
 * replaces itself with — lands on the screen All services was opened from, not back in the catalog.
 */
internal fun Router.openService(route: Route) = replaceCurrent(route)