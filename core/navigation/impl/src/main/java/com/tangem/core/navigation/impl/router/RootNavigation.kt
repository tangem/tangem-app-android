package com.tangem.core.navigation.impl.router

import com.arkivanov.decompose.router.stack.StackNavigation
import com.tangem.core.decompose.navigation.Route
import com.tangem.core.decompose.navigation.Router
import com.tangem.core.navigation.FeatureEntry
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import dagger.hilt.android.scopes.ActivityRetainedScoped
import javax.inject.Inject

/**
 * The root stack: the root component shows [stackNavigation] and every component navigates it with [router]. Survives
 * configuration changes, so retained models keep a router that still drives the shown stack.
 */
@ActivityRetainedScoped
class RootNavigation @Inject constructor(
    dispatchers: CoroutineDispatcherProvider,
    navigationFailureHandler: NavigationFailureHandler,
) {

    private val navigation = StackNavigation<Route>()

    val router: Router = DefaultRouter(navigation, dispatchers, navigationFailureHandler)

    /** [router] takes any [Route], as the [Router] contract requires, but the root has screens only for entries. */
    @Suppress("UNCHECKED_CAST")
    val stackNavigation: StackNavigation<FeatureEntry> = navigation as StackNavigation<FeatureEntry>
}