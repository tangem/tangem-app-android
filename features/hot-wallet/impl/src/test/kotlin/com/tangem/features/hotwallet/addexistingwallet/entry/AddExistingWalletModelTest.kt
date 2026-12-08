package com.tangem.features.hotwallet.addexistingwallet.entry

import arrow.core.right
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.utils.TrackingContextProxy
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.ui.message.DialogMessage
import com.tangem.domain.hotwallet.SetAccessCodeSkippedUseCase
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.settings.ShouldAskPermissionUseCase
import com.tangem.features.hotwallet.AddExistingWalletComponent
import com.tangem.features.hotwallet.addexistingwallet.entry.routing.AddExistingWalletRoute
import com.tangem.features.hotwallet.restoresync.HotWalletRestoreSyncer
import com.tangem.features.onboarding.v2.analytics.ExternalOnboardingAnalyticsEvents
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import com.tangem.test.core.stubAnalyticsEventsFactory
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import io.mockk.verifyOrder
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

internal class AddExistingWalletModelTest {

    private val router: Router = mockk(relaxUnitFun = true)
    private val shouldAskPermissionUseCase: ShouldAskPermissionUseCase = mockk()
    private val uiMessageSender: UiMessageSender = mockk(relaxUnitFun = true)
    private val trackingContextProxy: TrackingContextProxy = mockk(relaxUnitFun = true)
    private val setAccessCodeSkippedUseCase: SetAccessCodeSkippedUseCase = mockk()
    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxUnitFun = true)
    private val onboardingAnalyticsEvents = stubAnalyticsEventsFactory<ExternalOnboardingAnalyticsEvents>()
    private val hotWalletRestoreSyncer: HotWalletRestoreSyncer = mockk(relaxUnitFun = true)
    private val paramsContainer: ParamsContainer = mockk()

    @BeforeEach
    fun setUp() {
        clearMocks(
            router,
            shouldAskPermissionUseCase,
            uiMessageSender,
            trackingContextProxy,
            setAccessCodeSkippedUseCase,
            analyticsEventHandler,
            hotWalletRestoreSyncer,
            paramsContainer,
        )
        coEvery { shouldAskPermissionUseCase(any()) } returns false
        coEvery { setAccessCodeSkippedUseCase(any(), any()) } returns Unit.right()
    }

    @Test
    fun `GIVEN the start is not reported yet WHEN model created THEN onboarding started sent inside the context`() =
        runTest {
            // Act
            createModel(testScope = this, shouldSendOnboardingStarted = true)

            // Assert
            verifyOrder {
                trackingContextProxy.addHotWalletContext()
                analyticsEventHandler.send(onboardingAnalyticsEvents.onboardingStarted())
            }
        }

    @Test
    fun `GIVEN the start is already reported WHEN model created THEN onboarding started not sent`() = runTest {
        // Act
        createModel(testScope = this, shouldSendOnboardingStarted = false)

        // Assert
        verify(exactly = 0) { analyticsEventHandler.send(onboardingAnalyticsEvents.onboardingStarted()) }
    }

    @Test
    fun `GIVEN access code set WHEN access code updated THEN restore sync gets the code`() = runTest {
        // Arrange
        val model = createModel(testScope = this)

        // Act
        model.accessCodeModelCallbacks.onAccessCodeUpdated(WALLET_ID, ACCESS_CODE)
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) {
            hotWalletRestoreSyncer.onAuthSettled(WALLET_ID, match { it.concatToString() == ACCESS_CODE })
        }
    }

    @Test
    fun `GIVEN access code step WHEN skip confirmed THEN restore sync started without a code`() = runTest {
        // Arrange
        val dialog = slot<DialogMessage>()
        every { uiMessageSender.send(capture(dialog)) } returns Unit
        val model = createModel(testScope = this)
        model.currentRoute.value = AddExistingWalletRoute.SetAccessCode(WALLET_ID)
        model.hotWalletStepperComponentModelCallback.onSkipClick()

        // Act
        dialog.captured.secondAction?.onClick?.invoke()
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { hotWalletRestoreSyncer.onAuthSettled(WALLET_ID, null) }
    }

    private fun createModel(
        testScope: TestScope,
        shouldSendOnboardingStarted: Boolean = false,
    ): AddExistingWalletModel {
        every { paramsContainer.require<AddExistingWalletComponent.Params>() } returns
            AddExistingWalletComponent.Params(shouldSendOnboardingStarted = shouldSendOnboardingStarted)

        return AddExistingWalletModel(
            dispatchers = testScope.createTestingCoroutineDispatcherProvider(),
            paramsContainer = paramsContainer,
            router = router,
            shouldAskPermissionUseCase = shouldAskPermissionUseCase,
            uiMessageSender = uiMessageSender,
            trackingContextProxy = trackingContextProxy,
            setAccessCodeSkippedUseCase = setAccessCodeSkippedUseCase,
            analyticsEventHandler = analyticsEventHandler,
            onboardingAnalyticsEvents = onboardingAnalyticsEvents,
            hotWalletRestoreSyncer = hotWalletRestoreSyncer,
        )
    }

    private companion object {
        val WALLET_ID = UserWalletId("011")
        const val ACCESS_CODE = "1234"
    }
}