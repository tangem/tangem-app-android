package com.tangem.feature.wallet.presentation.wallet.domain

import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.domain.settings.models.ShtorkaAutoOpenState
import com.tangem.domain.settings.repositories.SettingsRepository
import com.tangem.feature.wallet.presentation.wallet.analytics.WalletScreenAnalyticsEvent
import com.tangem.features.wallet.WalletFeatureToggles
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours

@OptIn(ExperimentalCoroutinesApi::class)
internal class ShtorkaAutoOpenTriggerTest {

    private val settingsRepository: SettingsRepository = mockk()
    private val walletFeatureToggles: WalletFeatureToggles = mockk()
    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxed = true)

    private val storedState = MutableStateFlow(ShtorkaAutoOpenState(isDisabled = false, lastOpenedAtMillis = null))
    private val isScreenBusy = MutableStateFlow(false)
    private var nowMillis = NOW_MILLIS

    private var createdTrigger: ShtorkaAutoOpenTrigger? = null

    private val TestScope.trigger: ShtorkaAutoOpenTrigger
        get() = createdTrigger ?: ShtorkaAutoOpenTrigger(
            scope = backgroundScope,
            isScreenBusy = isScreenBusy,
            settingsRepository = settingsRepository,
            currentTimeProvider = { nowMillis },
            walletFeatureToggles = walletFeatureToggles,
            analyticsEventHandler = analyticsEventHandler,
        ).also { trigger ->
            createdTrigger = trigger
            trigger.onShtorkaReadyChange(isReady = true)
        }

    @BeforeEach
    fun setUp() {
        clearMocks(settingsRepository, walletFeatureToggles, analyticsEventHandler)
        every { walletFeatureToggles.isShtorkaAutoOpenEnabled } returns true
        every { settingsRepository.getShtorkaAutoOpenState() } returns storedState
        coEvery { settingsRepository.setShtorkaAutoOpenedAt(any()) } answers {
            storedState.update { it.copy(lastOpenedAtMillis = firstArg()) }
        }
        coEvery { settingsRepository.disableShtorkaAutoOpen() } answers {
            storedState.update { it.copy(isDisabled = true) }
        }
        storedState.value = ShtorkaAutoOpenState(isDisabled = false, lastOpenedAtMillis = null)
        isScreenBusy.value = false
        createdTrigger = null
        nowMillis = NOW_MILLIS
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class IsOpenRequested {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN stored state WHEN screen stays free THEN open requested only when due`(model: DueModel) = runTest {
            // Arrange
            storedState.value = model.state

            // Act
            val requestTimes = collectRequestTimes()
            advanceTimeBy(OPEN_DELAY_MILLIS * 3)

            // Assert
            assertThat(requestTimes).isEqualTo(model.expectedRequestTimes)
        }

        private fun provideTestModels() = listOf(
            DueModel(
                state = ShtorkaAutoOpenState(isDisabled = false, lastOpenedAtMillis = null),
                expectedRequestTimes = listOf(OPEN_DELAY_MILLIS),
            ),
            DueModel(
                state = ShtorkaAutoOpenState(isDisabled = true, lastOpenedAtMillis = null),
                expectedRequestTimes = emptyList(),
            ),
            DueModel(
                state = ShtorkaAutoOpenState(
                    isDisabled = false,
                    lastOpenedAtMillis = NOW_MILLIS - 7.days.inWholeMilliseconds,
                ),
                expectedRequestTimes = emptyList(),
            ),
            DueModel(
                state = ShtorkaAutoOpenState(
                    isDisabled = false,
                    lastOpenedAtMillis = NOW_MILLIS - 7.days.inWholeMilliseconds - 1,
                ),
                expectedRequestTimes = listOf(OPEN_DELAY_MILLIS),
            ),
            DueModel(
                state = ShtorkaAutoOpenState(
                    isDisabled = false,
                    lastOpenedAtMillis = NOW_MILLIS - 7.days.inWholeMilliseconds + 1.hours.inWholeMilliseconds,
                ),
                expectedRequestTimes = emptyList(),
            ),
            DueModel(
                state = ShtorkaAutoOpenState(
                    isDisabled = true,
                    lastOpenedAtMillis = NOW_MILLIS - 30.days.inWholeMilliseconds,
                ),
                expectedRequestTimes = emptyList(),
            ),
            DueModel(
                state = ShtorkaAutoOpenState(
                    isDisabled = false,
                    lastOpenedAtMillis = NOW_MILLIS + 1.days.inWholeMilliseconds,
                ),
                expectedRequestTimes = listOf(OPEN_DELAY_MILLIS),
            ),
            DueModel(
                state = ShtorkaAutoOpenState(
                    isDisabled = false,
                    lastOpenedAtMillis = NOW_MILLIS + 8.days.inWholeMilliseconds,
                ),
                expectedRequestTimes = listOf(OPEN_DELAY_MILLIS),
            ),
        )

        @Test
        fun `GIVEN screen busy WHEN it frees up THEN open requested after the delay from that moment`() = runTest {
            // Arrange
            isScreenBusy.value = true
            val requestTimes = collectRequestTimes()
            advanceTimeBy(OPEN_DELAY_MILLIS * 2)

            // Act
            isScreenBusy.value = false
            advanceTimeBy(OPEN_DELAY_MILLIS + 1)

            // Assert
            assertThat(requestTimes).containsExactly(OPEN_DELAY_MILLIS * 3)
        }

        @Test
        fun `GIVEN countdown running WHEN screen gets busy THEN countdown restarts once free again`() = runTest {
            // Arrange
            val requestTimes = collectRequestTimes()
            advanceTimeBy(OPEN_DELAY_MILLIS / 2)

            // Act
            isScreenBusy.value = true
            runCurrent()
            isScreenBusy.value = false
            advanceTimeBy(OPEN_DELAY_MILLIS + 1)

            // Assert
            assertThat(requestTimes).containsExactly(OPEN_DELAY_MILLIS / 2 + OPEN_DELAY_MILLIS)
        }

        @Test
        fun `GIVEN open requested WHEN auto opened THEN request drops and does not come back on return`() = runTest {
            // Arrange
            val requested = collectRequests()
            advanceTimeBy(OPEN_DELAY_MILLIS + 1)

            // Act
            trigger.onShtorkaAutoOpened()
            runCurrent()
            isScreenBusy.value = true
            runCurrent()
            isScreenBusy.value = false
            advanceTimeBy(OPEN_DELAY_MILLIS * 3)

            // Assert
            assertThat(requested).containsExactly(false, true, false).inOrder()
        }

        @Test
        fun `GIVEN auto opened a week ago WHEN screen returns to the foreground THEN open requested again`() =
            runTest {
                // Arrange
                val requestTimes = collectRequestTimes()
                advanceTimeBy(OPEN_DELAY_MILLIS + 1)
                trigger.onShtorkaAutoOpened()
                runCurrent()
                isScreenBusy.value = true
                runCurrent()

                // Act
                nowMillis += 7.days.inWholeMilliseconds + 1
                isScreenBusy.value = false
                advanceTimeBy(OPEN_DELAY_MILLIS + 1)

                // Assert
                assertThat(requestTimes).hasSize(2)
            }

        @Test
        fun `GIVEN countdown running WHEN user touches the screen THEN countdown restarts after the touch ends`() =
            runTest {
                // Arrange
                val requestTimes = collectRequestTimes()
                advanceTimeBy(OPEN_DELAY_MILLIS / 2)

                // Act
                trigger.onScreenTouchChange(isTouching = true)
                advanceTimeBy(OPEN_DELAY_MILLIS * 2)
                trigger.onScreenTouchChange(isTouching = false)
                advanceTimeBy(OPEN_DELAY_MILLIS + 1)

                // Assert
                assertThat(requestTimes).containsExactly(OPEN_DELAY_MILLIS / 2 + OPEN_DELAY_MILLIS * 3)
            }

        @Test
        fun `GIVEN open requested WHEN user touches the screen THEN request stays`() = runTest {
            // Arrange
            val requested = collectRequests()
            advanceTimeBy(OPEN_DELAY_MILLIS + 1)

            // Act
            trigger.onScreenTouchChange(isTouching = true)
            advanceTimeBy(OPEN_DELAY_MILLIS)

            // Assert
            assertThat(requested).containsExactly(false, true).inOrder()
        }

        @Test
        fun `GIVEN shtorka not ready WHEN it becomes ready THEN open requested after the delay`() = runTest {
            // Arrange
            trigger.onShtorkaReadyChange(isReady = false)
            val requestTimes = collectRequestTimes()
            advanceTimeBy(OPEN_DELAY_MILLIS * 2)

            // Act
            trigger.onShtorkaReadyChange(isReady = true)
            advanceTimeBy(OPEN_DELAY_MILLIS + 1)

            // Assert
            assertThat(requestTimes).containsExactly(OPEN_DELAY_MILLIS * 3)
        }

        @Test
        fun `GIVEN screen covered WHEN the cover goes away THEN open requested after the delay`() = runTest {
            // Arrange
            trigger.onScreenCoveredChange(isCovered = true)
            val requestTimes = collectRequestTimes()
            advanceTimeBy(OPEN_DELAY_MILLIS * 2)

            // Act
            trigger.onScreenCoveredChange(isCovered = false)
            advanceTimeBy(OPEN_DELAY_MILLIS + 1)

            // Assert
            assertThat(requestTimes).containsExactly(OPEN_DELAY_MILLIS * 3)
        }

        @Test
        fun `GIVEN countdown running WHEN user engaged THEN open never requested`() = runTest {
            // Arrange
            val requestTimes = collectRequestTimes()
            advanceTimeBy(OPEN_DELAY_MILLIS / 2)

            // Act
            trigger.onShtorkaUsed()
            runCurrent()
            advanceTimeBy(OPEN_DELAY_MILLIS * 3)

            // Assert
            assertThat(requestTimes).isEmpty()
        }

        @Test
        fun `GIVEN toggle off WHEN screen stays free THEN open never requested`() = runTest {
            // Arrange
            every { walletFeatureToggles.isShtorkaAutoOpenEnabled } returns false

            // Act
            val requestTimes = collectRequestTimes()
            advanceTimeBy(OPEN_DELAY_MILLIS * 3)

            // Assert
            assertThat(requestTimes).isEmpty()
        }
    }

    @Nested
    inner class OnShtorkaAutoOpened {

        @Test
        fun `GIVEN auto opened WHEN reported THEN time stored and analytics sent`() = runTest {
            // Act
            trigger.onShtorkaAutoOpened()
            runCurrent()

            // Assert
            coVerify(exactly = 1) { settingsRepository.setShtorkaAutoOpenedAt(NOW_MILLIS) }
            verify(exactly = 1) { analyticsEventHandler.send(WalletScreenAnalyticsEvent.MarketsScreenAutoOpen()) }
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class OnShtorkaUserRaised {

        @Test
        fun `GIVEN user raised the shtorka WHEN reported THEN time stored without analytics`() = runTest {
            // Act
            trigger.onShtorkaUserRaised()
            runCurrent()

            // Assert
            coVerify(exactly = 1) { settingsRepository.setShtorkaAutoOpenedAt(NOW_MILLIS) }
            coVerify(exactly = 0) { settingsRepository.disableShtorkaAutoOpen() }
            verify(exactly = 0) { analyticsEventHandler.send(any()) }
        }

        @Test
        fun `GIVEN auto open disabled WHEN user raised the shtorka THEN nothing stored`() = runTest {
            // Arrange
            storedState.value = ShtorkaAutoOpenState(isDisabled = true, lastOpenedAtMillis = null)

            // Act
            trigger.onShtorkaUserRaised()
            runCurrent()

            // Assert
            coVerify(exactly = 0) { settingsRepository.setShtorkaAutoOpenedAt(any()) }
        }

        @Test
        fun `GIVEN toggle off WHEN user raised the shtorka THEN nothing stored`() = runTest {
            // Arrange
            every { walletFeatureToggles.isShtorkaAutoOpenEnabled } returns false

            // Act
            trigger.onShtorkaUserRaised()
            runCurrent()

            // Assert
            coVerify(exactly = 0) { settingsRepository.setShtorkaAutoOpenedAt(any()) }
        }
    }

    @Nested
    inner class OnShtorkaUsed {

        @Test
        fun `GIVEN user engaged WHEN reported THEN auto open disabled without analytics`() = runTest {
            // Act
            trigger.onShtorkaUsed()
            runCurrent()

            // Assert
            coVerify(exactly = 1) { settingsRepository.disableShtorkaAutoOpen() }
            verify(exactly = 0) { analyticsEventHandler.send(any()) }
        }

        @Test
        fun `GIVEN auto open already disabled WHEN user engaged THEN nothing stored`() = runTest {
            // Arrange
            storedState.value = ShtorkaAutoOpenState(isDisabled = true, lastOpenedAtMillis = null)

            // Act
            trigger.onShtorkaUsed()
            runCurrent()

            // Assert
            coVerify(exactly = 0) { settingsRepository.disableShtorkaAutoOpen() }
        }

        @Test
        fun `GIVEN toggle off WHEN user engaged THEN nothing stored`() = runTest {
            // Arrange
            every { walletFeatureToggles.isShtorkaAutoOpenEnabled } returns false

            // Act
            trigger.onShtorkaUsed()
            runCurrent()

            // Assert
            coVerify(exactly = 0) { settingsRepository.disableShtorkaAutoOpen() }
        }
    }

    data class DueModel(val state: ShtorkaAutoOpenState, val expectedRequestTimes: List<Long>)

    private fun TestScope.collectRequestTimes(): List<Long> {
        val requestTimes = mutableListOf<Long>()
        backgroundScope.launch {
            trigger.isShtorkaAutoOpenRequested
                .collect { isRequested -> if (isRequested) requestTimes += testScheduler.currentTime }
        }
        runCurrent()
        return requestTimes
    }

    private fun TestScope.collectRequests(): List<Boolean> {
        val requests = mutableListOf<Boolean>()
        backgroundScope.launch { trigger.isShtorkaAutoOpenRequested.collect(requests::add) }
        runCurrent()
        return requests
    }

    private companion object {
        const val NOW_MILLIS = 1_700_000_000_000L
        const val OPEN_DELAY_MILLIS = 2_000L
    }
}