package com.tangem.features.tangempay.components

import com.tangem.core.decompose.factory.ComponentFactory
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.domain.models.kyc.KycOrigin
import com.tangem.domain.models.wallet.UserWalletId

interface TangemPayOnboardingComponent : ComposableContentComponent {

    sealed class Params {

        data class Deeplink(
            val deeplink: String,
        ) : Params()

        data class FromUsdAccountSell(
            val userWalletId: UserWalletId,
            val isResidencyApproved: Boolean = false,
        ) : Params()

        data class ContinueOnboarding(
            val userWalletId: UserWalletId,
            val kycOrigin: KycOrigin,
        ) : Params()

        data class HotWalletOnboarding(
            val userWalletId: UserWalletId,
        ) : Params()

        data object FromBannerOnMain : Params()

        data object FromBannerInSettings : Params()

        data class FromAllServices(
            val item: TangemPayAllServicesItem,
        ) : Params()

        /** Like [Deeplink] but for the `tpay_mobileonboard` AppsFlyer link: skips backend deeplink validation. */
        data object MobileOnboardingDeeplink : Params()
    }

    interface Factory : ComponentFactory<Params, TangemPayOnboardingComponent>
}