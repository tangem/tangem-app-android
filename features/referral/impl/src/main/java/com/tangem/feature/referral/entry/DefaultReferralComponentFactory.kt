package com.tangem.feature.referral.entry

import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.feature.referral.api.ReferralComponent
import com.tangem.feature.referral.api.ReferralFeatureEntry
import javax.inject.Inject

internal class DefaultReferralComponentFactory @Inject constructor(
    private val referralComponentFactory: ReferralComponent.Factory,
) : FeatureComponentFactory<ReferralFeatureEntry> {

    override fun create(context: AppComponentContext, entry: ReferralFeatureEntry): ComposableContentComponent {
        return referralComponentFactory.create(
            context = context,
            params = ReferralComponent.Params(userWalletId = entry.userWalletId, source = entry.source),
        )
    }
}