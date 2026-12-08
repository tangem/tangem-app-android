package com.tangem.core.remote.json

import com.tangem.utils.logging.TangemLogger
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.jsonArray

/**
 * Decodes a list without the elements that fail to decode, instead of failing the whole list. Annotate the type,
 * not the property, since kapt stubs reject a generic serializer class on a property:
 * `val items: @Serializable(with = SkipMalformedElementsSerializer::class) List<ItemDTO>`.
 */
class SkipMalformedElementsSerializer<T>(
    private val elementSerializer: KSerializer<T>,
) : KSerializer<List<T>> {

    private val listSerializer = ListSerializer(elementSerializer)

    override val descriptor: SerialDescriptor = listSerializer.descriptor

    override fun serialize(encoder: Encoder, value: List<T>) {
        listSerializer.serialize(encoder, value)
    }

    override fun deserialize(decoder: Decoder): List<T> {
        if (decoder !is JsonDecoder) return listSerializer.deserialize(decoder)

        return decoder.decodeElementsOrNull(elementSerializer).filterNotNull()
    }
}

/**
 * Like [SkipMalformedElementsSerializer], but keeps `null` in place of an element that fails to decode, so the caller
 * can tell an empty list from one where nothing could be read:
 * `val items: @Serializable(with = NullForMalformedElementsSerializer::class) List<ItemDTO?>`.
 */
class NullForMalformedElementsSerializer<T>(
    private val elementSerializer: KSerializer<T>,
) : KSerializer<List<T?>> {

    // The element type is nullable at the use site, so the plugin passes a serializer that writes null
    @Suppress("UNCHECKED_CAST")
    private val listSerializer = ListSerializer(elementSerializer) as KSerializer<List<T?>>

    override val descriptor: SerialDescriptor = listSerializer.descriptor

    override fun serialize(encoder: Encoder, value: List<T?>) {
        listSerializer.serialize(encoder, value)
    }

    override fun deserialize(decoder: Decoder): List<T?> {
        if (decoder !is JsonDecoder) return listSerializer.deserialize(decoder)

        return decoder.decodeElementsOrNull(elementSerializer)
    }
}

private fun <T> JsonDecoder.decodeElementsOrNull(elementSerializer: KSerializer<T>): List<T?> {
    return decodeJsonElement().jsonArray.mapIndexed { index, element ->
        try {
            json.decodeFromJsonElement(elementSerializer, element)
        } catch (e: IllegalArgumentException) {
            // Also a value a custom serializer rejects, e.g. a malformed number; SerializationException extends it
            TangemLogger.e("Dropped a malformed element at [$index] of ${elementSerializer.descriptor.serialName}", e)
            null
        }
    }
}