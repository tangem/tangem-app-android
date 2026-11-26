package com.tangem.tap.routing.utils

import com.tangem.common.routing.AppRoute
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.navigation.FeatureEntry
import com.tangem.tap.routing.component.RoutingComponent.Child
import dagger.hilt.android.scopes.ActivityScoped
import javax.inject.Inject

@ActivityScoped
internal class ChildFactory @Inject constructor(
    private val featureComponentFactoryRegistry: FeatureComponentFactoryRegistry,
) {

    fun createChild(route: FeatureEntry, context: AppComponentContext): Child = when (route) {
        is AppRoute.Initial -> Child.Initial
        else -> Child.ComposableComponent(featureComponentFactoryRegistry.create(context, route))
    }
}