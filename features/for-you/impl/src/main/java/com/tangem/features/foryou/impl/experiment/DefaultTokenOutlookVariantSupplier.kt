package com.tangem.features.foryou.impl.experiment

import com.tangem.core.abtests.manager.ABTestsManager
import com.tangem.core.configtoggle.FeatureToggles
import com.tangem.core.configtoggle.feature.FeatureTogglesManager
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.models.wallet.hashedStringValue
import com.tangem.features.foryou.TokenOutlookVariantSupplier
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject

internal class DefaultTokenOutlookVariantSupplier @Inject constructor(
    private val featureTogglesManager: FeatureTogglesManager,
    private val abTestsManager: ABTestsManager,
    private val userWalletsListRepository: UserWalletsListRepository,
) : TokenOutlookVariantSupplier {

    // The device cache may hold another user's variant, so only the value awaited in this launch counts
    private val assignedValue = AtomicReference<String?>(null)

    override val isVariantB: Boolean
        get() = isToggleEnabled() && assignedValue.get() == TREATMENT_VALUE

    override suspend fun awaitAssignment() {
        if (!isToggleEnabled()) {
            assignedValue.set(null)
            return
        }
        assignedValue.set(null)
        if (!awaitSelectedWalletVariants()) return
        assignedValue.set(abTestsManager.getValue(key = AMPLITUDE_ID, defaultValue = CONTROL_VALUE))
    }

    /** `false` when the selected wallet's variants did not arrive in time: they may be the previous wallet's. */
    private suspend fun awaitSelectedWalletVariants(): Boolean {
        val userId = userWalletsListRepository.selectedUserWalletSync()?.walletId?.hashedStringValue ?: return true
        val isFetched = withTimeoutOrNull(VARIANTS_TIMEOUT_MS) {
            while (!abTestsManager.hasFetchedVariants(userId)) {
                delay(VARIANTS_POLL_MS)
            }
        }
        return isFetched != null
    }

    private fun isToggleEnabled() =
        featureTogglesManager.isFeatureEnabled(FeatureToggles.AND_19865_TOKEN_OUTLOOK_AB_TEST_ENABLED)

    private companion object {
        const val AMPLITUDE_ID = "twi_1702_token_outlook_price_block"
        const val TREATMENT_VALUE = "treatment"
        const val CONTROL_VALUE = "control"
        const val VARIANTS_TIMEOUT_MS = 5_000L
        const val VARIANTS_POLL_MS = 100L
    }
}