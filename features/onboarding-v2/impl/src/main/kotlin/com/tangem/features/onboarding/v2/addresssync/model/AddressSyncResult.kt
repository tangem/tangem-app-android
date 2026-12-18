package com.tangem.features.onboarding.v2.addresssync.model

internal sealed interface AddressSyncResult {

    data object Synced : AddressSyncResult

    data object Cancelled : AddressSyncResult

    data object TangemPayFailed : AddressSyncResult

    data class Failed(val errorCode: Int? = null) : AddressSyncResult
}