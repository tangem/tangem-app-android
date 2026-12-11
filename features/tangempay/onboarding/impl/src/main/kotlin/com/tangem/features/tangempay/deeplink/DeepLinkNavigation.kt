package com.tangem.features.tangempay.deeplink

import com.tangem.core.navigation.FeatureEntry
import com.tangem.core.navigation.Router
import com.tangem.core.navigation.deeplink.DeepLinkRequest
import com.tangem.features.tangempay.components.TangemPayOnboardingFeatureEntry
import com.tangem.features.wallet.WalletFeatureEntry

internal fun Router.pushOnTopOfWallet(route: FeatureEntry) {
    popTo(
        route = WalletFeatureEntry,
        onComplete = { push(route) },
    )
}

internal fun DeepLinkRequest.openTangemPayOnboarding() {
    val mode = TangemPayOnboardingFeatureEntry.TangemPayOnboarding.Mode.Deeplink(deeplink = uri.toString())
    router.push(TangemPayOnboardingFeatureEntry.TangemPayOnboarding(mode))
}