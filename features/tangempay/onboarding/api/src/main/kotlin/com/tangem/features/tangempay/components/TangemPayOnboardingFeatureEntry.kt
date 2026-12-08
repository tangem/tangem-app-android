package com.tangem.features.tangempay.components

import com.tangem.core.navigation.FeatureEntry
import com.tangem.domain.models.kyc.KycOrigin
import com.tangem.domain.models.wallet.UserWalletId

sealed interface TangemPayOnboardingFeatureEntry : FeatureEntry {

    data class TangemPayOnboarding(
        val mode: Mode,
    ) : TangemPayOnboardingFeatureEntry {
        sealed class Mode {
            data class Deeplink(
                val deeplink: String,
            ) : Mode()
            data class FromUsdAccountSell(
                val userWalletId: UserWalletId,
                val isResidencyApproved: Boolean = false,
            ) : Mode()

            data class ContinueOnboarding(
                val userWalletId: UserWalletId,
                val kycOrigin: KycOrigin,
            ) : Mode()
            data class FirstSetup(
                val userWalletId: UserWalletId,
            ) : Mode()
            data object FromBannerOnMain : Mode()
            data object FromBannerInSettings : Mode()
            data class FromAllServices(
                val item: TangemPayAllServicesItem,
            ) : Mode()
            data object MobileOnboardingDeeplink : Mode()
        }
    }

    data object TangemPayHotWalletOnboarding : TangemPayOnboardingFeatureEntry

    data class TangemPayCampaign(
        val campaignKey: String,
    ) : TangemPayOnboardingFeatureEntry

    data class TangemPayVerified(
        val userWalletId: UserWalletId,
    ) : TangemPayOnboardingFeatureEntry

    data class TangemPayOnboardingSuccess(
        val product: Product,
    ) : TangemPayOnboardingFeatureEntry {
        enum class Product {
            TANGEM_PAY,
            MONEY_ACCOUNT_USD,
            MONEY_ACCOUNT_EUR,
        }
    }
}