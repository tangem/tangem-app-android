package com.tangem.feature.swap.analytics

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.feature.swap.analytics.SwapEvents.FeeTokenKind
import com.tangem.feature.swap.mcp.createCoin
import com.tangem.feature.swap.mcp.createToken
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import java.math.BigInteger

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class SwapFlowAnalyticsTrackerTest {

    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxed = true)
    private var isEnabled = true
    private var nowMillis = 0L

    private val tracker = SwapFlowAnalyticsTracker(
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
        tracker.onAmountReady(providerType = "DEX", isTokenFee = true, isReduced = true)

        // Assert
        val expected = SwapEvents.AmountReady(
            providerType = "DEX",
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
        val expected = SwapEvents.AmountReady(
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
            sendFee(expressGas = BigInteger("218000"), sentGas = BigInteger("244160"))

            // Assert
            assertThat(actual).isEqualTo(result)
            verify(exactly = 0) { analyticsEventHandler.send(any()) }
        }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN fee load WHEN finished THEN Fee Loaded carries the token kind result and duration`(model: FeeLoadModel) =
        runTest {
            // Act
            val actual = tracker.traceFeeLoad(providerType = "DEX", feeToken = model.feeCurrency.toFeeTokenKind()) {
                nowMillis = 700L
                model.result
            }

            // Assert
            assertThat(actual).isEqualTo(model.result)
            val expected = SwapEvents.FeeLoaded(
                providerType = "DEX",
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
                providerType = "DEX",
                feeToken = FeeTokenKind.AUTO,
                isFallback = { it == "unsupported" },
            ) { result }

            // Assert
            assertThat(actual).isEqualTo(result)
            verify(exactly = 0) { analyticsEventHandler.send(any()) }
        }

    @Test
    fun `GIVEN Express and sent gas WHEN swap sent THEN Fee Sent compares them`() {
        // Act
        sendFee(expressGas = BigInteger("218000"), sentGas = BigInteger("244160"))

        // Assert
        val expected = SwapEvents.FeeSent(
            providerType = "DEX",
            providerId = "1inch",
            network = "polygon-pos",
            feeToken = FeeTokenKind.COIN,
            expressGas = BigInteger("218000"),
            sentGas = BigInteger("244160"),
        )
        verify(exactly = 1) { analyticsEventHandler.send(expected) }
    }

    @ParameterizedTest
    @MethodSource("missingGasModels")
    fun `GIVEN a gas value missing WHEN swap sent THEN nothing is sent`(model: MissingGasModel) {
        // Act
        sendFee(expressGas = model.expressGas, sentGas = model.sentGas)

        // Assert
        verify(exactly = 0) { analyticsEventHandler.send(any()) }
    }

    private fun missingGasModels() = listOf(
        MissingGasModel(name = "no Express gas (CEX)", expressGas = null, sentGas = BigInteger("21000")),
        MissingGasModel(name = "zero Express gas", expressGas = BigInteger.ZERO, sentGas = BigInteger("21000")),
        MissingGasModel(name = "no sent gas limit (non-EVM fee)", expressGas = BigInteger("218000"), sentGas = null),
    )

    data class MissingGasModel(val name: String, val expressGas: BigInteger?, val sentGas: BigInteger?) {
        override fun toString() = name
    }

    private fun sendFee(expressGas: BigInteger?, sentGas: BigInteger?) = tracker.onSwapSent(
        providerType = "DEX",
        providerId = "1inch",
        network = "polygon-pos",
        feeToken = FeeTokenKind.COIN,
        expressGas = expressGas,
        sentGas = sentGas,
    )

    private fun provideTestModels() = listOf(
        FeeLoadModel(feeCurrency = createCoin(), result = 1.right(), expectedFeeToken = FeeTokenKind.COIN),
        FeeLoadModel(feeCurrency = createToken(), result = 1.right(), expectedFeeToken = FeeTokenKind.TOKEN),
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