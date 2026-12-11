package com.tangem.core.remote.json

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonEncoder
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import java.math.BigDecimal
import java.math.BigInteger

/**
 * An untyped JSON value: an object decodes to `Map<String, Any?>`, an array to `List<Any?>` and every number to
 * [Double]. Encodes these plus any [Number], [Iterable], [Array] and [JsonElement]:
 * `@Serializable(with = AnyValueSerializer::class) val answer: Any?`.
 */
object AnyValueSerializer : KSerializer<Any> {

    @OptIn(ExperimentalSerializationApi::class)
    override val descriptor: SerialDescriptor = SerialDescriptor(
        serialName = "com.tangem.core.remote.json.AnyValue",
        original = JsonElement.serializer().descriptor,
    )

    override fun serialize(encoder: Encoder, value: Any) {
        val jsonEncoder = encoder as? JsonEncoder ?: throw SerializationException("AnyValue supports only JSON")
        jsonEncoder.encodeJsonElement(value.toJsonElement())
    }

    override fun deserialize(decoder: Decoder): Any {
        val jsonDecoder = decoder as? JsonDecoder ?: throw SerializationException("AnyValue supports only JSON")
        return jsonDecoder.decodeJsonElement().toAnyValue()
            ?: throw SerializationException("Unexpected null for a non-null value")
    }
}

private fun JsonElement.toAnyValue(): Any? = when (this) {
    JsonNull -> null
    is JsonObject -> mapValues { (_, value) -> value.toAnyValue() }
    is JsonArray -> map { it.toAnyValue() }
    is JsonPrimitive -> when {
        isString -> content
        else -> booleanOrNull ?: content.toDouble()
    }
}

private fun Any?.toJsonElement(): JsonElement = when (this) {
    null -> JsonNull
    is JsonElement -> this
    is String -> JsonPrimitive(this)
    is Boolean -> JsonPrimitive(this)
    // as strings, the same way BigDecimal and BigInteger properties are sent
    is BigDecimal, is BigInteger -> JsonPrimitive(toString())
    is Number -> JsonPrimitive(this)
    is Map<*, *> -> JsonObject(entries.associate { (key, value) -> key.toString() to value.toJsonElement() })
    is Iterable<*> -> JsonArray(map { it.toJsonElement() })
    is Array<*> -> JsonArray(map { it.toJsonElement() })
    else -> throw SerializationException("${this::class.java.name} is not a JSON value")
}