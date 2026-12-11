package com.tangem.features.onboarding.v2.common.analytics

import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.features.onboarding.v2.analytics.ExternalOnboardingAnalyticsEvents
import javax.inject.Inject

@Suppress("TooManyFunctions")
internal class DefaultExternalOnboardingAnalyticsEvents @Inject constructor() : ExternalOnboardingAnalyticsEvents {

    override fun onboardingStarted(source: AnalyticsParam.ScreensSources?): AnalyticsEvent =
        OnboardingAnalyticsEvent.Onboarding.Started(source)

    override fun onboardingFinished(source: AnalyticsParam.ScreensSources?): AnalyticsEvent =
        OnboardingAnalyticsEvent.Onboarding.Finished(source)

    override fun buttonMobileWallet(source: String): AnalyticsEvent =
        OnboardingAnalyticsEvent.Onboarding.ButtonMobileWallet(source)

    override fun buttonCreateWallet(): AnalyticsEvent = OnboardingAnalyticsEvent.CreateWallet.ButtonCreateWallet()

    override fun walletCreatedSuccessfully(
        creationType: ExternalOnboardingAnalyticsEvents.WalletCreationType,
        seedPhraseLength: Int?,
        passPhraseState: AnalyticsParam.EmptyFull,
        referralId: String?,
        source: AnalyticsParam.ScreensSources?,
        isFirstMobileWallet: Boolean?,
    ): AnalyticsEvent = OnboardingAnalyticsEvent.CreateWallet.WalletCreatedSuccessfully(
        creationType = creationType,
        seedPhraseLength = seedPhraseLength,
        passPhraseState = passPhraseState,
        referralId = referralId,
        source = source,
        isFirstMobileWallet = isFirstMobileWallet,
    )

    override fun createMobileScreenOpened(source: AnalyticsParam.ScreensSources): AnalyticsEvent =
        OnboardingAnalyticsEvent.SeedPhrase.CreateMobileScreenOpened(source)

    override fun buttonImportWallet(): AnalyticsEvent = OnboardingAnalyticsEvent.SeedPhrase.ButtonImportWallet()

    override fun importSeedPhraseScreenOpened(): AnalyticsEvent =
        OnboardingAnalyticsEvent.SeedPhrase.ImportSeedPhraseScreenOpened()

    override fun buttonImport(): AnalyticsEvent = OnboardingAnalyticsEvent.SeedPhrase.ButtonImport()

    override fun backupFinished(backupType: AnalyticsParam.BackupType): AnalyticsEvent =
        OnboardingAnalyticsEvent.Backup.Finished(backupType)

    override fun importWalletRequest(
        isCloudBackupAvailable: Boolean,
        isSelectedWalletUnrelated: Boolean,
    ): AnalyticsEvent = OnboardingAnalyticsEvent.Backup.ImportWalletRequest(
        isCloudBackupAvailable = isCloudBackupAvailable,
        isSelectedWalletUnrelated = isSelectedWalletUnrelated,
    )

    override fun selectCloudBackupScreen(backupCount: Int): AnalyticsEvent =
        OnboardingAnalyticsEvent.Backup.SelectCloudBackupScreen(backupCount)

    override fun enterCloudBackupPasswordScreen(): AnalyticsEvent =
        OnboardingAnalyticsEvent.Backup.EnterCloudBackupPasswordScreen()

    override fun importCompletedScreenOpened(backupType: AnalyticsParam.BackupType): AnalyticsEvent =
        OnboardingAnalyticsEvent.Backup.ImportCompletedScreenOpened(backupType)

    override fun importCloudBackupError(errorMessage: String): AnalyticsEvent =
        OnboardingAnalyticsEvent.Backup.ImportCloudBackupError(errorMessage)

    override fun wrongCloudBackupPassword(): AnalyticsEvent = OnboardingAnalyticsEvent.Backup.WrongCloudBackupPassword()

    override fun offlineAttestationFailed(source: AnalyticsParam.ScreensSources): AnalyticsEvent =
        OnboardingAnalyticsEvent.Error.OfflineAttestationFailed(source)

    override fun alreadyActivatedScreenOpened(): AnalyticsEvent =
        OnboardingAnalyticsEvent.ExistingWallet.AlreadyActivatedScreenOpened()

    override fun buttonActivatedEarlier(): AnalyticsEvent =
        OnboardingAnalyticsEvent.ExistingWallet.ButtonActivatedEarlier()

    override fun buttonNewWallet(): AnalyticsEvent = OnboardingAnalyticsEvent.ExistingWallet.ButtonNewWallet()

    override fun buttonCloseAlreadyActivated(): AnalyticsEvent = OnboardingAnalyticsEvent.ExistingWallet.ButtonClose()
}