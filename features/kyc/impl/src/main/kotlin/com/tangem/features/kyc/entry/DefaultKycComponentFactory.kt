package com.tangem.features.kyc.entry

import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.kyc.KycComponent
import com.tangem.features.kyc.KycEntry
import javax.inject.Inject

internal class DefaultKycComponentFactory @Inject constructor(
    private val kycComponentFactory: KycComponent.Factory,
) : FeatureComponentFactory<KycEntry> {

    override fun create(context: AppComponentContext, entry: KycEntry): ComposableContentComponent {
        return kycComponentFactory.create(
            context = context,
            params = KycComponent.Params(entry.userWalletId),
        )
    }
}