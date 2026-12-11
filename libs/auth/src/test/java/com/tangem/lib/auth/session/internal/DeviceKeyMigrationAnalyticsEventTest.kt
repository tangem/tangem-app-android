package com.tangem.lib.auth.session.internal

import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.lib.auth.session.AuthError
import com.tangem.lib.auth.session.AuthErrorResponse
import com.tangem.lib.auth.session.DeviceRegistrationError
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class DeviceKeyMigrationAnalyticsEventTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN migration outcome WHEN event built THEN carries agreed id and params`(model: EventModel) {
        // Act
        val actual = model.event.id to model.event.params

        // Assert
        assertThat(actual).isEqualTo(model.expectedId to model.expectedParams)
    }

    private fun provideTestModels() = listOf(
        EventModel(
            name = "started",
            event = DeviceKeyMigrationAnalyticsEvent.Started(DEVICE_MODEL),
            expectedId = "[Backend Auth] Device Key Migration Started",
            expectedParams = mapOf("Device Model" to DEVICE_MODEL),
        ),
        EventModel(
            name = "succeeded",
            event = DeviceKeyMigrationAnalyticsEvent.Succeeded(DEVICE_MODEL),
            expectedId = "[Backend Auth] Device Key Migration Succeeded",
            expectedParams = mapOf("Device Model" to DEVICE_MODEL),
        ),
        failedModel(DeviceRegistrationError.Api(AuthError.BadRequest(problem = null)), expectedErrorCode = "400"),
        failedModel(DeviceRegistrationError.Api(AuthError.Unauthorized(problem = null)), expectedErrorCode = "401"),
        failedModel(DeviceRegistrationError.Api(AuthError.Forbidden(problem = null)), expectedErrorCode = "403"),
        failedModel(DeviceRegistrationError.Api(AuthError.NotFound(problem = null)), expectedErrorCode = "404"),
        failedModel(DeviceRegistrationError.Api(AuthError.Conflict(problem = null)), expectedErrorCode = "409"),
        failedModel(
            error = DeviceRegistrationError.Api(AuthError.RateLimited(retryAfterSeconds = 30, problem = null)),
            expectedErrorCode = "429",
        ),
        failedModel(
            error = DeviceRegistrationError.Api(AuthError.ServerUnavailable(AuthErrorResponse(status = 503))),
            expectedErrorCode = "503",
        ),
        failedModel(
            error = DeviceRegistrationError.Api(AuthError.ServerUnavailable(problem = null)),
            expectedErrorCode = "5xx",
        ),
        failedModel(DeviceRegistrationError.Api(AuthError.NetworkError), expectedErrorCode = "Network Error"),
        failedModel(
            error = DeviceRegistrationError.Api(AuthError.Unknown(IllegalStateException())),
            expectedErrorCode = "Unknown",
        ),
        failedModel(DeviceRegistrationError.DeviceKeyUnavailable, expectedErrorCode = "Device Key Unavailable"),
        failedModel(
            error = DeviceRegistrationError.NonceDecryptionFailed(IllegalStateException()),
            expectedErrorCode = "Nonce Decryption Failed",
        ),
        failedModel(
            error = DeviceRegistrationError.SigningFailed(IllegalStateException()),
            expectedErrorCode = "Signing Failed",
        ),
        failedModel(
            error = DeviceRegistrationError.PersistenceFailed(IllegalStateException()),
            expectedErrorCode = "Persistence Failed",
        ),
    )

    private fun failedModel(error: DeviceRegistrationError, expectedErrorCode: String) = EventModel(
        name = "failed with $expectedErrorCode",
        event = DeviceKeyMigrationAnalyticsEvent.Failed(DEVICE_MODEL, error),
        expectedId = "[Backend Auth] Device Key Migration Failed",
        expectedParams = mapOf("Device Model" to DEVICE_MODEL, "Error Code" to expectedErrorCode),
    )

    data class EventModel(
        val name: String,
        val event: AnalyticsEvent,
        val expectedId: String,
        val expectedParams: Map<String, String>,
    ) {
        override fun toString(): String = name
    }

    private companion object {
        const val DEVICE_MODEL = "Pixel 8"
    }
}