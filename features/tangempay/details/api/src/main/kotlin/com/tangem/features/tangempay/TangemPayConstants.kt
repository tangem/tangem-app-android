package com.tangem.features.tangempay

import androidx.annotation.VisibleForTesting
import com.tangem.utils.withCacheBypass

object TangemPayConstants {

    @VisibleForTesting
    const val PRIVACY_POLICY_URL = "https://tangem.com/docs/en/privacy-policy.pdf"

    @VisibleForTesting
    const val TERMS_AND_LIMITS_URL = "https://tangem.com/docs/en/tangem-visa-tariffs.pdf"

    const val MOONPAY_TERMS_URL = "https://www.moonpay.com/en-gb/legal/terms"

    const val MOONPAY_PRIVACY_POLICY_URL = "https://www.moonpay.com/legal/privacy_policy"

    private const val VIRTUAL_ACCOUNT_TERMS_URL =
        "https://209ac998-318c-47bf-9d28-3253dc0b1670.filesusr.com/ugd/58afc4_064f2e243c72419ca67e8850338d68aa.pdf"

    fun virtualAccountTermsLink(): String = VIRTUAL_ACCOUNT_TERMS_URL.withCacheBypass()

    fun privacyPolicyLink(): String = PRIVACY_POLICY_URL.withCacheBypass()

    fun termsAndLimitsLink(): String = TERMS_AND_LIMITS_URL.withCacheBypass()
}