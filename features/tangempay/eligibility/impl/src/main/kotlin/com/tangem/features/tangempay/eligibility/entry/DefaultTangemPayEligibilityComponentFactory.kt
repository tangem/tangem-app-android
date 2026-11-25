package com.tangem.features.tangempay.eligibility.entry

import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.tangempay.eligibility.TangemPayEligibilityComponent
import com.tangem.features.tangempay.eligibility.TangemPayEligibilityEntry
import javax.inject.Inject

internal class DefaultTangemPayEligibilityComponentFactory @Inject constructor(
    private val tangemPayEligibilityComponentFactory: TangemPayEligibilityComponent.Factory,
) : FeatureComponentFactory<TangemPayEligibilityEntry> {

    override fun create(context: AppComponentContext, entry: TangemPayEligibilityEntry): ComposableContentComponent {
        return tangemPayEligibilityComponentFactory.create(
            context = context,
            params = TangemPayEligibilityComponent.Params(userWalletId = entry.userWalletId),
        )
    }
}