package com.tangem.features.introduction.impl.ui.state

import com.tangem.core.ui.components.bottomsheets.TangemBottomSheetConfig
import com.tangem.store.features.adoffer.api.AdOfferUM
import kotlinx.collections.immutable.ImmutableList

internal data class IntroductionUM(
    val scenes: ImmutableList<WelcomeSceneUM>,
    val adOffer: AdOfferUM?,
    val bottomSheetConfig: TangemBottomSheetConfig?,
    val haveWalletBottomSheetConfig: TangemBottomSheetConfig?,
    val socialLoginProgress: SocialLoginProgressUM?,
    val socialLoginConsent: SocialLoginConsentUM?,
    val onCreateWalletClick: () -> Unit,
    val onIHaveWalletClick: () -> Unit,
    val onBuyTangemClick: () -> Unit,
    val onCreateWalletSheetCollapsed: () -> Unit,
    val onTermsOfServiceClick: () -> Unit,
    val onPrivacyPolicyClick: () -> Unit,
) {

    val isSocialLoginShown: Boolean
        get() = socialLoginProgress != null || socialLoginConsent != null
}