package com.tangem.features.tokenreceive.helper.route

import androidx.compose.runtime.Immutable
import com.tangem.core.decompose.navigation.Route
import kotlinx.serialization.Serializable

@Immutable
@Serializable
internal sealed interface ReceiveHelperRoute : Route {

    @Serializable
    data object ChooseExchange : ReceiveHelperRoute
}