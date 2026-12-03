package com.tangem.features.kyc.entry

import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.kyc.KycComponent
import com.tangem.features.kyc.KycFeatureEntry
import javax.inject.Inject

internal class DefaultKycComponentFactory @Inject constructor(
    private val kycComponentFactory: KycComponent.Factory,
) : FeatureComponentFactory<KycFeatureEntry> {

    override fun create(context: AppComponentContext, entry: KycFeatureEntry): ComposableContentComponent {
        return kycComponentFactory.create(
            context = context,
            params = KycComponent.Params(userWalletId = entry.userWalletId, origin = entry.origin),
        )
    }
}