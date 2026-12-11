package com.tangem.features.introduction.impl.model

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.ui.message.DialogMessage
import com.tangem.core.ui.message.dialog.Dialogs
import com.tangem.domain.appsflyer.repository.AppsFlyerRepository
import com.tangem.domain.hotwallet.IsFirstMobileWalletUseCase
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.wallets.analytics.Settings.NoticeMobileWalletLimit
import com.tangem.domain.wallets.models.AppsFlyerConversionData
import com.tangem.domain.wallets.models.CreateHotWalletError
import com.tangem.domain.wallets.usecase.CreateHotWalletUseCase
import com.tangem.features.onboarding.v2.analytics.ExternalOnboardingAnalyticsEvents
import com.tangem.features.onboarding.v2.analytics.ExternalOnboardingAnalyticsEvents.WalletCreationType
import com.tangem.features.wallet.WalletFeatureEntry
import com.tangem.hot.sdk.model.HotAuth
import com.tangem.hot.sdk.model.MnemonicType
import com.tangem.test.core.stubAnalyticsEventsFactory
import io.mockk.Called
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.runs
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class IntroductionMobileWalletCreatorTest {

    private val createHotWalletUseCase: CreateHotWalletUseCase = mockk()
    private val appsFlyerRepository: AppsFlyerRepository = mockk()
    private val isFirstMobileWalletUseCase: IsFirstMobileWalletUseCase = mockk()
    private val analyticsEventHandler: AnalyticsEventHandler = mockk()
    private val onboardingAnalyticsEvents = stubAnalyticsEventsFactory<ExternalOnboardingAnalyticsEvents>()
    private val router: Router = mockk(relaxed = true)
    private val messageSender: UiMessageSender = mockk(relaxed = true)
    private val onFailed: () -> Unit = mockk(relaxed = true)

    private val sentEvents = mutableListOf<AnalyticsEvent>()

    private val creator = IntroductionMobileWalletCreator(
        createHotWalletUseCase = createHotWalletUseCase,
        referral = IntroductionReferral(appsFlyerRepository),
        isFirstMobileWalletUseCase = isFirstMobileWalletUseCase,
        analyticsEventHandler = analyticsEventHandler,
        onboardingAnalyticsEvents = onboardingAnalyticsEvents,
        router = router,
        messageSender = messageSender,
    )

    @BeforeEach
    fun resetMocks() {
        clearMocks(
            createHotWalletUseCase,
            appsFlyerRepository,
            isFirstMobileWalletUseCase,
            analyticsEventHandler,
            router,
            messageSender,
            onFailed,
        )
        sentEvents.clear()
        every { analyticsEventHandler.send(capture(sentEvents)) } just runs
        coEvery { appsFlyerRepository.getConversionData() } returns null
        coEvery { isFirstMobileWalletUseCase(WALLET_ID) } returns true
    }

    @Test
    fun `GIVEN the wallet is created WHEN invoked THEN the funnel is reported and the wallet opens`() = runTest {
        // Arrange
        val wallet = hotWallet()
        coEvery {
            createHotWalletUseCase(auth = HotAuth.NoAuth, mnemonicType = MnemonicType.Words12)
        } returns wallet.right()

        // Act
        creator.createAndOpen(source = SOURCE, beforeOpen = {}, onFailed = onFailed)

        // Assert
        assertThat(sentEvents).containsExactly(
            onboardingAnalyticsEvents.onboardingStarted(source = SOURCE),
            onboardingAnalyticsEvents.createMobileScreenOpened(source = SOURCE),
            onboardingAnalyticsEvents.buttonCreateWallet(),
            onboardingAnalyticsEvents.onboardingFinished(source = SOURCE),
            walletCreated(referralId = null),
        ).inOrder()
        verify(exactly = 1) { router.replaceAll(WalletFeatureEntry) }
        verify { messageSender wasNot Called }
        verify { onFailed wasNot Called }
    }

    @Test
    fun `GIVEN the wallet is created WHEN invoked THEN the screen settles before the stack swaps`() = runTest {
        // Arrange
        coEvery { createHotWalletUseCase(any(), any()) } returns hotWallet().right()
        val order = mutableListOf<String>()
        every { router.replaceAll(WalletFeatureEntry) } answers { order += "open" }

        // Act
        creator.createAndOpen(source = SOURCE, beforeOpen = { order += "settle" }, onFailed = onFailed)

        // Assert
        assertThat(order).containsExactly("settle", "open").inOrder()
    }

    @Test
    fun `GIVEN the creation fails WHEN invoked THEN the viewer is told and the caller notified`() = runTest {
        // Arrange
        coEvery { createHotWalletUseCase(any(), any()) } returns CreateHotWalletError.Failed(IllegalStateException("boom")).left()

        // Act
        creator.createAndOpen(source = SOURCE, beforeOpen = {}, onFailed = onFailed)

        // Assert
        verify(exactly = 1) { messageSender.send(any<DialogMessage>()) }
        verify(exactly = 1) { onFailed() }
        verify { router wasNot Called }
        assertThat(sentEvents).containsExactly(
            onboardingAnalyticsEvents.onboardingStarted(source = SOURCE),
            onboardingAnalyticsEvents.createMobileScreenOpened(source = SOURCE),
            onboardingAnalyticsEvents.buttonCreateWallet(),
        ).inOrder()
    }

    @Test
    fun `GIVEN hot wallets limit reached WHEN invoked THEN the limit is reported and the dialog is shown`() =
        runTest {
            // Arrange
            coEvery { createHotWalletUseCase(any(), any()) } returns CreateHotWalletError.LimitReached.left()
            val message = slot<DialogMessage>()
            every { messageSender.send(capture(message)) } just runs

            // Act
            creator.createAndOpen(source = SOURCE, beforeOpen = {}, onFailed = onFailed)

            // Assert
            assertThat(message.captured.message).isEqualTo(Dialogs.hotWalletsLimitReachedDialog().message)
            assertThat(message.captured.title).isEqualTo(Dialogs.hotWalletsLimitReachedDialog().title)
            assertThat(sentEvents).containsExactly(
                onboardingAnalyticsEvents.onboardingStarted(source = SOURCE),
                onboardingAnalyticsEvents.createMobileScreenOpened(source = SOURCE),
                onboardingAnalyticsEvents.buttonCreateWallet(),
                NoticeMobileWalletLimit(
                    type = NoticeMobileWalletLimit.Type.Create,
                    limit = NoticeMobileWalletLimit.Limit.MobileWallets,
                ),
            ).inOrder()
            verify(exactly = 1) { onFailed() }
            verify { router wasNot Called }
        }

    @Test
    fun `GIVEN a referral WHEN the wallet is created THEN the referral id is reported`() = runTest {
        // Arrange
        coEvery { createHotWalletUseCase(any(), any()) } returns hotWallet().right()
        coEvery {
            appsFlyerRepository.getConversionData()
        } returns AppsFlyerConversionData(refcode = "ref-42", campaign = null)

        // Act
        creator.createAndOpen(source = SOURCE, beforeOpen = {}, onFailed = onFailed)

        // Assert
        assertThat(sentEvents.last()).isEqualTo(walletCreated(referralId = "ref-42"))
    }

    @Test
    fun `GIVEN the referral store fails WHEN the wallet is created THEN the wallet still opens`() = runTest {
        // Arrange
        coEvery { createHotWalletUseCase(any(), any()) } returns hotWallet().right()
        coEvery { appsFlyerRepository.getConversionData() } throws IllegalStateException("corrupt store")

        // Act
        creator.createAndOpen(source = SOURCE, beforeOpen = {}, onFailed = onFailed)

        // Assert
        assertThat(sentEvents.last()).isEqualTo(walletCreated(referralId = null))
        verify(exactly = 1) { router.replaceAll(WalletFeatureEntry) }
        verify { onFailed wasNot Called }
    }

    @Test
    fun `GIVEN a mobile wallet was created before WHEN the wallet is created THEN it is not reported as the first`() =
        runTest {
            // Arrange
            coEvery { createHotWalletUseCase(any(), any()) } returns hotWallet().right()
            coEvery { isFirstMobileWalletUseCase(WALLET_ID) } returns false

            // Act
            creator.createAndOpen(source = SOURCE, beforeOpen = {}, onFailed = onFailed)

            // Assert
            assertThat(sentEvents.last()).isEqualTo(walletCreated(referralId = null, isFirstMobileWallet = false))
        }

    private fun walletCreated(referralId: String?, isFirstMobileWallet: Boolean = true) =
        onboardingAnalyticsEvents.walletCreatedSuccessfully(
            source = SOURCE,
            creationType = WalletCreationType.NewSeed,
            seedPhraseLength = 12,
            passPhraseState = AnalyticsParam.EmptyFull.Empty,
            referralId = referralId,
            isFirstMobileWallet = isFirstMobileWallet,
        )

    private fun hotWallet(): UserWallet.Hot = mockk { every { walletId } returns WALLET_ID }

    private companion object {
        val SOURCE = AnalyticsParam.ScreensSources.CreateWalletIntro
        val WALLET_ID = UserWalletId("011")
    }
}