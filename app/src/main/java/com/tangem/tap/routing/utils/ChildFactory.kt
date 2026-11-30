package com.tangem.tap.routing.utils

import com.tangem.tap.routing.InitialRoute
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.navigation.FeatureEntry
import com.tangem.core.ui.decompose.ComposableContentComponent
import dagger.hilt.android.scopes.ActivityScoped
import javax.inject.Inject

@ActivityScoped
internal class ChildFactory @Inject constructor(
    private val featureComponentFactoryRegistry: FeatureComponentFactoryRegistry,
) {

    fun createChild(route: FeatureEntry, context: AppComponentContext): ComposableContentComponent = when (route) {
        is InitialRoute -> ComposableContentComponent.EMPTY
        else -> featureComponentFactoryRegistry.create(context, route)
    }
}