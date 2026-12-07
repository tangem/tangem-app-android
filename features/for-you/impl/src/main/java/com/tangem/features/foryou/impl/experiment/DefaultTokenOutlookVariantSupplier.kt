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

    // The device cache may hold another user's variant, so only a value awaited in this launch counts, and only for
    // the wallet it was awaited for. Screens share this singleton, so a new await never clears another one's answer
    private val assignment = AtomicReference<Assignment?>(null)

    override val isVariantB: Boolean
        get() {
            val current = assignment.get() ?: return false
            return isToggleEnabled() && current.userId == selectedUserId() && current.value == TREATMENT_VALUE
        }

    override suspend fun awaitAssignment() {
        if (!isToggleEnabled()) return

        val userId = selectedUserId()
        if (userId != null && !awaitVariants(userId)) return
        // getValue reads the wallet selected at call time, and a newly selected one may not have its variants yet
        if (selectedUserId() != userId) return

        val value = abTestsManager.getValue(key = AMPLITUDE_ID, defaultValue = CONTROL_VALUE)
        assignment.set(Assignment(userId = userId, value = value))
    }

    /** `false` when the wallet's variants did not arrive in time: the ones on the device may be another wallet's. */
    private suspend fun awaitVariants(userId: String): Boolean {
        val isFetched = withTimeoutOrNull(VARIANTS_TIMEOUT_MS) {
            while (!abTestsManager.hasFetchedVariants(userId)) {
                delay(VARIANTS_POLL_MS)
            }
        }
        return isFetched != null
    }

    private fun selectedUserId(): String? =
        userWalletsListRepository.selectedUserWallet.value?.walletId?.hashedStringValue

    private fun isToggleEnabled() =
        featureTogglesManager.isFeatureEnabled(FeatureToggles.AND_19865_TOKEN_OUTLOOK_AB_TEST_ENABLED)

    private data class Assignment(val userId: String?, val value: String)

    private companion object {
        const val AMPLITUDE_ID = "twi_1702_token_outlook_price_block"
        const val TREATMENT_VALUE = "treatment"
        const val CONTROL_VALUE = "control"
        const val VARIANTS_TIMEOUT_MS = 5_000L
        const val VARIANTS_POLL_MS = 100L
    }
}