package com.tangem.test.core.network

import com.tangem.core.remote.featuretoggles.NetworkFeatureToggles
import com.tangem.core.remote.json.NetworkJsonFactory
import com.tangem.core.remote.response.NetworkJsonCodec

/** A [NetworkJsonCodec] that works as the app one does with the network serialization toggle in the given state. */
fun createNetworkJsonCodec(isKotlinxSerializationEnabled: Boolean = true): NetworkJsonCodec = NetworkJsonCodec(
    moshi = legacyNetworkMoshi(),
    json = NetworkJsonFactory.create(),
    networkFeatureToggles = object : NetworkFeatureToggles {
        override val isKotlinxSerializationEnabled: Boolean = isKotlinxSerializationEnabled
    },
)