package com.tangem.core.abtests.manager.impl

import com.amplitude.analytics.connector.Identity
import com.amplitude.analytics.connector.IdentityStore
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.seconds

/** The device id of the analytics SDK, which sets it asynchronously after it starts: a cold start may have none yet. */
internal class AmplitudeDeviceIdSource(private val identityStore: IdentityStore) {

    suspend fun await(): String? = withTimeoutOrNull(3.seconds) {
        callbackFlow {
            val listener: (Identity) -> Unit = { identity -> trySend(identity.deviceId) }
            identityStore.addIdentityListener(listener)
            send(identityStore.getIdentity().deviceId)
            awaitClose { identityStore.removeIdentityListener(listener) }
        }.filterNotNull().first()
    }
}