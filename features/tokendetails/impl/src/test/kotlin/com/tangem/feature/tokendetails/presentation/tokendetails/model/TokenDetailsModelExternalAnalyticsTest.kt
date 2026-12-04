package com.tangem.feature.tokendetails.presentation.tokendetails.model

import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.domain.models.StatusSource
import com.tangem.domain.tokens.model.ScenarioUnavailabilityReason
import com.tangem.features.jointaccount.analytics.ExternalJointAccountAnalyticsEvents.FakedoorAction
import com.tangem.features.jointaccount.analytics.ExternalJointAccountAnalyticsEvents.FakedoorSource
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@OptIn(ExperimentalCoroutinesApi::class)
internal class TokenDetailsModelExternalAnalyticsTest : TokenDetailsModelTestBase() {

    @BeforeEach
    fun stubExternalEvents() {
        clearMocks(analyticsEventHandler, manageFundsAnalyticsEvents, jointAccountAnalyticsEvents)
        every { manageFundsAnalyticsEvents.transferScreenOpened(any()) } returns TRANSFER_SCREEN_OPENED
        every { jointAccountAnalyticsEvents.fakedoorPopupDisplayed(any(), any(), any()) } returns FAKEDOOR_EVENT
    }

    @Nested
    inner class TransferClick {

        @Test
        fun `GIVEN positive balance WHEN transfer clicked THEN transfer screen opened from Token is sent`() = runTest {
            // Arrange
            val model = createModel(testScope = this)
            emitStatus(createLoadedStatus(networkSource = StatusSource.ACTUAL))
            advanceUntilIdle()

            // Act
            model.onTransferClick()
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) {
                manageFundsAnalyticsEvents.transferScreenOpened(source = AnalyticsParam.ScreensSources.Token)
            }
            verify(exactly = 1) { analyticsEventHandler.send(TRANSFER_SCREEN_OPENED) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN no balance yet WHEN transfer clicked THEN transfer screen opened is not sent`() = runTest {
            // Arrange
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.onTransferClick()
            advanceUntilIdle()

            // Assert
            verify(exactly = 0) { manageFundsAnalyticsEvents.transferScreenOpened(any()) }
            model.onDestroy()
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class JointAccountFakedoor {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN joint account reason WHEN action clicked THEN fakedoor for the action is sent`(
            model: FakedoorModel,
        ) = runTest {
            // Arrange
            val tokenDetailsModel = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.click(tokenDetailsModel, ScenarioUnavailabilityReason.JointAccount)

            // Assert
            verify(exactly = 1) {
                jointAccountAnalyticsEvents.fakedoorPopupDisplayed(
                    source = FakedoorSource.Transfer,
                    action = model.action,
                    currency = ethereum,
                )
            }
            verify(exactly = 1) { analyticsEventHandler.send(FAKEDOOR_EVENT) }
            tokenDetailsModel.onDestroy()
        }

        @Test
        fun `GIVEN another unavailability reason WHEN sell clicked THEN no fakedoor is sent`() = runTest {
            // Arrange
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.onSellClick(ScenarioUnavailabilityReason.NotSupportedBySellService(cryptoCurrencyName = "ETH"))

            // Assert
            verify(exactly = 0) { jointAccountAnalyticsEvents.fakedoorPopupDisplayed(any(), any(), any()) }
            model.onDestroy()
        }

        private fun provideTestModels() = listOf(
            FakedoorModel(action = FakedoorAction.Sell) { model, reason -> model.onSellClick(reason) },
            FakedoorModel(action = FakedoorAction.Swap) { model, reason -> model.onSwapClick(reason) },
            FakedoorModel(action = FakedoorAction.SwapAndSend) { model, reason -> model.onSwapAndSendClick(reason) },
        )
    }

    internal data class FakedoorModel(
        val action: FakedoorAction,
        val click: (TokenDetailsModel, ScenarioUnavailabilityReason) -> Unit,
    ) {
        override fun toString(): String = action.name
    }

    private companion object {
        val TRANSFER_SCREEN_OPENED = AnalyticsEvent(category = "Transfer", event = "Method Screen Opened")
        val FAKEDOOR_EVENT = AnalyticsEvent(category = "Joint Account", event = "Fakedoor Popup Displayed")
    }
}