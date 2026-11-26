package com.tangem.features.hotwallet

import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.navigation.FeatureEntry
import com.tangem.domain.models.wallet.UserWalletId

sealed interface HotWalletFeatureEntry : FeatureEntry {

    data class WalletBackup(
        val userWalletId: UserWalletId,
        val isColdWalletOptionShown: Boolean,
    ) : HotWalletFeatureEntry

    data class WalletHardwareBackup(
        val userWalletId: UserWalletId,
        val source: Source,
    ) : HotWalletFeatureEntry {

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
    ) : HotWalletFeatureEntry

    data class CreateMobileWallet(
        val source: AnalyticsParam.ScreensSources,
    ) : HotWalletFeatureEntry

    data class AddExistingWallet(
        val mode: Mode = Mode.RecoveryPhrase,
        val shouldSendOnboardingStarted: Boolean = false,
        val analyticsSource: AnalyticsParam.ScreensSources = AnalyticsParam.ScreensSources.ImportWallet,
    ) : HotWalletFeatureEntry {
        enum class Mode { RecoveryPhrase, CloudRestore }
    }

    data class UpdateAccessCode(
        val userWalletId: UserWalletId,
        val source: String,
        val nextScreen: FeatureEntry? = null,
        val shouldShowBackButton: Boolean = true,
        val canSkip: Boolean = false,
    ) : HotWalletFeatureEntry

    data class ViewPhrase(
        val userWalletId: UserWalletId,
    ) : HotWalletFeatureEntry

    data class ForgetWallet(
        val userWalletId: UserWalletId,
        val shouldDeleteCloudBackup: Boolean = false,
        val shouldDeleteSocialRecovery: Boolean = false,
    ) : HotWalletFeatureEntry

    data class WalletActivation(
        val userWalletId: UserWalletId,
        val isBackupExists: Boolean,
    ) : HotWalletFeatureEntry
}