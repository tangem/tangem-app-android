@file:RemoveWithToggle("AND_20241_KOTLINX_NETWORK_ENABLED")

package com.tangem.test.core.network

import com.google.common.truth.Truth.assertWithMessage
import com.squareup.moshi.Moshi
import com.tangem.core.remote.json.NetworkJsonFactory
import com.tangem.utils.annotations.RemoveWithToggle
import kotlinx.serialization.json.Json
import kotlinx.serialization.serializer
import kotlin.reflect.javaType
import kotlin.reflect.typeOf

/**
 * Asserts that kotlinx decodes [payload] into the same value as [moshi] and returns that value.
 * Use a real backend response as [payload], not one written to fit the DTO.
 */
@OptIn(ExperimentalStdlibApi::class)
inline fun <reified T> assertDecodesLikeMoshi(
    payload: String,
    moshi: Moshi = legacyNetworkMoshi(),
    json: Json = NetworkJsonFactory.create(),
): T {
    val expected = moshi.adapter<T>(typeOf<T>().javaType).fromJson(payload)
    val actual = json.decodeFromString(json.serializersModule.serializer<T>(), payload)

    assertWithMessage("kotlinx decoded a different value than Moshi").that(actual).isEqualTo(expected)

    return actual
}

/**
 * Asserts that kotlinx encodes [value] into the same JSON as [moshi]: same keys, values and explicit nulls,
 * regardless of key order.
 */
@OptIn(ExperimentalStdlibApi::class)
inline fun <reified T> assertEncodesLikeMoshi(
    value: T,
    moshi: Moshi = legacyNetworkMoshi(),
    json: Json = NetworkJsonFactory.create(),
) {
    val expected = Json.parseToJsonElement(moshi.adapter<T>(typeOf<T>().javaType).toJson(value))
    val actual = json.encodeToJsonElement(json.serializersModule.serializer<T>(), value)

    assertWithMessage("kotlinx encoded different JSON than Moshi").that(actual).isEqualTo(expected)
}

/** Asserts that kotlinx, like [moshi], rejects [payload]. */
@OptIn(ExperimentalStdlibApi::class)
inline fun <reified T> assertFailsToDecodeLikeMoshi(
    payload: String,
    moshi: Moshi = legacyNetworkMoshi(),
    json: Json = NetworkJsonFactory.create(),
) {
    val moshiError = runCatching { moshi.adapter<T>(typeOf<T>().javaType).fromJson(payload) }.exceptionOrNull()
    val error = runCatching { json.decodeFromString(json.serializersModule.serializer<T>(), payload) }.exceptionOrNull()

    assertWithMessage("Moshi decoded the payload").that(moshiError).isNotNull()
    assertWithMessage("kotlinx decoded a payload Moshi rejects").that(error).isNotNull()
}