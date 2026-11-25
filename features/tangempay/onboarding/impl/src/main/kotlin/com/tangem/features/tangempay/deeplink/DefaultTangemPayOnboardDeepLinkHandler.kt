package com.tangem.features.tangempay.deeplink

import com.tangem.core.navigation.deeplink.DeepLinkRequest
import com.tangem.features.tangempay.components.TangemPayOnboardingEntry
import javax.inject.Inject

internal class DefaultTangemPayOnboardDeepLinkHandler @Inject constructor() : TangemPayOnboardDeepLinkHandler {

    override fun handle(request: DeepLinkRequest) {
        val mode = TangemPayOnboardingEntry.TangemPayOnboarding.Mode.Deeplink(
            deeplink = request.uri.toString(),
        )
        request.router.push(TangemPayOnboardingEntry.TangemPayOnboarding(mode))
    }
}