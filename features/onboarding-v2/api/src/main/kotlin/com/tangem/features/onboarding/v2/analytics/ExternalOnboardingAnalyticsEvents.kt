package com.tangem.features.onboarding.v2.analytics

import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.analytics.models.AnalyticsParam

/**
 * Onboarding funnel events that screens outside the onboarding feature send: mobile wallet creation and
 * import, its backups and the card attestation check.
 */
@Suppress("TooManyFunctions")
interface ExternalOnboardingAnalyticsEvents {

    fun onboardingStarted(source: AnalyticsParam.ScreensSources? = null): AnalyticsEvent

    fun onboardingFinished(source: AnalyticsParam.ScreensSources? = null): AnalyticsEvent

    fun buttonMobileWallet(source: String): AnalyticsEvent

    fun buttonCreateWallet(): AnalyticsEvent

    /** @param isFirstMobileWallet whether the created mobile wallet is the only one; null for a card wallet */
    fun walletCreatedSuccessfully(
        creationType: WalletCreationType = WalletCreationType.PrivateKey,
        seedPhraseLength: Int? = null,
        passPhraseState: AnalyticsParam.EmptyFull,
        referralId: String?,
        source: AnalyticsParam.ScreensSources? = null,
        isFirstMobileWallet: Boolean? = null,
    ): AnalyticsEvent

    fun createMobileScreenOpened(source: AnalyticsParam.ScreensSources): AnalyticsEvent

    fun buttonImportWallet(): AnalyticsEvent

    fun importSeedPhraseScreenOpened(): AnalyticsEvent

    fun buttonImport(): AnalyticsEvent

    fun backupFinished(backupType: AnalyticsParam.BackupType): AnalyticsEvent

    /**
     * @param isSelectedWalletUnrelated the chooser is about a new wallet, so the card and mobile wallet context
     * interceptors must not add the selected wallet's params
     */
    fun importWalletRequest(
        isCloudBackupAvailable: Boolean,
        isSelectedWalletUnrelated: Boolean = false,
    ): AnalyticsEvent

    fun selectCloudBackupScreen(backupCount: Int): AnalyticsEvent

    fun enterCloudBackupPasswordScreen(): AnalyticsEvent

    fun importCompletedScreenOpened(backupType: AnalyticsParam.BackupType): AnalyticsEvent

    fun importCloudBackupError(errorMessage: String): AnalyticsEvent

    fun wrongCloudBackupPassword(): AnalyticsEvent

    fun offlineAttestationFailed(source: AnalyticsParam.ScreensSources): AnalyticsEvent

    fun alreadyActivatedScreenOpened(): AnalyticsEvent

    fun buttonActivatedEarlier(): AnalyticsEvent

    fun buttonNewWallet(): AnalyticsEvent

    fun buttonCloseAlreadyActivated(): AnalyticsEvent

    enum class WalletCreationType(val value: String) {
        PrivateKey("Private Key"),
        NewSeed("New Seed"),
        SeedImport("Seed Import"),
    }
}