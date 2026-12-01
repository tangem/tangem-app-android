package com.tangem.core.remote.json

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder

/**
 * Decodes a value the enum does not know as [fallback], wherever the enum occurs, collection elements included.
 * Attach it to the enum over its kept generated serializer:
 * ```
 * @KeepGeneratedSerializer
 * @Serializable(with = StatusDTO.Serializer::class)
 * enum class StatusDTO {
 *     ACTIVE, UNKNOWN;
 *
 *     object Serializer : FallbackEnumSerializer<StatusDTO>(generatedSerializer(), UNKNOWN)
 * }
 * ```
 */
open class FallbackEnumSerializer<T : Enum<T>>(
    private val delegate: KSerializer<T>,
    private val fallback: T,
) : KSerializer<T> {

    // Not of ENUM kind on purpose: for an ENUM element `coerceInputValues` replaces an unknown value with the
    // property default, or with null for a nullable property, before this serializer is reached
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor(
        serialName = "${delegate.descriptor.serialName}.WithFallback",
        kind = PrimitiveKind.STRING,
    )

    override fun serialize(encoder: Encoder, value: T) {
        delegate.serialize(encoder, value)
    }

    override fun deserialize(decoder: Decoder): T {
        if (decoder !is JsonDecoder) return delegate.deserialize(decoder)

        val element = decoder.decodeJsonElement()

        return try {
            decoder.json.decodeFromJsonElement(delegate, element)
        } catch (_: SerializationException) {
            fallback
        }
    }
}