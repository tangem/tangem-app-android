package com.tangem.core.remote.response

import com.squareup.moshi.Moshi
import com.tangem.core.remote.featuretoggles.NetworkFeatureToggles
import kotlinx.serialization.json.Json
import kotlinx.serialization.serializer
import kotlin.reflect.KType
import kotlin.reflect.javaType
import kotlin.reflect.typeOf

/**
 * Decodes backend JSON that Retrofit does not convert, such as the body of an [ApiResponseError.HttpException] or a
 * JSON string inside a response field, with the library the APIs decode their responses with.
 */
class NetworkJsonDecoder(
    private val moshi: Moshi,
    private val json: Json,
    networkFeatureToggles: NetworkFeatureToggles,
) {

    // Read once, as each API reads it when it is created, so a switch before a restart cannot split the two
    private val isKotlinxSerializationEnabled = networkFeatureToggles.isKotlinxSerializationEnabled

    /** Returns `null` for a [body] that does not match [type]. */
    @OptIn(ExperimentalStdlibApi::class)
    fun <T> decode(body: String, type: KType): T? = runCatching {
        if (isKotlinxSerializationEnabled) {
            @Suppress("UNCHECKED_CAST")
            json.decodeFromString(json.serializersModule.serializer(type), body) as? T
        } else {
            moshi.adapter<T>(type.javaType).fromJson(body)
        }
    }.getOrNull()
}

inline fun <reified T> NetworkJsonDecoder.decode(body: String): T? = decode(body, typeOf<T>())