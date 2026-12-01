package com.tangem.core.remote.json

import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/**
 * Fails on a value the enum does not know, as Moshi does, where `coerceInputValues` would turn it into the property
 * default or `null`. Attach it like [FallbackEnumSerializer]:
 * `object Serializer : StrictEnumSerializer<TxTypeDTO>(generatedSerializer())`.
 */
open class StrictEnumSerializer<T : Enum<T>>(private val delegate: KSerializer<T>) : KSerializer<T> {

    // Not of ENUM kind on purpose: coercion only applies to an ENUM element
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor(
        serialName = "${delegate.descriptor.serialName}.Strict",
        kind = PrimitiveKind.STRING,
    )

    override fun serialize(encoder: Encoder, value: T) {
        delegate.serialize(encoder, value)
    }

    override fun deserialize(decoder: Decoder): T = delegate.deserialize(decoder)
}