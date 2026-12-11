package com.tangem.tap.common.pushes

import android.os.Bundle
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.tap.common.analytics.events.Push
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.confirmVerified
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class PushOpenedAnalyticsSenderTest {

    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxUnitFun = true)

    private val sender = PushOpenedAnalyticsSender(analyticsEventHandler)

    @BeforeEach
    fun resetMocks() {
        clearMocks(analyticsEventHandler)
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN intent extras WHEN sendIfOpenedByPush THEN event is sent only for a push no handler reports`(
        model: SendModel,
    ) {
        // Act
        sender.sendIfOpenedByPush(model.extras)

        // Assert
        verify(exactly = if (model.isSent) 1 else 0) { analyticsEventHandler.send(Push.PushNotificationOpened()) }
        confirmVerified(analyticsEventHandler)
    }

    private fun provideTestModels() = listOf(
        SendModel(
            case = "transaction push",
            extras = createExtras(
                isFromPush = true,
                payload = mapOf("type" to "token", "network_id" to "ethereum", "token_id" to "0x123"),
            ),
            isSent = true,
        ),
        SendModel(
            case = "push without data",
            extras = createExtras(isFromPush = true),
            isSent = true,
        ),
        SendModel(
            case = "tangem pay push its handler does not report",
            extras = createExtras(
                isFromPush = true,
                payload = mapOf("type" to "card_ready", "customer_wallet_id" to "wallet123"),
            ),
            isSent = true,
        ),
        SendModel(
            case = "tangem pay kyc push reported by its handler",
            extras = createExtras(
                isFromPush = true,
                payload = mapOf("type" to "kyc_additional_info", "customer_wallet_id" to "wallet123"),
            ),
            isSent = false,
        ),
        SendModel(
            case = "extras of a launch not from a push",
            extras = createExtras(isFromPush = false, payload = mapOf("type" to "token")),
            isSent = false,
        ),
        SendModel(case = "no extras", extras = null, isSent = false),
    )

    private fun createExtras(isFromPush: Boolean, payload: Map<String, String> = emptyMap()): Bundle {
        val keys = if (isFromPush) payload.keys + PUSH_MARKER_KEY else payload.keys

        return mockk {
            every { containsKey(any()) } answers { firstArg<String>() in keys }
            every { keySet() } returns keys
            every { getString(any()) } answers { payload[firstArg<String>()] }
        }
    }

    internal data class SendModel(
        val case: String,
        val extras: Bundle?,
        val isSent: Boolean,
    ) {
        override fun toString(): String = "$case -> $isSent"
    }

    private companion object {
        const val PUSH_MARKER_KEY = "google.sent_time"
    }
}