package com.tangem.store.features.appsettings.impl

import com.tangem.core.decompose.navigation.Route
import kotlinx.serialization.Serializable

@Serializable
internal sealed interface AppSettingsRoute : Route {

    @Serializable
    data object Main : AppSettingsRoute

    @Serializable
    data object CurrencySelector : AppSettingsRoute
}