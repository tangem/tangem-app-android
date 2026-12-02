package com.tangem.core.remote.response

import com.squareup.moshi.Moshi
import com.tangem.core.remote.featuretoggles.NetworkFeatureToggles
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.json.Json
import kotlinx.serialization.serializer
import kotlin.reflect.KType
import kotlin.reflect.javaType
import kotlin.reflect.typeOf

/**
 * Reads and writes backend JSON that Retrofit does not convert, such as the body of an
 * [ApiResponseError.HttpException], a JSON string inside a response field or a request body sent as raw bytes, with
 * the library the APIs convert their bodies with.
 */
class NetworkJsonCodec(
    private val moshi: Moshi,
    private val json: Json,
    networkFeatureToggles: NetworkFeatureToggles,
) {

    // Read once, as each API reads it when it is created, so a switch before a restart cannot split the two
    private val isKotlinxSerializationEnabled = networkFeatureToggles.isKotlinxSerializationEnabled

    /** Returns `null` for a [body] that does not match [type]. */
    fun <T> decode(body: String, type: KType): T? = runCatching { decodeOrThrow<T>(body, type) }.getOrNull()

    /** Throws what the selected library throws for a [body] that does not match [type]; a JSON `null` gives `null`. */
    @OptIn(ExperimentalStdlibApi::class)
    fun <T> decodeOrThrow(body: String, type: KType): T? = if (isKotlinxSerializationEnabled) {
        @Suppress("UNCHECKED_CAST")
        val serializer = json.serializersModule.serializer(type) as KSerializer<Any>
        @Suppress("UNCHECKED_CAST")
        json.decodeFromString(serializer.nullable, body) as? T
    } else {
        moshi.adapter<T>(type.javaType).fromJson(body)
    }

    @OptIn(ExperimentalStdlibApi::class)
    fun <T> encode(value: T, type: KType): String = if (isKotlinxSerializationEnabled) {
        json.encodeToString(json.serializersModule.serializer(type), value)
    } else {
        moshi.adapter<T>(type.javaType).toJson(value)
    }
}

inline fun <reified T> NetworkJsonCodec.decode(body: String): T? = decode(body, typeOf<T>())

inline fun <reified T> NetworkJsonCodec.decodeOrThrow(body: String): T? = decodeOrThrow(body, typeOf<T>())

inline fun <reified T> NetworkJsonCodec.encode(value: T): String = encode(value, typeOf<T>())