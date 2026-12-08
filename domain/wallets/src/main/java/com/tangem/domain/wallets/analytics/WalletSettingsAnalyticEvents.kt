package com.tangem.domain.wallets.analytics

import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.analytics.models.AnalyticsParam.Key.ACTION
import com.tangem.core.analytics.models.AnalyticsParam.Key.STATUS
import com.tangem.core.analytics.models.AppsFlyerIncludedEvent
import com.tangem.core.analytics.models.TrackingContextExcludedEvent
import com.tangem.domain.sociallogin.models.SocialLoginError

sealed class WalletSettingsAnalyticEvents(
    category: String = "Settings / Wallet Settings",
    event: String,
    params: Map<String, String> = emptyMap(),
) : AnalyticsEvent(category, event, params) {

    data class NftToggleSwitch(val isEnabled: Boolean) : WalletSettingsAnalyticEvents(
        event = "NFT toggle switch",
        params = mapOf(STATUS to if (isEnabled) "On" else "Off"),
    )

    class WalletSettingsScreenOpened(
        private val accountsCount: Int?,
    ) : WalletSettingsAnalyticEvents(
        event = "Wallet Settings Screen Opened",
        params = buildMap {
            if (accountsCount != null) put("Accounts Count", accountsCount.toString())
        },
    )

    class ButtonBackup : WalletSettingsAnalyticEvents(
        event = "Button - Backup",
    )

    data class ButtonAddAccount(
        private val source: AnalyticsParam.ScreensSources,
        private val shtorkaState: ShtorkaState? = null,
    ) : WalletSettingsAnalyticEvents(
        event = "Button - Add Account",
        params = buildMap {
            put(AnalyticsParam.SOURCE, source.value)
            shtorkaState?.let { put(AnalyticsParam.SHTORKA_STATE, it.value) }
        },
    ) {
        enum class ShtorkaState(val value: String) {
            Collapsed("Collapsed"),
            Half("Half"),
            Full("Full"),
        }
    }

    class ButtonOpenExistingAccount : WalletSettingsAnalyticEvents(
        event = "Button - Open Existing Account",
    )

    class ButtonArchivedAccounts : WalletSettingsAnalyticEvents(
        event = "Button - Archived Accounts",
    )

    class LongtapAccountsOrder : WalletSettingsAnalyticEvents(
        event = "Longtap - Accounts Order",
    )

    data class ButtonAccessCode(
        private val isCodeSet: Boolean,
    ) : WalletSettingsAnalyticEvents(
        event = "Button - Access Code",
        params = mapOf(ACTION to if (isCodeSet) "Changing" else "Set"),
    )

    data class BackupScreenOpened(
        val isBackedUp: Boolean,
        val cloudBackupState: CloudBackupState?,
    ) : WalletSettingsAnalyticEvents(
        event = "Backup Screen Opened",
        params = buildMap {
            put(MANUAL_BACKUP, isBackedUp.toYesNo())
            cloudBackupState?.let { put(AnalyticsParam.CLOUD_BACKUP, it.value) }
        },
    )

    class SetCloudPasswordScreen : WalletSettingsAnalyticEvents(
        event = "Set Cloud Password Screen",
    )

    class ConfirmCloudPasswordScreen : WalletSettingsAnalyticEvents(
        event = "Confirm Cloud Password Screen",
    )

    data class CloudBackupCreationError(
        val errorMessage: String,
    ) : WalletSettingsAnalyticEvents(
        event = "Cloud Backup Creation Error",
        params = mapOf(AnalyticsParam.ERROR_MESSAGE to errorMessage),
    )

    class CloudBackupScreenClosed : WalletSettingsAnalyticEvents(
        event = "Cloud Backup Screen Closed",
    )

    class CloudBackupDetailsScreen : WalletSettingsAnalyticEvents(
        event = "Cloud Backup Details Screen",
    )

    class CloudBackupDeletionRequest : WalletSettingsAnalyticEvents(
        event = "Cloud Backup Deletion Request",
    )

    /** Sent both when the user removes a backup and when the app removes it (upgrade, forget wallet) */
    class CloudBackupDeleted : WalletSettingsAnalyticEvents(
        event = "Cloud Backup Deleted",
    )

    class SocialRecoveryDeleted :
        WalletSettingsAnalyticEvents(
            event = "Social Recovery Deleted",
            params = mobileWalletParams(),
        ),
        TrackingContextExcludedEvent

    data class SocialRecoveryDeletionError(
        val error: SocialLoginError,
    ) : WalletSettingsAnalyticEvents(
        event = "Social Recovery Deletion Error",
        params = mobileWalletParams(AnalyticsParam.ERROR_MESSAGE to error.deletionMessage()),
    ),
        TrackingContextExcludedEvent

    data class CloudBackupDeletionError(
        val errorMessage: String,
    ) : WalletSettingsAnalyticEvents(
        event = "Cloud Backup Deletion Error",
        params = mapOf(AnalyticsParam.ERROR_MESSAGE to errorMessage),
    )

    data class ForgetWalletRequest(
        val source: String,
        val cloudBackupState: CloudBackupState?,
        val isBackedUp: Boolean,
    ) : WalletSettingsAnalyticEvents(
        event = "Forget Wallet Request",
        params = buildMap {
            put(AnalyticsParam.SOURCE, source)
            put(MANUAL_BACKUP, isBackedUp.toYesNo())
            cloudBackupState?.let { put(AnalyticsParam.CLOUD_BACKUP, it.value) }
        },
    )

    class ForgetWalletScreen : WalletSettingsAnalyticEvents(
        event = "Forget Wallet Screen",
    )

    class WalletForgotten :
        WalletSettingsAnalyticEvents(event = "Wallet Forgotten", params = mobileWalletParams()),
        TrackingContextExcludedEvent

    class LogOutRequest : WalletSettingsAnalyticEvents(
        event = "Log Out Request",
    )

    class WalletLoggedOut :
        WalletSettingsAnalyticEvents(event = "Wallet Logged Out", params = mobileWalletParams()),
        TrackingContextExcludedEvent

    class DeleteWalletRequest : WalletSettingsAnalyticEvents(
        event = "Delete Wallet Request",
    )

    class DeleteWalletScreenOpened : WalletSettingsAnalyticEvents(
        event = "Delete Wallet Screen Opened",
    )

    class WalletDeleted :
        WalletSettingsAnalyticEvents(event = "Wallet Deleted", params = mobileWalletParams()),
        TrackingContextExcludedEvent

    data class DeleteWalletError(
        val errorMessage: String,
    ) : WalletSettingsAnalyticEvents(
        event = "Delete Wallet Error",
        params = mobileWalletParams(AnalyticsParam.ERROR_MESSAGE to errorMessage),
    ),
        TrackingContextExcludedEvent {

        constructor(error: SocialLoginError) : this(errorMessage = error.deletionMessage())
    }

    class ButtonRecoveryPhrase : WalletSettingsAnalyticEvents(
        event = "Button - Recovery phrase",
    )

    class ButtonGoogleDriveBackup : WalletSettingsAnalyticEvents(
        event = "Button - Cloud Backup",
    )

    data class NoticeBackupFirst(
        val source: String,
        val action: Action,
        val cloudBackupState: CloudBackupState? = null,
        val isBackedUp: Boolean? = null,
        val isSocialBackedUp: Boolean? = null,
    ) : WalletSettingsAnalyticEvents(
        event = "Notice - Backup First",
        params = buildMap {
            put(AnalyticsParam.SOURCE, source)
            put(ACTION, action.value)
            cloudBackupState?.let { put(AnalyticsParam.CLOUD_BACKUP, it.value) }
            isBackedUp?.let { put(MANUAL_BACKUP, it.toYesNo()) }
            isSocialBackedUp?.let { put(SOCIAL_BACKUP, it.toYesNo()) }
        },
    ) {
        enum class Action(val value: String) {
            AccessCode("Access Code"),
            Upgrade("Upgrade"),
            Remove("Remove"),
        }
    }

    class ButtonHardwareUpdate : WalletSettingsAnalyticEvents(
        event = "Button - Hardware Update",
    )

    class HardwareUpgradeScreenOpened : WalletSettingsAnalyticEvents(
        event = "Hardware Upgrade Screen Opened",
    )

    class ButtonCreateNewWallet : WalletSettingsAnalyticEvents(
        event = "Button - Create New Wallet",
    )

    class ButtonUpgradeCurrent : WalletSettingsAnalyticEvents(
        event = "Button - Upgrade Current",
    )

    class CreateWalletScreenOpened : WalletSettingsAnalyticEvents(
        event = "Create Wallet Screen Opened",
    )

    class HardwareBackupScreenOpened(source: AnalyticsParam.ScreensSources) : WalletSettingsAnalyticEvents(
        event = "Hardware Backup Screen Opened",
        params = mapOf(AnalyticsParam.SOURCE to source.value),
    )

    data class RecoveryPhraseScreenInfo(
        val source: String,
        val action: String,
    ) : WalletSettingsAnalyticEvents(
        event = "Recovery Phrase Screen Info",
        params = mapOf(
            AnalyticsParam.SOURCE to source,
            ACTION to action,
        ),
    )

    data class RecoveryPhraseScreen(
        val source: String,
        val action: String,
    ) : WalletSettingsAnalyticEvents(
        event = "Recovery Phrase Screen",
        params = mapOf(
            AnalyticsParam.SOURCE to source,
            ACTION to action,
        ),
    )

    data class RecoveryPhraseCheck(
        val source: String,
        val action: String,
    ) : WalletSettingsAnalyticEvents(
        event = "Recovery Phrase Check",
        params = mapOf(
            AnalyticsParam.SOURCE to source,
            ACTION to action,
        ),
    )

    data class BackupCompleteScreen(
        val source: String,
        val action: String,
        val backupType: AnalyticsParam.BackupType? = null,
    ) : WalletSettingsAnalyticEvents(
        event = "Backup Complete Screen",
        params = buildMap {
            put(AnalyticsParam.SOURCE, source)
            put(ACTION, action)
            backupType?.let { put(AnalyticsParam.BACKUP_TYPE, it.value) }
        },
    )

    data class AccessCodeScreenOpened(
        val source: String,
    ) : WalletSettingsAnalyticEvents(
        event = "Access Code Screen Opened",
        params = mapOf(AnalyticsParam.SOURCE to source),
    )

    data class ReEnterAccessCodeScreen(
        val source: String,
    ) : WalletSettingsAnalyticEvents(
        event = "Re-enter Access Code Screen",
        params = mapOf(AnalyticsParam.SOURCE to source),
    )

    class ButtonStartUpgrade : WalletSettingsAnalyticEvents(
        event = "Button - Start Upgrade",
    )

    class WalletUpgraded : WalletSettingsAnalyticEvents(
        event = "Wallet Upgraded",
    ), AppsFlyerIncludedEvent

    class WalletsReorder : WalletSettingsAnalyticEvents(
        event = "Longtap - Wallets Order",
    )

    enum class RecoveryPhraseScreenAction(val value: String) {
        Upgrade("Upgrade"),
        Backup("Backup"),
        AccessCode("Access Code"),
        Remove("Remove"),
    }

    /**
     * Cloud backup state of a wallet as it is shown to the user.
     *

     * no cloud access or the file is gone.
     */
    enum class CloudBackupState(val value: String) {
        Incomplete("Incomplete"),
        Done("Done"),
        ActionRequired("Action Required"),
    }
}

private fun Boolean.toYesNo(): String = if (this) "Yes" else "No"

private fun mobileWalletParams(vararg params: Pair<String, String>): Map<String, String> =
    mapOf(AnalyticsParam.PRODUCT_TYPE to AnalyticsParam.ProductType.MobileWallet.value, *params)

/** Fixed wording, so the values stay groupable in Amplitude; the cause may carry file names or urls */
private fun SocialLoginError.deletionMessage(): String = when (this) {
    SocialLoginError.BackupNotFound -> "Backup not found"
    SocialLoginError.CloudUnavailable -> "Cloud unavailable"
    SocialLoginError.NetworkError -> "Network error"
    is SocialLoginError.BackupWriteFailed -> "Delete error"
    is SocialLoginError.ServerError -> "Server error"
    is SocialLoginError.PersistenceFailed -> "Persistence error"
    // a deletion does not produce these, they come from the sign-in and restore flows
    SocialLoginError.SignInCanceled,
    SocialLoginError.ConsentDeclined,
    is SocialLoginError.SignInFailed,
    SocialLoginError.NoProviderAccount,
    SocialLoginError.ProviderUnavailable,
    SocialLoginError.BindingNotFound,
    SocialLoginError.BindingConflict,
    is SocialLoginError.RecoveryKeyDecryptionFailed,
    SocialLoginError.InvalidBackupFile,
    is SocialLoginError.UnsupportedBackupVersion,
    SocialLoginError.WalletAlreadySaved,
    SocialLoginError.HotWalletsLimitReached,
    SocialLoginError.PassphraseNotSupported,
    SocialLoginError.BackupAbandoned,
    is SocialLoginError.Unknown,
    -> "Unknown error"
}

private const val MANUAL_BACKUP = "Manual Backup"
private const val SOCIAL_BACKUP = "Social Backup"