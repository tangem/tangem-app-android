package com.tangem.test.core.network

import com.squareup.moshi.Moshi
import com.tangem.core.remote.featuretoggles.NetworkFeatureToggles
import com.tangem.core.remote.json.NetworkJsonFactory
import com.tangem.core.remote.response.NetworkErrorBodyDecoder

/** A [NetworkErrorBodyDecoder] that decodes with kotlinx, as the app does with the network serialization toggle on. */
fun createNetworkErrorBodyDecoder(): NetworkErrorBodyDecoder = NetworkErrorBodyDecoder(
    moshi = Moshi.Builder().build(),
    json = NetworkJsonFactory.create(),
    networkFeatureToggles = object : NetworkFeatureToggles {
        override val isKotlinxSerializationEnabled: Boolean = true
    },
)