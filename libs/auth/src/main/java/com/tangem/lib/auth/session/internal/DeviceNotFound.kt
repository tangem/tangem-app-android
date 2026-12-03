package com.tangem.lib.auth.session.internal

import com.tangem.lib.auth.session.AuthError

/**
 * Whether the backend has no record of the device. Matched on the ProblemDetail message to tell it from other 404s,
 * such as an expired or consumed nonce.
 */
internal fun AuthError.isDeviceNotFound(): Boolean =
    this is AuthError.NotFound && problem?.detail == DEVICE_NOT_FOUND_DETAIL

private const val DEVICE_NOT_FOUND_DETAIL = "Device not found"