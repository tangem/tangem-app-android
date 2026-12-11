package com.tangem.core.analytics.models

import com.google.common.truth.Truth.assertThat
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class BasicAnalyticsEventTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN a support source WHEN Request Support built THEN id and params match the spec`(
        model: RequestSupportModel,
    ) {
        // Act
        val event = model.create()

        // Assert
        assertThat(event.id).isEqualTo("[Basic] Request Support")
        assertThat(event.params).isEqualTo(model.expectedParams)
    }

    private fun provideTestModels() = listOf(
        RequestSupportModel(
            name = "screen source",
            create = { Basic.ButtonSupport(source = AnalyticsParam.ScreensSources.TangemPay) },
            expectedParams = mapOf("Source" to "Tangem Pay"),
        ),
        RequestSupportModel(
            name = "Already Activated screen",
            create = { Basic.ButtonSupport(source = AnalyticsParam.ScreensSources.ExistingWallet) },
            expectedParams = mapOf("Source" to "Existing Wallet"),
        ),
        RequestSupportModel(
            name = "Enter access code screen",
            create = { Basic.ButtonSupport(source = AnalyticsParam.ScreensSources.AccessCode) },
            expectedParams = mapOf("Source" to "Access Code"),
        ),
        RequestSupportModel(
            name = "Forgot access code screens",
            create = { Basic.ButtonSupport(source = AnalyticsParam.ScreensSources.AccessCodeRecovery) },
            expectedParams = mapOf("Source" to "Access Code Recovery"),
        ),
        RequestSupportModel(
            name = "Pay Source ID with destination",
            create = { Basic.ButtonSupport(sourceId = "kyc_rejected_popup", destination = "desk") },
            expectedParams = mapOf("Source" to "kyc_rejected_popup", "Destination" to "desk"),
        ),
    )

    internal data class RequestSupportModel(
        val name: String,
        val create: () -> AnalyticsEvent,
        val expectedParams: Map<String, String>,
    ) {
        override fun toString(): String = name
    }
}