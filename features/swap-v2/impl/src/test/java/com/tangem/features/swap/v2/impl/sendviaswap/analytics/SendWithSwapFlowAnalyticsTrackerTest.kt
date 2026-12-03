package com.tangem.features.swap.v2.impl.sendviaswap.analytics

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Blockchain
import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.features.swap.v2.impl.sendviaswap.analytics.SendWithSwapAnalyticEvents.FeeTokenKind
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class SendWithSwapFlowAnalyticsTrackerTest {

    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxed = true)
    private val currencyFactory = MockCryptoCurrencyFactory()
    private var isEnabled = true
    private var nowMillis = 0L

    private val tracker = SendWithSwapFlowAnalyticsTracker(
        analyticsEventHandler = analyticsEventHandler,
        isEnabled = { isEnabled },
        elapsedMillis = { nowMillis },
    )

    @BeforeEach
    fun setUp() {
        clearMocks(analyticsEventHandler)
        isEnabled = true
        nowMillis = 0L
        tracker.onDestroy()
    }

    @Test
    fun `GIVEN amount entered and two requotes WHEN amount ready THEN Amount Ready carries them and the duration`() {
        // Arrange
        tracker.onAmountEntered()
        tracker.onRequote()
        tracker.onRequote()
        nowMillis = 2500L

        // Act
        tracker.onAmountReady(providerType = "CEX", isTokenFee = true, isReduced = true)

        // Assert
        val expected = SendWithSwapAnalyticEvents.AmountReady(
            providerType = "CEX",
            feeToken = FeeTokenKind.TOKEN,
            isReduced = true,
            requotes = 2,
            durationMillis = 2500L,
        )
        verify(exactly = 1) { analyticsEventHandler.send(expected) }
    }

    @Test
    fun `GIVEN amount ready sent WHEN the next quote is ready THEN nothing more is sent`() {
        // Arrange
        tracker.onAmountEntered()
        tracker.onAmountReady(providerType = "CEX", isTokenFee = false, isReduced = false)

        // Act
        tracker.onRequote()
        tracker.onAmountReady(providerType = "CEX", isTokenFee = false, isReduced = false)

        // Assert
        verify(exactly = 1) { analyticsEventHandler.send(any()) }
    }

    @Test
    fun `GIVEN requotes for an earlier amount WHEN a new amount gets ready THEN only its own requotes count`() {
        // Arrange
        tracker.onAmountEntered()
        tracker.onRequote()
        nowMillis = 1000L
        tracker.onAmountEntered()
        nowMillis = 1300L

        // Act
        tracker.onAmountReady(providerType = "CEX", isTokenFee = false, isReduced = false)

        // Assert
        val expected = SendWithSwapAnalyticEvents.AmountReady(
            providerType = "CEX",
            feeToken = FeeTokenKind.COIN,
            isReduced = false,
            requotes = 0,
            durationMillis = 300L,
        )
        verify(exactly = 1) { analyticsEventHandler.send(expected) }
    }

    @Test
    fun `GIVEN amount entered WHEN destroyed before ready THEN nothing is sent`() {
        // Arrange
        tracker.onAmountEntered()

        // Act
        tracker.onDestroy()
        tracker.onAmountReady(providerType = "CEX", isTokenFee = false, isReduced = false)

        // Assert
        verify(exactly = 0) { analyticsEventHandler.send(any()) }
    }

    @Test
    fun `GIVEN toggle off WHEN the whole flow runs THEN nothing is sent and the fee load result is returned`() =
        runTest {
            // Arrange
            isEnabled = false
            val result: Either<String, Int> = 1.right()

            // Act
            tracker.onAmountEntered()
            tracker.onAmountReady(providerType = "CEX", isTokenFee = false, isReduced = false)
            val actual = tracker.traceFeeLoad(providerType = "CEX", feeToken = FeeTokenKind.AUTO) { result }

            // Assert
            assertThat(actual).isEqualTo(result)
            verify(exactly = 0) { analyticsEventHandler.send(any()) }
        }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN fee load WHEN finished THEN Fee Loaded carries the token kind result and duration`(model: FeeLoadModel) =
        runTest {
            // Act
            val actual = tracker.traceFeeLoad(providerType = "CEX", feeToken = model.feeCurrency.toFeeTokenKind()) {
                nowMillis = 700L
                model.result
            }

            // Assert
            assertThat(actual).isEqualTo(model.result)
            val expected = SendWithSwapAnalyticEvents.FeeLoaded(
                providerType = "CEX",
                feeToken = model.expectedFeeToken,
                isSuccess = model.result.isRight(),
                durationMillis = 700L,
            )
            verify(exactly = 1) { analyticsEventHandler.send(expected) }
        }

    @Test
    fun `GIVEN fee load handing over to a fallback WHEN finished THEN nothing is sent and the result is returned`() =
        runTest {
            // Arrange
            val result: Either<String, Int> = "unsupported".left()

            // Act
            val actual = tracker.traceFeeLoad(
                providerType = "CEX",
                feeToken = FeeTokenKind.AUTO,
                isFallback = { it == "unsupported" },
            ) { result }

            // Assert
            assertThat(actual).isEqualTo(result)
            verify(exactly = 0) { analyticsEventHandler.send(any()) }
        }

    private fun provideTestModels() = listOf(
        FeeLoadModel(
            feeCurrency = currencyFactory.createCoin(Blockchain.Polygon),
            result = 1.right(),
            expectedFeeToken = FeeTokenKind.COIN,
        ),
        FeeLoadModel(
            feeCurrency = currencyFactory.createToken(Blockchain.Polygon),
            result = 1.right(),
            expectedFeeToken = FeeTokenKind.TOKEN,
        ),
        FeeLoadModel(feeCurrency = null, result = "error".left(), expectedFeeToken = FeeTokenKind.AUTO),
    )

    data class FeeLoadModel(
        val feeCurrency: CryptoCurrency?,
        val result: Either<String, Int>,
        val expectedFeeToken: FeeTokenKind,
    ) {
        override fun toString() = "$expectedFeeToken ${if (result.isRight()) "OK" else "Error"}"
    }
}