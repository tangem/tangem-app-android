package com.tangem.features.onboarding.v2.common.analytics

import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.analytics.models.CardContextExcluded
import com.tangem.core.analytics.models.MobileContextExcluded
import com.tangem.core.analytics.models.OtelIncludedEvent
import com.tangem.features.onboarding.v2.analytics.ExternalOnboardingAnalyticsEvents.WalletCreationType
import com.tangem.features.onboarding.v2.common.analytics.OnboardingAnalyticsEvent.ExistingWallet.SyncFinished.Result as SyncResult
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class OnboardingAnalyticsEventTest {

    private val events = DefaultExternalOnboardingAnalyticsEvents()

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN an onboarding event WHEN built THEN id, params and wallet context exclusion match the spec`(
        model: EventModel,
    ) {
        // Act
        val actual = EventSpec(
            id = model.event.id,
            params = model.event.params,
            isCardContextExcluded = model.event.let { it is CardContextExcluded && it.isTrackingContextExcluded },
            isMobileContextExcluded = model.event.let { it is MobileContextExcluded && it.isTrackingContextExcluded },
        )

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    @Test
    fun `GIVEN wallet created WHEN otel params classified THEN only the interceptor product type is exported`() {
        // Arrange
        val event = events.walletCreatedSuccessfully(
            creationType = WalletCreationType.PrivateKey,
            seedPhraseLength = 12,
            passPhraseState = AnalyticsParam.EmptyFull.Empty,
            referralId = "referral",
            source = AnalyticsParam.ScreensSources.Onboarding,
        )
        val allowedParams = (event as OtelIncludedEvent).otelMetric.allowedParams

        // Act
        val dropped = event.params.keys - allowedParams
        val fromInterceptors = allowedParams - event.params.keys

        // Assert
        assertThat(dropped).containsExactly(
            "Creation Type",
            "Passphrase",
            "Seed Phrase Length",
            "Source",
            "Referral",
            "Referral_ID",
        )
        assertThat(fromInterceptors).containsExactly("Product Type")
        assertThat(event.otelParamOverrides).isEmpty()
    }

    @Suppress("LongMethod")
    private fun provideTestModels() = listOf(
        EventModel(
            name = "onboarding started with a source",
            event = events.onboardingStarted(AnalyticsParam.ScreensSources.SignIn),
            expected = EventSpec(id = "[Onboarding] Onboarding Started", params = mapOf("Source" to "Sign In")),
        ),
        EventModel(
            name = "onboarding started without a source",
            event = events.onboardingStarted(),
            expected = EventSpec(id = "[Onboarding] Onboarding Started"),
        ),
        EventModel(
            name = "onboarding started for an existing wallet",
            event = events.onboardingStarted(AnalyticsParam.ScreensSources.ExistingWallet),
            expected = EventSpec(
                id = "[Onboarding] Onboarding Started",
                params = mapOf("Source" to "Existing Wallet"),
            ),
        ),
        EventModel(
            name = "onboarding finished with a source",
            event = events.onboardingFinished(AnalyticsParam.ScreensSources.SignIn),
            expected = EventSpec(id = "[Onboarding] Onboarding Finished", params = mapOf("Source" to "Sign In")),
        ),
        EventModel(
            name = "onboarding finished without a source",
            event = events.onboardingFinished(),
            expected = EventSpec(id = "[Onboarding] Onboarding Finished"),
        ),
        EventModel(
            name = "onboarding finished for an existing wallet",
            event = events.onboardingFinished(AnalyticsParam.ScreensSources.ExistingWallet),
            expected = EventSpec(
                id = "[Onboarding] Onboarding Finished",
                params = mapOf("Source" to "Existing Wallet"),
            ),
        ),
        EventModel(
            name = "mobile wallet button",
            event = events.buttonMobileWallet(source = AnalyticsParam.ScreensSources.AddNewWallet.value),
            expected = EventSpec(
                id = "[Onboarding] Button - Mobile Wallet",
                params = mapOf("Source" to "Add New Wallet"),
            ),
        ),
        EventModel(
            name = "create wallet screen opened",
            event = OnboardingAnalyticsEvent.CreateWallet.ScreenOpened(),
            expected = EventSpec(id = "[Onboarding / Create Wallet] Create Wallet Screen Opened"),
        ),
        EventModel(
            name = "create wallet button",
            event = events.buttonCreateWallet(),
            expected = EventSpec(id = "[Onboarding / Create Wallet] Button - Create Wallet"),
        ),
        EventModel(
            name = "other options button",
            event = OnboardingAnalyticsEvent.CreateWallet.ButtonOtherOptions(),
            expected = EventSpec(id = "[Onboarding / Create Wallet] Button - Other Options"),
        ),
        EventModel(
            name = "wallet created with every param",
            event = events.walletCreatedSuccessfully(
                creationType = WalletCreationType.NewSeed,
                seedPhraseLength = 24,
                passPhraseState = AnalyticsParam.EmptyFull.Full,
                referralId = "ref-42",
                source = AnalyticsParam.ScreensSources.SocialLogin,
                isFirstMobileWallet = true,
            ),
            expected = EventSpec(
                id = "[Onboarding / Create Wallet] Wallet Created Successfully",
                params = mapOf(
                    "Creation Type" to "New Seed",
                    "Passphrase" to "Full",
                    "Seed Phrase Length" to "24",
                    "Source" to "Social Login",
                    "First Mobile Wallet" to "True",
                    "Referral" to "True",
                    "Referral_ID" to "ref-42",
                ),
            ),
        ),
        EventModel(
            name = "wallet created as an additional mobile wallet",
            event = events.walletCreatedSuccessfully(
                creationType = WalletCreationType.SeedImport,
                seedPhraseLength = 12,
                passPhraseState = AnalyticsParam.EmptyFull.Empty,
                referralId = null,
                isFirstMobileWallet = false,
            ),
            expected = EventSpec(
                id = "[Onboarding / Create Wallet] Wallet Created Successfully",
                params = mapOf(
                    "Creation Type" to "Seed Import",
                    "Passphrase" to "Empty",
                    "Seed Phrase Length" to "12",
                    "First Mobile Wallet" to "False",
                    "Referral" to "False",
                    "Referral_ID" to "Empty",
                ),
            ),
        ),
        EventModel(
            name = "wallet created with defaults",
            event = events.walletCreatedSuccessfully(
                passPhraseState = AnalyticsParam.EmptyFull.Empty,
                referralId = null,
            ),
            expected = EventSpec(
                id = "[Onboarding / Create Wallet] Wallet Created Successfully",
                params = mapOf(
                    "Creation Type" to "Private Key",
                    "Passphrase" to "Empty",
                    "Referral" to "False",
                    "Referral_ID" to "Empty",
                ),
            ),
        ),
        EventModel(
            name = "create mobile screen opened",
            event = events.createMobileScreenOpened(AnalyticsParam.ScreensSources.Intro),
            expected = EventSpec(
                id = "[Onboarding / Seed Phrase] Create Mobile Screen Opened",
                params = mapOf("Source" to "Introduction"),
            ),
        ),
        EventModel(
            name = "import wallet button",
            event = events.buttonImportWallet(),
            expected = EventSpec(id = "[Onboarding / Seed Phrase] Button - Import Wallet"),
        ),
        EventModel(
            name = "import seed phrase screen opened",
            event = events.importSeedPhraseScreenOpened(),
            expected = EventSpec(id = "[Onboarding / Seed Phrase] Import Seed Phrase Screen Opened"),
        ),
        EventModel(
            name = "import button",
            event = events.buttonImport(),
            expected = EventSpec(id = "[Onboarding / Seed Phrase] Button - Import"),
        ),
        EventModel(
            name = "backup finished",
            event = events.backupFinished(AnalyticsParam.BackupType.Manual),
            expected = EventSpec(
                id = "[Onboarding / Backup] Backup Finished",
                params = mapOf("Backup Type" to "Manual"),
            ),
        ),
        EventModel(
            name = "import wallet request for an unrelated wallet",
            event = events.importWalletRequest(
                isCloudBackupAvailable = true,
                isSelectedWalletUnrelated = true,
            ),
            expected = EventSpec(
                id = "[Onboarding / Backup] Import Wallet Request",
                params = mapOf("Cloud Backup" to "Available"),
                isCardContextExcluded = true,
                isMobileContextExcluded = true,
            ),
        ),
        EventModel(
            name = "import wallet request for the selected wallet",
            event = events.importWalletRequest(isCloudBackupAvailable = false),
            expected = EventSpec(
                id = "[Onboarding / Backup] Import Wallet Request",
                params = mapOf("Cloud Backup" to "Unavailable"),
            ),
        ),
        EventModel(
            name = "select cloud backup screen",
            event = events.selectCloudBackupScreen(backupCount = 3),
            expected = EventSpec(
                id = "[Onboarding / Backup] Select Cloud Backup Screen",
                params = mapOf("Backup Count" to "3"),
            ),
        ),
        EventModel(
            name = "enter cloud backup password screen",
            event = events.enterCloudBackupPasswordScreen(),
            expected = EventSpec(id = "[Onboarding / Backup] Enter Cloud Backup Password Screen"),
        ),
        EventModel(
            name = "import completed screen opened",
            event = events.importCompletedScreenOpened(AnalyticsParam.BackupType.Cloud),
            expected = EventSpec(
                id = "[Onboarding / Backup] Import Completed Screen Opened",
                params = mapOf("Backup Type" to "Cloud"),
            ),
        ),
        EventModel(
            name = "import cloud backup error",
            event = events.importCloudBackupError(errorMessage = "Read error"),
            expected = EventSpec(
                id = "[Onboarding / Backup] Import Cloud Backup Error",
                params = mapOf("Error Message" to "Read error"),
            ),
        ),
        EventModel(
            name = "wrong cloud backup password",
            event = events.wrongCloudBackupPassword(),
            expected = EventSpec(id = "[Onboarding / Backup] Wrong Cloud Backup Password"),
        ),
        EventModel(
            name = "offline attestation failed",
            event = events.offlineAttestationFailed(AnalyticsParam.ScreensSources.Onboarding),
            expected = EventSpec(
                id = "[Error] Offline Attestation Failed",
                params = mapOf("Source" to "Onboarding"),
            ),
        ),
        EventModel(
            name = "already activated screen opened",
            event = events.alreadyActivatedScreenOpened(),
            expected = EventSpec(id = "[Onboarding / Existing Wallet] Already Activated Screen Opened"),
        ),
        EventModel(
            name = "activated earlier button",
            event = events.buttonActivatedEarlier(),
            expected = EventSpec(id = "[Onboarding / Existing Wallet] Button - Activated Earlier"),
        ),
        EventModel(
            name = "new wallet button",
            event = events.buttonNewWallet(),
            expected = EventSpec(id = "[Onboarding / Existing Wallet] Button - New Wallet"),
        ),
        EventModel(
            name = "already activated close button",
            event = events.buttonCloseAlreadyActivated(),
            expected = EventSpec(id = "[Onboarding / Existing Wallet] Button - Close"),
        ),
        EventModel(
            name = "sync screen opened",
            event = OnboardingAnalyticsEvent.ExistingWallet.SyncScreenOpened(),
            expected = EventSpec(id = "[Onboarding / Existing Wallet] Sync Screen Opened"),
        ),
        EventModel(
            name = "sync wallet button",
            event = OnboardingAnalyticsEvent.ExistingWallet.ButtonSyncWallet(),
            expected = EventSpec(id = "[Onboarding / Existing Wallet] Button - Sync Wallet"),
        ),
        syncFinished(
            SyncResult.Success,
            isTangemPaySynced = true,
            errorCode = null,
            expected = mapOf("Result" to "Success", "Tangem Pay Synced" to "true"),
        ),
        syncFinished(
            SyncResult.Partial,
            isTangemPaySynced = false,
            errorCode = null,
            expected = mapOf("Result" to "Partial", "Tangem Pay Synced" to "false"),
        ),
        syncFinished(
            SyncResult.Failed,
            isTangemPaySynced = false,
            errorCode = 50004,
            expected = mapOf("Result" to "Failed", "Tangem Pay Synced" to "false", "Error Code" to "50004"),
        ),
        syncFinished(
            SyncResult.Success,
            isTangemPaySynced = null,
            errorCode = null,
            expected = mapOf("Result" to "Success"),
        ),
        EventModel(
            name = "sync incomplete",
            event = OnboardingAnalyticsEvent.ExistingWallet.SyncIncomplete(attempt = 1),
            expected = EventSpec(
                id = "[Onboarding / Existing Wallet] Error - Sync Incomplete",
                params = mapOf("Attempt" to "1"),
            ),
        ),
        EventModel(
            name = "try again button",
            event = OnboardingAnalyticsEvent.ExistingWallet.ButtonTryAgain(attempt = 2),
            expected = EventSpec(
                id = "[Onboarding / Existing Wallet] Button - Try Again",
                params = mapOf("Attempt" to "2"),
            ),
        ),
        EventModel(
            name = "later button",
            event = OnboardingAnalyticsEvent.ExistingWallet.ButtonLater(attempt = 3),
            expected = EventSpec(
                id = "[Onboarding / Existing Wallet] Button - Later",
                params = mapOf("Attempt" to "3"),
            ),
        ),
        EventModel(
            name = "done screen opened synced",
            event = OnboardingAnalyticsEvent.ExistingWallet.DoneScreenOpened(isSynced = true),
            expected = EventSpec(
                id = "[Onboarding / Existing Wallet] Done Screen Opened",
                params = mapOf("Synced" to "true"),
            ),
        ),
        EventModel(
            name = "done screen opened not synced",
            event = OnboardingAnalyticsEvent.ExistingWallet.DoneScreenOpened(isSynced = false),
            expected = EventSpec(
                id = "[Onboarding / Existing Wallet] Done Screen Opened",
                params = mapOf("Synced" to "false"),
            ),
        ),
        EventModel(
            name = "finish button synced",
            event = OnboardingAnalyticsEvent.ExistingWallet.ButtonFinish(isSynced = true),
            expected = EventSpec(
                id = "[Onboarding / Existing Wallet] Button - Finish",
                params = mapOf("Synced" to "true"),
            ),
        ),
        EventModel(
            name = "finish button not synced",
            event = OnboardingAnalyticsEvent.ExistingWallet.ButtonFinish(isSynced = false),
            expected = EventSpec(
                id = "[Onboarding / Existing Wallet] Button - Finish",
                params = mapOf("Synced" to "false"),
            ),
        ),
    )

    private fun syncFinished(
        result: SyncResult,
        isTangemPaySynced: Boolean?,
        errorCode: Int?,
        expected: Map<String, String>,
    ) = EventModel(
        name = "sync finished ${result.name}, Tangem Pay synced $isTangemPaySynced",
        event = OnboardingAnalyticsEvent.ExistingWallet.SyncFinished(
            result = result,
            tapsCount = 2,
            durationMillis = 15_300,
            tokensCount = 12,
            failedAccountsCount = 1,
            isTangemPaySynced = isTangemPaySynced,
            errorCode = errorCode,
        ),
        expected = EventSpec(
            id = "[Onboarding / Existing Wallet] Sync Finished",
            params = mapOf(
                "Taps Count" to "2",
                "Duration" to "15300",
                "Tokens Count" to "12",
                "Failed Accounts Count" to "1",
            ) + expected,
        ),
    )

    internal data class EventModel(val name: String, val event: AnalyticsEvent, val expected: EventSpec) {
        override fun toString(): String = name
    }

    internal data class EventSpec(
        val id: String,
        val params: Map<String, String> = emptyMap(),
        val isCardContextExcluded: Boolean = false,
        val isMobileContextExcluded: Boolean = false,
    )
}