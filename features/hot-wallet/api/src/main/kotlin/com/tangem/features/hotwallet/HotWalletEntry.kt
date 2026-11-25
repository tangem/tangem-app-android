package com.tangem.features.hotwallet

import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.navigation.FeatureEntry
import com.tangem.domain.models.wallet.UserWalletId

sealed interface HotWalletEntry : FeatureEntry {

    data class WalletBackup(
        val userWalletId: UserWalletId,
        val isColdWalletOptionShown: Boolean,
    ) : HotWalletEntry

    data class WalletHardwareBackup(
        val userWalletId: UserWalletId,
        val source: Source,
    ) : HotWalletEntry {

        /** Entry point the hardware wallet upgrade was started from, passed on through the story if one is shown */
        enum class Source {
            UPGRADE_BANNER,
            PERMANENT_BANNER,
            WALLET_SETTINGS,
            BACKUP,
        }
    }

    data class CreateHardwareWallet(
        val source: AnalyticsParam.ScreensSources,
    ) : HotWalletEntry

    data class CreateMobileWallet(
        val source: AnalyticsParam.ScreensSources,
    ) : HotWalletEntry

    data class AddExistingWallet(
        val mode: Mode = Mode.RecoveryPhrase,
        val shouldSendOnboardingStarted: Boolean = false,
        val analyticsSource: AnalyticsParam.ScreensSources = AnalyticsParam.ScreensSources.ImportWallet,
    ) : HotWalletEntry {
        enum class Mode { RecoveryPhrase, CloudRestore }
    }

    data class UpdateAccessCode(
        val userWalletId: UserWalletId,
        val source: String,
        val nextScreen: FeatureEntry? = null,
        val shouldShowBackButton: Boolean = true,
        val canSkip: Boolean = false,
    ) : HotWalletEntry

    data class ViewPhrase(
        val userWalletId: UserWalletId,
    ) : HotWalletEntry

    data class ForgetWallet(
        val userWalletId: UserWalletId,
        val shouldDeleteCloudBackup: Boolean = false,
        val shouldDeleteSocialRecovery: Boolean = false,
    ) : HotWalletEntry

    data class WalletActivation(
        val userWalletId: UserWalletId,
        val isBackupExists: Boolean,
    ) : HotWalletEntry
}