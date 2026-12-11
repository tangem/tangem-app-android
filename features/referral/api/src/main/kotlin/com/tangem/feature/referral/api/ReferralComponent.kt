package com.tangem.feature.referral.api

import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.decompose.factory.ComponentFactory
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.domain.models.wallet.UserWalletId

interface ReferralComponent : ComposableContentComponent {

    data class Params(
        val userWalletId: UserWalletId,
        val source: AnalyticsParam.ScreensSources,
    )

    interface Factory : ComponentFactory<Params, ReferralComponent>
}