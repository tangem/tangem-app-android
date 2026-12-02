package com.tangem.features.tangempay.eligibility.country

import com.tangem.core.navigation.Router
import com.tangem.domain.models.kyc.KycOrigin
import com.tangem.domain.models.kyc.KycSource
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.features.kyc.KycFeatureEntry
import com.tangem.features.wallet.WalletFeatureEntry

internal fun Router.continueToKyc(
    userWalletId: UserWalletId,
    approved: Boolean,
    preserveStack: Boolean,
    onApproved: () -> Unit,
) {
    val kyc = KycFeatureEntry(userWalletId = userWalletId, origin = ONBOARDING_KYC_ORIGIN)
    when {
        preserveStack && approved -> onApproved()
        preserveStack -> replaceCurrent(kyc)
        approved -> replaceAll(WalletFeatureEntry)
        else -> replaceAll(WalletFeatureEntry, kyc)
    }
}

private val ONBOARDING_KYC_ORIGIN = KycOrigin(source = KycSource.ONBOARDING, kycCase = null)