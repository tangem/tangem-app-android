package com.tangem.features.marketing.impl.entry

import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.marketing.api.promopage.PromoPageComponent
import com.tangem.features.marketing.api.promopage.PromoPageFeatureEntry
import javax.inject.Inject

internal class DefaultPromoPageComponentFactory @Inject constructor(
    private val promoPageComponentFactory: PromoPageComponent.Factory,
) : FeatureComponentFactory<PromoPageFeatureEntry> {

    override fun create(context: AppComponentContext, entry: PromoPageFeatureEntry): ComposableContentComponent {
        return promoPageComponentFactory.create(
            context = context,
            params = PromoPageComponent.Params(url = entry.url),
        )
    }
}