package com.tangem.feature.tokendetails.offramp.usdaccount

import com.tangem.core.abtests.manager.ABTestsManager
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.models.wallet.hashedStringValue
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.domain.tangempay.repository.OnboardingRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

internal class DefaultUsdAccountSellSupplier @Inject constructor(
    private val featureToggles: UsdAccountSellFeatureToggles,
    private val abTestsManager: ABTestsManager,
    private val onboardingRepository: OnboardingRepository,
    private val eligibility: UsdAccountSellEligibility,
    private val statusSource: UsdAccountSellStatusSource,
) : UsdAccountSellSupplier {

    override val isEnabled: Boolean
        get() = featureToggles.isUsdAccountSellEnabled

    override suspend fun resolve(userWalletId: UserWalletId): UsdAccountSellStatus? {
        if (!isEnabled) return null

        val experimentUserId = userWalletId.hashedStringValue
        if (!abTestsManager.hasFetchedVariants(experimentUserId)) return null

        val variant = abTestsManager.peekValue(EXPERIMENT_KEY)
        if (variant != CONTROL && variant != TREATMENT) return null

        if (!eligibility.isEligible(userWalletId)) return null
        if (!abTestsManager.hasFetchedVariants(experimentUserId)) return null
        if (abTestsManager.peekValue(EXPERIMENT_KEY) != variant) return null
        if (abTestsManager.getCachedValue(EXPERIMENT_KEY) != TREATMENT) return null

        val status = onboardingRepository.hasTangemPayInWallet(userWalletId).fold(
            ifLeft = { error -> UsdAccountSellStatus.None.takeIf { error is TangemPayApiError.NotFound } },
            ifRight = { hasCustomer ->
                if (hasCustomer) statusSource.refresh(userWalletId) else UsdAccountSellStatus.None
            },
        )
        if (status == null || !abTestsManager.hasFetchedVariants(experimentUserId)) return null
        return status.takeIf { abTestsManager.peekValue(EXPERIMENT_KEY) == TREATMENT }
    }

    override suspend fun refreshActiveAccount(userWalletId: UserWalletId): UsdAccountSellStatus.Active? {
        if (!isEnabled) return null
        return statusSource.refreshActiveAccount(userWalletId)
    }

    override fun invoke(params: UserWalletId): Flow<UsdAccountSellStatusUpdate> = statusSource.observe(params)

    companion object {
        const val EXPERIMENT_KEY = "twi_1979_offramp_usd_account"
        private const val CONTROL = "control"
        private const val TREATMENT = "treatment"
    }
}