package com.tangem.features.onboarding.v2.addresssync.model

import com.tangem.features.onboarding.v2.addresssync.navigation.AddressSyncStep

internal sealed interface AddressSyncIntent {
    data class Next(val step: AddressSyncStep) : AddressSyncIntent
    data class BiometryAnswered(val isAllowed: Boolean) : AddressSyncIntent
    data object Sync : AddressSyncIntent
    data object Finish : AddressSyncIntent
    data object ExitFromDone : AddressSyncIntent
}

internal sealed class AddressSyncState {
    data object Loading : AddressSyncState()
    data class Ready(val isSyncing: Boolean = false) : AddressSyncState()
}