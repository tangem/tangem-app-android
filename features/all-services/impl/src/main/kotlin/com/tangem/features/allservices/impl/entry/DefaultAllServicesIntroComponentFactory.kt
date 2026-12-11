package com.tangem.features.allservices.impl.entry

import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.allservices.api.AllServicesIntroFeatureEntry
import com.tangem.features.allservices.impl.intro.AllServicesIntroComponent
import com.tangem.features.allservices.impl.intro.AllServicesMarket
import javax.inject.Inject

internal class DefaultAllServicesIntroComponentFactory @Inject constructor() :
    FeatureComponentFactory<AllServicesIntroFeatureEntry> {

    override fun create(context: AppComponentContext, entry: AllServicesIntroFeatureEntry): ComposableContentComponent {
        val market = when (entry) {
            AllServicesIntroFeatureEntry.Cryptocurrencies -> AllServicesMarket.Crypto
            AllServicesIntroFeatureEntry.RealWorldAssets -> AllServicesMarket.RealWorldAssets
        }
        return AllServicesIntroComponent(context = context, market = market)
    }
}