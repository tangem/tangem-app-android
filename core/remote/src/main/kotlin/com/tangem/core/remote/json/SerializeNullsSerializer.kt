package com.tangem.core.remote.json

import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.StructureKind
import kotlinx.serialization.encoding.CompositeDecoder
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonTransformingSerializer
import kotlinx.serialization.json.buildJsonObject

/**
 * Writes `null` for the null properties of the value and of the objects nested in it (list elements and map values
 * included), which `explicitNulls = false` would omit. Attach it to the class over its kept generated serializer:
 * ```
 * @KeepGeneratedSerializer
 * @Serializable(with = AccountDTO.Serializer::class)
 * data class AccountDTO(val name: String?) {
 *
 *     object Serializer : SerializeNullsSerializer<AccountDTO>(generatedSerializer())
 * }
 * ```
 */
open class SerializeNullsSerializer<T : Any>(delegate: KSerializer<T>) : JsonTransformingSerializer<T>(delegate) {

    override fun transformSerialize(element: JsonElement): JsonElement = element.withNulls(descriptor)
}

private fun JsonElement.withNulls(descriptor: SerialDescriptor): JsonElement = when {
    this is JsonObject && descriptor.kind == StructureKind.CLASS -> withNullProperties(descriptor)
    this is JsonArray && descriptor.kind == StructureKind.LIST -> {
        val elementDescriptor = descriptor.getElementDescriptor(0)
        JsonArray(map { it.withNulls(elementDescriptor) })
    }
    this is JsonObject && descriptor.kind == StructureKind.MAP -> {
        val valueDescriptor = descriptor.getElementDescriptor(1)
        JsonObject(mapValues { (_, value) -> value.withNulls(valueDescriptor) })
    }
    else -> this
}

private fun JsonObject.withNullProperties(descriptor: SerialDescriptor): JsonObject = buildJsonObject {
    for (index in 0 until descriptor.elementsCount) {
        val name = descriptor.getElementName(index)
        val elementDescriptor = descriptor.getElementDescriptor(index)
        val value = this@withNullProperties[name]

        when {
            value != null -> put(name, value.withNulls(elementDescriptor))
            elementDescriptor.isNullable -> put(name, JsonNull)
        }
    }

    for ((name, value) in this@withNullProperties) {
        if (descriptor.getElementIndex(name) == CompositeDecoder.UNKNOWN_NAME) put(name, value)
    }
}