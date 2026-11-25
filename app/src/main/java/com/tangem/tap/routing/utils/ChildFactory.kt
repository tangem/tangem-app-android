package com.tangem.tap.routing.utils

import com.tangem.common.routing.AppRoute
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.navigation.FeatureEntry
import com.tangem.features.hotwallet.*
import com.tangem.features.onramp.component.*
import com.tangem.features.tangempay.components.TangemPayOnboardingComponent.Params.*
import com.tangem.store.features.appsettings.api.AppSettingsComponent
import com.tangem.store.features.cardsettings.api.CardSettingsComponent
import com.tangem.tap.routing.component.RoutingComponent.Child
import dagger.hilt.android.scopes.ActivityScoped
import javax.inject.Inject

@ActivityScoped
@Suppress("LongParameterList", "LargeClass")
internal class ChildFactory @Inject constructor(
    private val cardSettingsComponentFactory: CardSettingsComponent.Factory,
    private val appSettingsComponentFactory: AppSettingsComponent.Factory,
    private val featureComponentFactoryRegistry: FeatureComponentFactoryRegistry,
) {

    fun createChild(route: FeatureEntry, context: AppComponentContext): Child = when (route) {
        is AppRoute -> createLegacyChild(route, context)
        else -> Child.ComposableComponent(featureComponentFactoryRegistry.create(context, route))
    }

    @Suppress("LongMethod", "CyclomaticComplexMethod")
    private fun createLegacyChild(route: AppRoute, context: AppComponentContext): Child {
        return when (route) {
            is AppRoute.Initial -> {
                Child.Initial
            }
            is AppRoute.CardSettings -> {
                createComponentChild(
                    context = context,
                    params = CardSettingsComponent.Params(userWalletId = route.userWalletId),
                    componentFactory = cardSettingsComponentFactory,
                )
            }
            is AppRoute.AppSettings -> {
                createComponentChild(
                    context = context,
                    params = Unit,
                    componentFactory = appSettingsComponentFactory,
                )
            }
        }
    }
}
