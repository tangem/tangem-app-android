package com.tangem.datasource.remote

import com.squareup.moshi.Moshi
import com.tangem.core.remote.featuretoggles.NetworkFeatureToggles
import com.tangem.core.remote.json.NetworkJson
import com.tangem.core.remote.moshi.NetworkMoshi
import com.tangem.core.remote.response.NetworkErrorBodyDecoder
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.serialization.json.Json
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal object NetworkErrorBodyDecoderModule {

    @Provides
    @Singleton
    fun provideNetworkErrorBodyDecoder(
        @NetworkMoshi moshi: Moshi,
        @NetworkJson json: Json,
        networkFeatureToggles: NetworkFeatureToggles,
    ): NetworkErrorBodyDecoder {
        return NetworkErrorBodyDecoder(moshi = moshi, json = json, networkFeatureToggles = networkFeatureToggles)
    }
}