package com.tangem.features.tangempay.deeplink

import com.tangem.core.navigation.deeplink.DeepLinkRequest
import com.tangem.features.tangempay.components.TangemPayOnboardingFeatureEntry
import javax.inject.Inject

internal class DefaultTangemPayOnboardDeepLinkHandler @Inject constructor() : TangemPayOnboardDeepLinkHandler {

    override fun handle(request: DeepLinkRequest) {
        val mode = TangemPayOnboardingFeatureEntry.TangemPayOnboarding.Mode.Deeplink(
            deeplink = request.uri.toString(),
        )
        request.router.push(TangemPayOnboardingFeatureEntry.TangemPayOnboarding(mode))
    }
}