package com.tangem.tap.common.analytics.paramsInterceptor

import com.google.common.truth.Truth.assertThat
import com.tangem.common.test.domain.card.MockScanResponseFactory
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.analytics.models.Basic
import com.tangem.core.analytics.models.event.OnboardingAnalyticsEvent
import com.tangem.core.analytics.models.event.SignIn
import com.tangem.domain.card.analytics.IntroductionProcess
import com.tangem.domain.card.configs.GenericCardConfig
import com.tangem.domain.tokens.model.analytics.TokenScreenAnalyticsEvent
import com.tangem.domain.wallets.analytics.WalletSettingsAnalyticEvents
import com.tangem.test.core.ProvideTestModels
import io.mockk.mockk
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class WalletContextInterceptorsExclusionTest {

    private val cardInterceptor = CardContextInterceptor(
        scanResponse = MockScanResponseFactory.create(
            cardConfig = GenericCardConfig(maxWalletCount = 2),
            derivedKeys = emptyMap(),
        ),
        walletsRepository = mockk(),
    )
    private val hotWalletInterceptor = HotWalletContextInterceptor()

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN an event WHEN canBeAppliedTo THEN each wallet context takes it as before`(model: ExclusionModel) {
        // Act
        val actual = Applied(
            card = cardInterceptor.canBeAppliedTo(model.event),
            mobileWallet = hotWalletInterceptor.canBeAppliedTo(model.event),
        )

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    private fun provideTestModels() = listOf(
        ExclusionModel(
            name = "regular event",
            event = Basic.BalanceLoaded(balance = AnalyticsParam.CardBalanceState.Empty, tokensCount = null),
            expected = Applied(card = true, mobileWallet = true),
        ),
        ExclusionModel(
            name = "wallet settings deletion",
            event = WalletSettingsAnalyticEvents.SocialRecoveryDeleted(),
            expected = Applied(card = false, mobileWallet = false),
        ),
        ExclusionModel(
            name = "card was scanned",
            event = Basic.CardWasScanned(source = AnalyticsParam.ScreensSources.Settings),
            expected = Applied(card = false, mobileWallet = false),
        ),
        ExclusionModel(
            name = "sign in screen opened",
            event = SignIn.ScreenOpened(walletsCount = 1),
            expected = Applied(card = false, mobileWallet = false),
        ),
        ExclusionModel(
            name = "add wallet",
            event = SignIn.ButtonAddWallet(sources = AnalyticsParam.ScreensSources.SignIn),
            expected = Applied(card = false, mobileWallet = false),
        ),
        ExclusionModel(
            name = "scan card",
            event = IntroductionProcess.ButtonScanCard(source = AnalyticsParam.ScreensSources.Intro),
            expected = Applied(card = false, mobileWallet = false),
        ),
        ExclusionModel(
            name = "import existing wallet",
            event = IntroductionProcess.ButtonImportExistingWallet(),
            expected = Applied(card = false, mobileWallet = true),
        ),
        ExclusionModel(
            name = "unlock all with biometric",
            event = SignIn.ButtonUnlockAllWithBiometric(),
            expected = Applied(card = true, mobileWallet = false),
        ),
        ExclusionModel(
            name = "quick top up",
            event = TokenScreenAnalyticsEvent.ButtonQuickTopUp(
                token = "ETH",
                blockchain = "Ethereum",
                currency = "USD",
                value = "10",
            ),
            expected = Applied(card = true, mobileWallet = false),
        ),
        ExclusionModel(
            name = "biometric updated from unlock all",
            event = SignIn.ErrorBiometricUpdated(isFromUnlockAll = true),
            expected = Applied(card = false, mobileWallet = false),
        ),
        ExclusionModel(
            name = "biometric updated from one wallet",
            event = SignIn.ErrorBiometricUpdated(isFromUnlockAll = false),
            expected = Applied(card = true, mobileWallet = true),
        ),
        ExclusionModel(
            name = "import wallet request for an unrelated wallet",
            event = OnboardingAnalyticsEvent.Backup.ImportWalletRequest(
                cloudBackup = AnalyticsParam.CloudBackupAvailability.Available,
                isSelectedWalletUnrelated = true,
            ),
            expected = Applied(card = false, mobileWallet = false),
        ),
        ExclusionModel(
            name = "import wallet request for the selected wallet",
            event = OnboardingAnalyticsEvent.Backup.ImportWalletRequest(
                cloudBackup = AnalyticsParam.CloudBackupAvailability.Available,
                isSelectedWalletUnrelated = false,
            ),
            expected = Applied(card = true, mobileWallet = true),
        ),
    )

    internal data class ExclusionModel(val name: String, val event: AnalyticsEvent, val expected: Applied) {
        override fun toString(): String = name
    }

    internal data class Applied(val card: Boolean, val mobileWallet: Boolean)
}