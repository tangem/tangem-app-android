package com.tangem.tap.routing.utils

import com.tangem.core.navigation.FeatureEntry

/**

 * [lastShownStack] when none is left. Returns null when that is [routes] again, so a stack whose screens keep failing
 * is not rebuilt in a loop.
 */
internal fun recoverStack(
    routes: List<FeatureEntry>,
    failedRoutes: Set<FeatureEntry>,
    lastShownStack: List<FeatureEntry>,
): List<FeatureEntry>? {
    val recoveredStack = (routes - failedRoutes).ifEmpty { lastShownStack }
    return recoveredStack.takeIf { it != routes }
}