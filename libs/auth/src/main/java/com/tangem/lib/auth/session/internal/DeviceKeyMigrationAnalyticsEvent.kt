package com.tangem.lib.auth.session.internal

import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.lib.auth.session.AuthError
import com.tangem.lib.auth.session.DeviceRegistrationError

internal sealed class DeviceKeyMigrationAnalyticsEvent(
    event: String,
    params: Map<String, String>,
) : AnalyticsEvent(category = "Backend Auth", event = event, params = params) {

    class Started(deviceModel: String) : DeviceKeyMigrationAnalyticsEvent(
        event = "Device Key Migration Started",
        params = mapOf(DEVICE_MODEL to deviceModel),
    )

    class Succeeded(deviceModel: String) : DeviceKeyMigrationAnalyticsEvent(
        event = "Device Key Migration Succeeded",
        params = mapOf(DEVICE_MODEL to deviceModel),
    )

    class Failed(deviceModel: String, error: DeviceRegistrationError) : DeviceKeyMigrationAnalyticsEvent(
        event = "Device Key Migration Failed",
        params = mapOf(
            DEVICE_MODEL to deviceModel,
            AnalyticsParam.Key.ERROR_CODE to error.analyticsCode,
        ),
    )

    private companion object {
        const val DEVICE_MODEL = "Device Model"
    }
}

private val DeviceRegistrationError.analyticsCode: String
    get() = when (this) {
        is DeviceRegistrationError.Api -> cause.analyticsCode
        DeviceRegistrationError.DeviceKeyUnavailable -> "Device Key Unavailable"
        is DeviceRegistrationError.NonceDecryptionFailed -> "Nonce Decryption Failed"
        is DeviceRegistrationError.SigningFailed -> "Signing Failed"
        is DeviceRegistrationError.PersistenceFailed -> "Persistence Failed"
    }

private val AuthError.analyticsCode: String
    get() = when (this) {
        is AuthError.BadRequest -> "400"
        is AuthError.Unauthorized -> "401"
        is AuthError.Forbidden -> "403"
        is AuthError.NotFound -> "404"
        is AuthError.Conflict -> "409"
        is AuthError.RateLimited -> "429"
        is AuthError.ServerUnavailable -> problem?.status?.toString() ?: "5xx"
        AuthError.NetworkError -> "Network Error"
        is AuthError.Unknown -> "Unknown"
    }