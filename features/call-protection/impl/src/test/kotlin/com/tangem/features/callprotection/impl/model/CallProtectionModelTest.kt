package com.tangem.features.callprotection.impl.model

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.navigation.Router
import com.tangem.domain.feedback.GetWalletMetaInfoUseCase
import com.tangem.domain.feedback.models.WalletMetaInfo
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.wallets.models.errors.GetUserWalletError
import com.tangem.domain.wallets.usecase.GetSelectedWalletSyncUseCase
import com.tangem.feature.usedesk.api.UsedeskFeatureEntry
import com.tangem.features.callprotection.impl.CallProtectionFeatureToggles
import com.tangem.features.callprotection.impl.analytics.CallProtectionAnalyticsEvent
import com.tangem.features.callprotection.impl.detector.ActiveCallDetector
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

internal class CallProtectionModelTest {

    private val activeCallDetector: ActiveCallDetector = mockk()
    private val featureToggles: CallProtectionFeatureToggles = mockk()
    private val getSelectedWalletSyncUseCase: GetSelectedWalletSyncUseCase = mockk()
    private val getWalletMetaInfoUseCase: GetWalletMetaInfoUseCase = mockk()
    private val router: Router = mockk(relaxed = true)
    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxed = true)

    private val isCallActive = MutableStateFlow(false)
    private val userWalletId = UserWalletId("0011")
    private val userWallet: UserWallet = mockk { every { walletId } returns userWalletId }
    private val walletMetaInfo: WalletMetaInfo = mockk {
        every { userWalletId } returns this@CallProtectionModelTest.userWalletId
    }

    @BeforeEach
    fun resetMocks() {
        clearMocks(
            activeCallDetector,
            featureToggles,
            getSelectedWalletSyncUseCase,
            getWalletMetaInfoUseCase,
            router,
            analyticsEventHandler,
        )
        isCallActive.value = false
        every { activeCallDetector.isCallActive } returns isCallActive
        every { featureToggles.isCallProtectionEnabled } returns true
        every { getSelectedWalletSyncUseCase() } returns userWallet.right()
        coEvery { getWalletMetaInfoUseCase(userWalletId) } returns walletMetaInfo.right()
    }

    @Test
    fun `GIVEN toggle disabled WHEN call is active THEN banner hidden`() = runTest {
        // Arrange
        every { featureToggles.isCallProtectionEnabled } returns false
        isCallActive.value = true

        // Act
        val model = createSubscribedModel()

        // Assert
        assertThat(model.state.value.isBannerVisible).isFalse()
        model.onDestroy()
    }

    @Test
    fun `GIVEN toggle enabled WHEN call starts and ends THEN banner follows the call`() = runTest {
        // Arrange
        val model = createSubscribedModel()

        // Act
        isCallActive.value = true
        advanceUntilIdle()
        val visibleDuringCall = model.state.value.isBannerVisible
        isCallActive.value = false
        advanceUntilIdle()

        // Assert
        assertThat(visibleDuringCall).isTrue()
        assertThat(model.state.value.isBannerVisible).isFalse()
        model.onDestroy()
    }

    @Test
    fun `GIVEN selected wallet WHEN banner clicked THEN warning shown with contact support`() = runTest {
        // Arrange
        val model = createSubscribedModel()

        // Act
        model.state.value.onBannerClick()
        advanceUntilIdle()

        // Assert
        assertThat(model.state.value.isWarningShown).isTrue()
        assertThat(model.state.value.isContactSupportAvailable).isTrue()
        model.onDestroy()
    }

    @Test
    fun `GIVEN no selected wallet WHEN banner clicked THEN warning shown without contact support`() = runTest {
        // Arrange
        every { getSelectedWalletSyncUseCase() } returns GetUserWalletError.UserWalletNotFound.left()
        val model = createSubscribedModel()

        // Act
        model.state.value.onBannerClick()
        advanceUntilIdle()

        // Assert
        assertThat(model.state.value.isWarningShown).isTrue()
        assertThat(model.state.value.isContactSupportAvailable).isFalse()
        model.onDestroy()
    }

    @Test
    fun `GIVEN warning shown WHEN contact support clicked THEN warning hidden and support chat opened`() = runTest {
        // Arrange
        val model = createSubscribedModel()
        model.state.value.onBannerClick()
        advanceUntilIdle()
        val expectedRoute = UsedeskFeatureEntry(walletMetaInfo = walletMetaInfo)

        // Act
        model.state.value.onContactSupportClick()
        advanceUntilIdle()

        // Assert
        assertThat(model.state.value.isWarningShown).isFalse()
        verify(exactly = 1) { router.push(expectedRoute, any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN warning shown WHEN dismissed THEN warning hidden and support chat not opened`() = runTest {
        // Arrange
        val model = createSubscribedModel()
        model.state.value.onBannerClick()
        advanceUntilIdle()

        // Act
        model.state.value.onWarningDismiss()
        advanceUntilIdle()

        // Assert
        assertThat(model.state.value.isWarningShown).isFalse()
        verify(exactly = 0) { router.push(any(), any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN warning shown during call WHEN call ends THEN warning hidden`() = runTest {
        // Arrange
        isCallActive.value = true
        val model = createSubscribedModel()
        model.state.value.onBannerClick()
        advanceUntilIdle()

        // Act
        isCallActive.value = false
        advanceUntilIdle()

        // Assert
        assertThat(model.state.value.isWarningShown).isFalse()
        model.onDestroy()
    }

    @Test
    fun `GIVEN warning closed by call end WHEN next call starts THEN warning stays hidden`() = runTest {
        // Arrange
        isCallActive.value = true
        val model = createSubscribedModel()
        model.state.value.onBannerClick()
        advanceUntilIdle()
        isCallActive.value = false
        advanceUntilIdle()

        // Act
        isCallActive.value = true
        advanceUntilIdle()

        // Assert
        assertThat(model.state.value.isWarningShown).isFalse()
        model.onDestroy()
    }

    @Test
    fun `GIVEN toggle disabled WHEN call is active THEN banner shown event not sent`() = runTest {
        // Arrange
        every { featureToggles.isCallProtectionEnabled } returns false
        isCallActive.value = true

        // Act
        val model = createSubscribedModel()

        // Assert
        verify(exactly = 0) { analyticsEventHandler.send(any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN toggle enabled WHEN call starts twice THEN banner shown event sent per appearance`() = runTest {
        // Arrange
        val model = createSubscribedModel()

        // Act
        isCallActive.value = true
        advanceUntilIdle()
        isCallActive.value = false
        advanceUntilIdle()
        isCallActive.value = true
        advanceUntilIdle()

        // Assert
        verify(exactly = 2) { analyticsEventHandler.send(CallProtectionAnalyticsEvent.BannerShown()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN banner visible WHEN banner clicked THEN description shown event sent`() = runTest {
        // Arrange
        val model = createSubscribedModel()

        // Act
        model.state.value.onBannerClick()
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { analyticsEventHandler.send(CallProtectionAnalyticsEvent.DescriptionShown()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN warning shown WHEN got it clicked THEN warning hidden and got it event sent`() = runTest {
        // Arrange
        val model = createSubscribedModel()
        model.state.value.onBannerClick()
        advanceUntilIdle()

        // Act
        model.state.value.onGotItClick()
        advanceUntilIdle()

        // Assert
        assertThat(model.state.value.isWarningShown).isFalse()
        verify(exactly = 1) { analyticsEventHandler.send(CallProtectionAnalyticsEvent.GotItClicked()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN warning shown WHEN contact support clicked THEN support event sent`() = runTest {
        // Arrange
        val model = createSubscribedModel()
        model.state.value.onBannerClick()
        advanceUntilIdle()

        // Act
        model.state.value.onContactSupportClick()
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { analyticsEventHandler.send(CallProtectionAnalyticsEvent.SupportClicked()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN warning shown WHEN dismissed by close or swipe THEN no button event sent`() = runTest {
        // Arrange
        val model = createSubscribedModel()
        model.state.value.onBannerClick()
        advanceUntilIdle()

        // Act
        model.state.value.onWarningDismiss()
        advanceUntilIdle()

        // Assert
        verify(exactly = 0) { analyticsEventHandler.send(CallProtectionAnalyticsEvent.GotItClicked()) }
        verify(exactly = 0) { analyticsEventHandler.send(CallProtectionAnalyticsEvent.SupportClicked()) }
        model.onDestroy()
    }

    private fun TestScope.createSubscribedModel(): CallProtectionModel {
        val model = CallProtectionModel(
            dispatchers = createTestingCoroutineDispatcherProvider(),
            activeCallDetector = activeCallDetector,
            featureToggles = featureToggles,
            getSelectedWalletSyncUseCase = getSelectedWalletSyncUseCase,
            getWalletMetaInfoUseCase = getWalletMetaInfoUseCase,
            router = router,
            analyticsEventHandler = analyticsEventHandler,
        )
        backgroundScope.launch { model.state.collect {} }
        advanceUntilIdle()
        return model
    }
}