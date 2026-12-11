package com.tangem.features.tangempay.entry

import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.tangempay.components.TangemPayCampaignComponent
import com.tangem.features.tangempay.components.TangemPayHotWalletOnboardingComponent
import com.tangem.features.tangempay.components.TangemPayOnboardingComponent
import com.tangem.features.tangempay.components.TangemPayOnboardingComponent.Params as OnboardingParams
import com.tangem.features.tangempay.components.TangemPayOnboardingFeatureEntry
import com.tangem.features.tangempay.components.TangemPayOnboardingFeatureEntry.TangemPayOnboarding.Mode as OnboardingMode
import com.tangem.features.tangempay.components.TangemPayOnboardingSuccessComponent
import com.tangem.features.tangempay.components.TangemPayVerifiedComponent
import javax.inject.Inject

internal class DefaultTangemPayOnboardingComponentFactory @Inject constructor(
    private val tangemPayCampaignComponentFactory: TangemPayCampaignComponent.Factory,
    private val tangemPayOnboardingComponentFactory: TangemPayOnboardingComponent.Factory,
    private val tangemPayOnboardingSuccessComponentFactory: TangemPayOnboardingSuccessComponent.Factory,
    private val tangemPayVerifiedComponentFactory: TangemPayVerifiedComponent.Factory,
    private val tangemPayHotWalletOnboardingComponentFactory: TangemPayHotWalletOnboardingComponent.Factory,
) : FeatureComponentFactory<TangemPayOnboardingFeatureEntry> {

    override fun create(
        context: AppComponentContext,
        entry: TangemPayOnboardingFeatureEntry,
    ): ComposableContentComponent = when (entry) {
        is TangemPayOnboardingFeatureEntry.TangemPayOnboarding -> tangemPayOnboardingComponentFactory.create(
            context = context,
            params = when (val mode = entry.mode) {
                is OnboardingMode.FromUsdAccountSell -> OnboardingParams.FromUsdAccountSell(
                    userWalletId = mode.userWalletId,
                    isResidencyApproved = mode.isResidencyApproved,
                )
                is OnboardingMode.ContinueOnboarding -> OnboardingParams.ContinueOnboarding(
                    userWalletId = mode.userWalletId,
                    kycOrigin = mode.kycOrigin,
                )
                is OnboardingMode.FirstSetup -> OnboardingParams.HotWalletOnboarding(
                    userWalletId = mode.userWalletId,
                )
                is OnboardingMode.Deeplink -> OnboardingParams.Deeplink(
                    deeplink = mode.deeplink,
                )
                is OnboardingMode.FromBannerInSettings -> OnboardingParams.FromBannerInSettings
                is OnboardingMode.FromAllServices -> OnboardingParams.FromAllServices(item = mode.item)
                is OnboardingMode.FromBannerOnMain -> OnboardingParams.FromBannerOnMain
                is OnboardingMode.MobileOnboardingDeeplink -> OnboardingParams.MobileOnboardingDeeplink
            },
        )
        is TangemPayOnboardingFeatureEntry.TangemPayHotWalletOnboarding ->
            tangemPayHotWalletOnboardingComponentFactory.create(context = context, params = Unit)
        is TangemPayOnboardingFeatureEntry.TangemPayCampaign -> tangemPayCampaignComponentFactory.create(
            context = context,
            params = TangemPayCampaignComponent.Params(campaignKey = entry.campaignKey),
        )
        is TangemPayOnboardingFeatureEntry.TangemPayVerified -> tangemPayVerifiedComponentFactory.create(
            context = context,
            params = TangemPayVerifiedComponent.Params(userWalletId = entry.userWalletId),
        )
        is TangemPayOnboardingFeatureEntry.TangemPayOnboardingSuccess ->
            tangemPayOnboardingSuccessComponentFactory.create(
                context = context,
                params = TangemPayOnboardingSuccessComponent.Params(product = entry.product),
            )
    }
}