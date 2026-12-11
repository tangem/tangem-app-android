package com.tangem.features.allservices.impl.deeplink

import com.tangem.core.navigation.deeplink.DeepLinkHandler
import com.tangem.core.navigation.deeplink.DeepLinkRequest
import com.tangem.features.allservices.api.AllServicesFeatureEntry
import com.tangem.features.allservices.api.AllServicesFeatureToggles
import com.tangem.features.allservices.impl.entries.AllServicesCategoryKeys
import javax.inject.Inject

internal class AllServicesDeepLinkHandler @Inject constructor(
    private val allServicesFeatureToggles: AllServicesFeatureToggles,
) : DeepLinkHandler {

    override val isEnabled: Boolean
        get() = allServicesFeatureToggles.isAllServicesEnabled

    override fun handle(request: DeepLinkRequest) {
        val entry = AllServicesFeatureEntry(
            category = request.queryParams[CATEGORY_KEY]?.let(AllServicesCategoryKeys::parse),
        )
        // an already open catalog is replaced, so the link's category is scrolled to and no second copy is stacked
        request.router.navigate(
            transformer = { stack -> stack.takeWhile { it !is AllServicesFeatureEntry } + entry },
        )
    }

    companion object {
        const val DEEPLINK_KEY = "tangem://services"
    }
}

private const val CATEGORY_KEY = "category"