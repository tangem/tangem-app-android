package com.tangem.tap.routing.utils

import com.tangem.common.routing.AppRoute
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.navigation.FeatureEntry
import com.tangem.features.allservices.api.AllServicesComponent
import com.tangem.features.hotwallet.*
import com.tangem.features.jointaccount.creation.JointAccountCreationComponent
import com.tangem.features.jointaccount.join.JointAccountJoinComponent
import com.tangem.features.jointaccount.main.JointAccountMembersComponent
import com.tangem.features.onramp.component.*
import com.tangem.features.send.api.SendComponent
import com.tangem.features.send.api.SendEntry
import com.tangem.features.tangempay.components.TangemPayOnboardingComponent.Params.*
import com.tangem.features.polymarket.api.PolymarketComponent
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
    private val allServicesComponentFactory: AllServicesComponent.Factory,
    private val jointAccountCreationComponentFactory: JointAccountCreationComponent.Factory,
    private val jointAccountJoinComponentFactory: JointAccountJoinComponent.Factory,
    private val jointAccountMembersComponentFactory: JointAccountMembersComponent.Factory,
    private val polymarketComponentFactory: PolymarketComponent.Factory,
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
            is AppRoute.JointAccountCreation -> {
                createComponentChild(
                    context = context,
                    params = JointAccountCreationComponent.Params(
                        userWalletId = route.userWalletId,
                        source = route.source,
                    ),
                    componentFactory = jointAccountCreationComponentFactory,
                )
            }
            is AppRoute.JointAccountJoin -> {
                createComponentChild(
                    context = context,
                    params = JointAccountJoinComponent.Params(inviteId = route.inviteId),
                    componentFactory = jointAccountJoinComponentFactory,
                )
            }
            is AppRoute.JointAccountMembers -> {
                createComponentChild(
                    context = context,
                    params = JointAccountMembersComponent.Params(
                        userWalletId = route.userWalletId,
                        cryptoAccountId = route.cryptoAccountId,
                    ),
                    componentFactory = jointAccountMembersComponentFactory,
                )
            }
            is AppRoute.AllServices -> {
                createComponentChild(
                    context = context,
                    params = Unit,
                    componentFactory = allServicesComponentFactory,
                )
            }
            is AppRoute.Polymarket -> {
                createComponentChild(
                    context = context,
                    params = PolymarketComponent.Params(userWalletId = route.userWalletId),
                    componentFactory = polymarketComponentFactory,
                )
            }
        }
    }
}
