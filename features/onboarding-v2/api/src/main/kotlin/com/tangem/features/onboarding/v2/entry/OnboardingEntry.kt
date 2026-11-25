package com.tangem.features.onboarding.v2.entry

import com.tangem.core.navigation.FeatureEntry
import com.tangem.domain.models.scan.ScanResponse
import com.tangem.domain.models.wallet.UserWalletId

/**
 * OnboardingEntry V2
 * @property scanResponse scan response, determines onboarding route by the product type
 * @property mode (MultiWallet param, doesn't affect other types) onboarding mode
 */
data class OnboardingEntry(
    val scanResponse: ScanResponse,
    val mode: Mode = Mode.Onboarding,
) : FeatureEntry {
    sealed class Mode {
        data object OnboardingEntry : Mode() // general Mode
        data object AddBackupWallet1 : Mode() // continue backup process for existing wallet 1
        data object WelcomeOnlyTwin : Mode() // show welcome screen and then navigate to wallet for twins
        data object RecreateWalletTwin : Mode() // reset twins
        data object ContinueFinalize : Mode() // continue finalize process (unfinished backup dialog)
        data class UpgradeHotWallet(val userWalletId: UserWalletId) : Mode() // upgrade hot wallet
        data class AddressSync(val userWalletId: UserWalletId, val isWalletStarted: Boolean) : Mode()
    }
}