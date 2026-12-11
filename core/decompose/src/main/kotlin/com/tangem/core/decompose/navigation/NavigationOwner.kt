package com.tangem.core.decompose.navigation

import com.tangem.core.navigation.Router

/**
 * Interface for owning navigation-related properties.
 */
interface NavigationOwner {

    /**
     * The [Router] instance.
     */
    val router: Router
}