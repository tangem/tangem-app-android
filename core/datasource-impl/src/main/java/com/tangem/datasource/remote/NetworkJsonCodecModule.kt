package com.tangem.datasource.remote

import com.squareup.moshi.Moshi
import com.tangem.core.remote.featuretoggles.NetworkFeatureToggles
import com.tangem.core.remote.json.NetworkJson
import com.tangem.core.remote.moshi.NetworkMoshi
import com.tangem.core.remote.response.NetworkJsonCodec
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.serialization.json.Json
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal object NetworkJsonCodecModule {

    @Provides
    @Singleton
    fun provideNetworkJsonCodec(
        @NetworkMoshi moshi: Moshi,
        @NetworkJson json: Json,
        networkFeatureToggles: NetworkFeatureToggles,
    ): NetworkJsonCodec {
        return NetworkJsonCodec(moshi = moshi, json = json, networkFeatureToggles = networkFeatureToggles)
    }
}