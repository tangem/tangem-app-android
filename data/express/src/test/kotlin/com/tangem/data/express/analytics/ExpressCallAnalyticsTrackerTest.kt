package com.tangem.data.express.analytics

import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.configtoggle.FeatureToggles
import com.tangem.core.configtoggle.feature.FeatureTogglesManager
import com.tangem.core.remote.response.ApiResponse
import com.tangem.core.remote.response.ApiResponseError
import com.tangem.data.express.analytics.ExpressCallAnalyticsTracker.Endpoint
import com.tangem.data.express.analytics.ExpressCallAnalyticsTracker.ExpressCall
import com.tangem.data.express.analytics.ExpressCallAnalyticsTracker.Flow
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class ExpressCallAnalyticsTrackerTest {

    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxed = true)
    private val featureTogglesManager: FeatureTogglesManager = mockk()
    private var nowMillis = 0L

    // Holds the sampling window, so it is recreated per test
    private lateinit var tracker: ExpressCallAnalyticsTracker

    @BeforeEach
    fun setUp() {
        clearMocks(analyticsEventHandler, featureTogglesManager)
        every {
            featureTogglesManager.isFeatureEnabled(FeatureToggles.AND_20016_SWAP_MAX_FEE_COVERAGE_ENABLED)
        } returns true
        every {
            featureTogglesManager.isFeatureEnabled(FeatureToggles.AND_16208_SEND_WITH_SWAP_FEE_FOR_SENT_AMOUNT_ENABLED)
        } returns true
        nowMillis = 0L
        tracker = ExpressCallAnalyticsTracker(
            analyticsEventHandler = analyticsEventHandler,
            featureTogglesManager = featureTogglesManager,
            elapsedMillis = { nowMillis },
        )
    }

    @Test
    fun `GIVEN first quote call WHEN tracked THEN Express Call is sent with the call and its duration`() = runTest {
        // Arrange
        val response = ApiResponse.Success(data = "quote")
        val call = quoteCall(providerId = "changelly")

        // Act
        val actual = tracker.track(call) {
            nowMillis = 420L
            response
        }

        // Assert
        assertThat(actual).isEqualTo(response)
        val expected = ExpressCallEvent(call = call, result = "OK", durationMillis = 420L)
        verify(exactly = 1) { analyticsEventHandler.send(expected) }
    }

    @Test
    fun `GIVEN express call event WHEN built THEN id and params follow the spec`() {
        // Act
        val event = ExpressCallEvent(
            call = ExpressCall(
                flow = Flow.SEND_WITH_SWAP,
                endpoint = Endpoint.DATA,
                providerId = "1inch",
                fromNetwork = "ethereum",
                toNetwork = "polygon-pos",
            ),
            result = "HTTP_400",
            durationMillis = 1500L,
        )

        // Assert
        assertThat(event.id).isEqualTo("[Swap] Express Call")
        assertThat(event.params).isEqualTo(
            mapOf(
                "Flow" to "Send With Swap",
                "Endpoint" to "Data",
                "Provider" to "1inch",
                "From Network" to "ethereum",
                "To Network" to "polygon-pos",
                "Result" to "HTTP_400",
                "Duration" to "1500",
            ),
        )
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN failed call WHEN tracked THEN Result names the error type`(model: ResultModel) = runTest {
        // Arrange
        val event = slot<ExpressCallEvent>()
        every { analyticsEventHandler.send(capture(event)) } returns Unit

        // Act
        tracker.track(quoteCall(providerId = "changelly")) { ApiResponse.Error(model.cause) as ApiResponse<String> }

        // Assert
        assertThat(event.captured.params["Result"]).isEqualTo(model.expected)
    }

    @Test
    fun `GIVEN toggle off WHEN call tracked THEN nothing is sent and the response is returned`() = runTest {
        // Arrange
        every { featureTogglesManager.isFeatureEnabled(any()) } returns false

        // Act
        val actual = tracker.track(quoteCall(providerId = "changelly")) { ApiResponse.Success(data = "quote") }

        // Assert
        assertThat(actual).isEqualTo(ApiResponse.Success(data = "quote"))
        verify(exactly = 0) { analyticsEventHandler.send(any()) }
    }

    @ParameterizedTest
    @EnumSource(Flow::class)
    fun `GIVEN only the other flow's toggle on WHEN call tracked THEN nothing is sent`(flow: Flow) = runTest {
        // Arrange
        every { featureTogglesManager.isFeatureEnabled(any()) } returns true
        every { featureTogglesManager.isFeatureEnabled(flow.expectedToggle()) } returns false

        // Act
        tracker.track(quoteCall(providerId = "changelly").copy(flow = flow)) { ApiResponse.Success(data = "quote") }

        // Assert
        verify(exactly = 0) { analyticsEventHandler.send(any()) }
    }

    @ParameterizedTest
    @EnumSource(Flow::class)
    fun `GIVEN only the flow's own toggle on WHEN call tracked THEN it is sent`(flow: Flow) = runTest {
        // Arrange
        every { featureTogglesManager.isFeatureEnabled(any()) } returns false
        every { featureTogglesManager.isFeatureEnabled(flow.expectedToggle()) } returns true

        // Act
        tracker.track(quoteCall(providerId = "changelly").copy(flow = flow)) { ApiResponse.Success(data = "quote") }

        // Assert
        verify(exactly = 1) { analyticsEventHandler.send(any()) }
    }

    @Test
    fun `GIVEN call sent WHEN same provider and endpoint called within 60 s THEN only the first is sent`() = runTest {
        // Arrange
        tracker.track(quoteCall(providerId = "changelly")) { ApiResponse.Success(data = "first") }
        nowMillis = 59_999L

        // Act
        val actual = tracker.track(quoteCall(providerId = "changelly")) { ApiResponse.Success(data = "second") }

        // Assert
        assertThat(actual).isEqualTo(ApiResponse.Success(data = "second"))
        verify(exactly = 1) { analyticsEventHandler.send(any()) }
    }

    @Test
    fun `GIVEN sampled call cancelled WHEN same call made within 60 s THEN it is sampled and sent`() = runTest {
        // Arrange
        val call = quoteCall(providerId = "changelly")
        runCatching { tracker.track<String>(call) { throw CancellationException("re-quote") } }
        nowMillis = 1_000L

        // Act
        tracker.track(call) {
            nowMillis = 1_300L
            ApiResponse.Success(data = "quote")
        }

        // Assert
        val expected = ExpressCallEvent(call = call, result = "OK", durationMillis = 300L)
        verify(exactly = 1) { analyticsEventHandler.send(expected) }
    }

    @Test
    fun `GIVEN call sent WHEN same provider and endpoint called after 60 s THEN it is sent again`() = runTest {
        // Arrange
        tracker.track(quoteCall(providerId = "changelly")) { ApiResponse.Success(data = "first") }
        nowMillis = 60_000L

        // Act
        tracker.track(quoteCall(providerId = "changelly")) { ApiResponse.Success(data = "second") }

        // Assert
        verify(exactly = 2) { analyticsEventHandler.send(any()) }
    }

    @Test
    fun `GIVEN quote sent WHEN data or another provider called within 60 s THEN each is sent`() = runTest {
        // Arrange
        tracker.track(quoteCall(providerId = "changelly")) { ApiResponse.Success(data = "quote") }

        // Act
        tracker.track(quoteCall(providerId = "changelly").copy(endpoint = Endpoint.DATA)) {
            ApiResponse.Success(data = "data")
        }
        tracker.track(quoteCall(providerId = "1inch")) { ApiResponse.Success(data = "quote") }

        // Assert
        verify(exactly = 3) { analyticsEventHandler.send(any()) }
    }

    @Test
    fun `GIVEN Swap call sent WHEN Send With Swap calls the same provider within 60 s THEN it is sent with its flow`() =
        runTest {
            // Arrange
            val event = slot<ExpressCallEvent>()
            tracker.track(quoteCall(providerId = "changelly")) { ApiResponse.Success(data = "swap") }
            every { analyticsEventHandler.send(capture(event)) } returns Unit

            // Act
            tracker.track(quoteCall(providerId = "changelly").copy(flow = Flow.SEND_WITH_SWAP)) {
                ApiResponse.Success(data = "send with swap")
            }

            // Assert
            assertThat(event.captured.params["Flow"]).isEqualTo("Send With Swap")
        }

    private fun Flow.expectedToggle(): FeatureToggles = when (this) {
        Flow.SWAP -> FeatureToggles.AND_20016_SWAP_MAX_FEE_COVERAGE_ENABLED
        Flow.SEND_WITH_SWAP -> FeatureToggles.AND_16208_SEND_WITH_SWAP_FEE_FOR_SENT_AMOUNT_ENABLED
    }

    private fun quoteCall(providerId: String) = ExpressCall(
        flow = Flow.SWAP,
        endpoint = Endpoint.QUOTE,
        providerId = providerId,
        fromNetwork = "polygon-pos",
        toNetwork = "bitcoin",
    )

    private fun provideTestModels() = listOf(
        ResultModel(cause = ApiResponseError.TimeoutException(), expected = "Timeout"),
        ResultModel(cause = ApiResponseError.NetworkException(), expected = "Network"),
        ResultModel(
            cause = ApiResponseError.HttpException(
                code = ApiResponseError.HttpException.Code.BAD_REQUEST,
                message = null,
                errorBody = null,
            ),
            expected = "HTTP_400",
        ),
        ResultModel(cause = ApiResponseError.UnknownException(IllegalStateException()), expected = "Unknown"),
    )

    data class ResultModel(val cause: ApiResponseError, val expected: String) {
        override fun toString() = expected
    }
}