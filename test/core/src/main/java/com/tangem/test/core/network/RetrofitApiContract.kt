package com.tangem.test.core.network

import com.google.common.truth.Truth.assertWithMessage
import com.tangem.core.remote.json.NetworkJsonFactory
import com.tangem.core.remote.response.ApiResponse
import kotlinx.serialization.json.Json
import kotlinx.serialization.serializerOrNull
import okhttp3.RequestBody
import okhttp3.ResponseBody
import retrofit2.Call
import retrofit2.Response
import retrofit2.http.Body
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.lang.reflect.ParameterizedType
import java.lang.reflect.Type
import java.lang.reflect.WildcardType
import kotlin.coroutines.Continuation
import kotlin.reflect.KClass

/**
 * Asserts that [json] can serialize every `@Body` and every response type of the Retrofit [api]. The kotlinx
 * converter looks a serializer up only on the first call of an endpoint, so a missing one fails at runtime.
 */
fun assertRetrofitApiSerializable(api: KClass<*>, json: Json = NetworkJsonFactory.create()) {
    val missing = api.java.methods
        .filter { Modifier.isAbstract(it.modifiers) }
        .flatMap { method ->
            method.serializedTypes()
                .filter { type -> runCatching { json.serializersModule.serializerOrNull(type) }.getOrNull() == null }
                .map { "${method.name}: ${it.typeName}" }
        }

    assertWithMessage("No kotlinx serializer in ${api.simpleName}").that(missing).isEmpty()
}

private val RESPONSE_WRAPPERS = setOf(ApiResponse::class.java, Response::class.java, Call::class.java)

private val RAW_BODIES = setOf(Unit::class.java, Void::class.java, Void.TYPE, ResponseBody::class.java)

internal fun Method.serializedTypes(): List<Type> {
    val bodies = genericParameterTypes.filterIndexed { index, _ ->
        parameterAnnotations[index].any { it is Body }
    }

    return (bodies + responseType().unwrapResponse()).filterNot { it.isRawBody() }
}

// Retrofit sends a RequestBody, a subclass included, as it is, without a converter
private fun Type.isRawBody(): Boolean {
    val rawClass = rawClass() ?: return false
    return rawClass in RAW_BODIES || RequestBody::class.java.isAssignableFrom(rawClass)
}

private fun Method.responseType(): Type {
    val continuation = genericParameterTypes.lastOrNull() as? ParameterizedType
    if (continuation?.rawType != Continuation::class.java) return genericReturnType

    val result = continuation.actualTypeArguments.single()
    return if (result is WildcardType) result.lowerBounds.firstOrNull() ?: result.upperBounds.first() else result
}

private tailrec fun Type.unwrapResponse(): Type {
    if (this !is ParameterizedType || rawType !in RESPONSE_WRAPPERS) return this

    return actualTypeArguments.single().unwrapResponse()
}

private fun Type.rawClass(): Class<*>? = when (this) {
    is Class<*> -> this
    is ParameterizedType -> rawType as? Class<*>
    else -> null
}