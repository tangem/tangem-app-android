package com.tangem.features.tangempay.entry

import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.tangempay.components.TangemPayDetailsContainerComponent
import com.tangem.features.tangempay.components.TangemPayDetailsEntry
import javax.inject.Inject

internal class DefaultTangemPayDetailsComponentFactory @Inject constructor(
    private val tangemPayDetailsContainerComponentFactory: TangemPayDetailsContainerComponent.Factory,
) : FeatureComponentFactory<TangemPayDetailsEntry> {

    override fun create(context: AppComponentContext, entry: TangemPayDetailsEntry): ComposableContentComponent {
        return tangemPayDetailsContainerComponentFactory.create(
            context = context,
            params = TangemPayDetailsContainerComponent.Params(
                initialStatus = entry.status,
                initialRoute = entry.initialRoute,
                isOpenedFromKycPush = entry.isOpenedFromKycPush,
            ),
        )
    }
}