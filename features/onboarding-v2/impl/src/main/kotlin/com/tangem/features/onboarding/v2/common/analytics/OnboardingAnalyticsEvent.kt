package com.tangem.features.onboarding.v2.common.analytics

import com.tangem.core.analytics.models.*
import com.tangem.features.onboarding.v2.analytics.ExternalOnboardingAnalyticsEvents.WalletCreationType

internal sealed class OnboardingAnalyticsEvent(
    category: String,
    event: String,
    params: Map<String, String> = emptyMap(),
) : AnalyticsEvent(category, event, params) {

    sealed class Onboarding(
        event: String,
        params: Map<String, String> = emptyMap(),
    ) : OnboardingAnalyticsEvent(category = "Onboarding", event = event, params = params) {

        /**
         * Tracks the start of the onboarding process.
         */
        class Started(
            source: AnalyticsParam.ScreensSources? = null,
        ) : Onboarding(
            event = "Onboarding Started",
            params = buildMap {
                source?.value?.let { put(AnalyticsParam.SOURCE, it) }
            },
        ), CriticalEvent

        /**
         * Tracks the completion of the onboarding process.
         */
        class Finished(
            source: AnalyticsParam.ScreensSources? = null,
        ) : Onboarding(
            event = "Onboarding Finished",
            params = buildMap {
                source?.value?.let { put(AnalyticsParam.SOURCE, it) }
            },
        ), CriticalEvent

        class ButtonMobileWallet(
            source: String,
        ) : Onboarding(
            event = "Button - Mobile Wallet",
            params = mapOf(
                AnalyticsParam.SOURCE to source,
            ),
        )
    }

    sealed class CreateWallet(
        event: String,
        params: Map<String, String> = emptyMap(),
    ) : OnboardingAnalyticsEvent(category = "Onboarding / Create Wallet", event = event, params = params) {

        /**
         * Tracks opening of the create wallet screen.
         */
        class ScreenOpened : CreateWallet("Create Wallet Screen Opened"), CriticalEvent

        /**
         * Tracks the user clicking the "Create Wallet" button.
         */
        class ButtonCreateWallet : CreateWallet("Button - Create Wallet"), CriticalEvent

        /**
         * Tracks the user clicking the "Other Options" button on the create wallet screen.
         */
        class ButtonOtherOptions : CreateWallet("Button - Other Options"), CriticalEvent

        /**
         * Tracks successful wallet creation, either on a Tangem card or as a mobile wallet.
         */
        class WalletCreatedSuccessfully(
            creationType: WalletCreationType = WalletCreationType.PrivateKey,
            seedPhraseLength: Int? = null,
            passPhraseState: AnalyticsParam.EmptyFull,
            referralId: String?,
            source: AnalyticsParam.ScreensSources? = null,
            isFirstMobileWallet: Boolean? = null,
        ) : CreateWallet(
            event = "Wallet Created Successfully",
            params = buildMap {
                put("Creation Type", creationType.value)
                put("Passphrase", passPhraseState.value)
                if (seedPhraseLength != null) {
                    put("Seed Phrase Length", seedPhraseLength.toString())
                }
                source?.value?.let { put(AnalyticsParam.SOURCE, it) }
                isFirstMobileWallet?.let { put(FIRST_MOBILE_WALLET, if (it) "True" else "False") }
                putAll(getReferralParams(referralId))
            },
        ), AppsFlyerIncludedEvent, CriticalEvent, OtelIncludedEvent {

            // Product Type is injected by the card/hot-wallet context params interceptors
            override val otelMetric = OtelMetric.Counter(allowedParams = setOf(AnalyticsParam.PRODUCT_TYPE))
        }
    }

    sealed class SeedPhrase(
        event: String,
        params: Map<String, String> = emptyMap(),
    ) : OnboardingAnalyticsEvent(category = "Onboarding / Seed Phrase", event = event, params = params) {

        class CreateMobileScreenOpened(
            source: AnalyticsParam.ScreensSources,
        ) : SeedPhrase(
            event = "Create Mobile Screen Opened",
            params = mapOf(
                AnalyticsParam.SOURCE to source.value,
            ),
        ), AppsFlyerIncludedEvent

        class ButtonImportWallet : SeedPhrase("Button - Import Wallet")
        /**
         * Tracks opening of the seed phrase import screen.
         */
        class ImportSeedPhraseScreenOpened : SeedPhrase("Import Seed Phrase Screen Opened"), CriticalEvent
        class ButtonImport : SeedPhrase("Button - Import")
    }

    sealed class Backup(
        event: String,
        params: Map<String, String> = emptyMap(),
    ) : OnboardingAnalyticsEvent(category = "Onboarding / Backup", event = event, params = params) {

        /** Any backup of a mobile wallet finished successfully — the recovery phrase one or a cloud one */
        class Finished(
            backupType: AnalyticsParam.BackupType,
        ) : Backup(
            event = "Backup Finished",
            params = mapOf(BACKUP_TYPE to backupType.value),
        )

        /**
         * The "Import existing wallet" chooser was shown (recovery phrase / cloud backup).
         *
         * @param isSelectedWalletUnrelated the chooser is about a new wallet, so the card and mobile wallet context
         * interceptors must not add the selected wallet's params
         */
        class ImportWalletRequest(
            isCloudBackupAvailable: Boolean,
            val isSelectedWalletUnrelated: Boolean = false,
        ) : Backup(
            event = "Import Wallet Request",
            params = mapOf(CLOUD_BACKUP to if (isCloudBackupAvailable) "Available" else "Unavailable"),
        ), TrackingContextExcludedEvent {

            override val isTrackingContextExcluded: Boolean
                get() = isSelectedWalletUnrelated
        }

        class SelectCloudBackupScreen(
            backupCount: Int,
        ) : Backup(
            event = "Select Cloud Backup Screen",
            params = mapOf(BACKUP_COUNT to backupCount.toString()),
        )

        class EnterCloudBackupPasswordScreen : Backup(
            event = "Enter Cloud Backup Password Screen",
        )

        class ImportCompletedScreenOpened(
            backupType: AnalyticsParam.BackupType,
        ) : Backup(
            event = "Import Completed Screen Opened",
            params = mapOf(BACKUP_TYPE to backupType.value),
        )

        class ImportCloudBackupError(
            errorMessage: String,
        ) : Backup(
            event = "Import Cloud Backup Error",
            params = mapOf(ERROR_MESSAGE to errorMessage),
        )

        class WrongCloudBackupPassword : Backup(
            event = "Wrong Cloud Backup Password",
        )
    }

    sealed class ExistingWallet(
        event: String,
        params: Map<String, String> = emptyMap(),
    ) : OnboardingAnalyticsEvent(category = "Onboarding / Existing Wallet", event = event, params = params) {

        class AlreadyActivatedScreenOpened : ExistingWallet("Already Activated Screen Opened")

        class ButtonActivatedEarlier : ExistingWallet("Button - Activated Earlier")

        class ButtonNewWallet : ExistingWallet("Button - New Wallet")

        class ButtonClose : ExistingWallet("Button - Close")

        class SyncScreenOpened : ExistingWallet("Sync Screen Opened")

        class ButtonSyncWallet : ExistingWallet("Button - Sync Wallet")

        class SyncFinished(
            result: Result,
            tapsCount: Int,
            durationMillis: Long,
            tokensCount: Int,
            failedAccountsCount: Int,
            isTangemPaySynced: Boolean?,
            errorCode: Int? = null,
        ) : ExistingWallet(
            event = "Sync Finished",
            params = buildMap {
                put(RESULT, result.value)
                put(TAPS_COUNT, "$tapsCount")
                put(DURATION, "$durationMillis")
                put(TOKENS_COUNT, "$tokensCount")
                put(FAILED_ACCOUNTS_COUNT, "$failedAccountsCount")
                isTangemPaySynced?.let { put(TANGEM_PAY_SYNCED, "$it") }
                errorCode?.let { put(ERROR_CODE, "$it") }
            },
        ) {

            enum class Result(val value: String) {
                Success("Success"),
                Partial("Partial"),
                Failed("Failed"),
            }
        }

        class SyncIncomplete(attempt: Int) : ExistingWallet(
            event = "Error - Sync Incomplete",
            params = mapOf(ATTEMPT to "$attempt"),
        )

        class ButtonTryAgain(attempt: Int) : ExistingWallet(
            event = "Button - Try Again",
            params = mapOf(ATTEMPT to "$attempt"),
        )

        class ButtonLater(attempt: Int) : ExistingWallet(
            event = "Button - Later",
            params = mapOf(ATTEMPT to "$attempt"),
        )

        class DoneScreenOpened(isSynced: Boolean) : ExistingWallet(
            event = "Done Screen Opened",
            params = mapOf(SYNCED to "$isSynced"),
        )

        class ButtonFinish(isSynced: Boolean) : ExistingWallet(
            event = "Button - Finish",
            params = mapOf(SYNCED to "$isSynced"),
        )
    }

    sealed class Error(
        event: String,
        params: Map<String, String> = emptyMap(),
    ) : OnboardingAnalyticsEvent(category = "Error", event = event, params = params) {

        data class OfflineAttestationFailed(
            val source: AnalyticsParam.ScreensSources,
        ) : Error(
            event = "Offline Attestation Failed",
            params = mapOf(AnalyticsParam.SOURCE to source.value),
        )
    }
}

private const val BACKUP_COUNT = "Backup Count"
private const val ERROR_MESSAGE = "Error Message"
private const val CLOUD_BACKUP = "Cloud Backup"
private const val BACKUP_TYPE = "Backup Type"
private const val RESULT = "Result"
private const val TAPS_COUNT = "Taps Count"
private const val DURATION = "Duration"
private const val TOKENS_COUNT = "Tokens Count"
private const val FAILED_ACCOUNTS_COUNT = "Failed Accounts Count"
private const val TANGEM_PAY_SYNCED = "Tangem Pay Synced"
private const val ERROR_CODE = "Error Code"
private const val ATTEMPT = "Attempt"
private const val SYNCED = "Synced"
private const val FIRST_MOBILE_WALLET = "First Mobile Wallet"