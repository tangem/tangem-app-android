package com.tangem.core.remote.json

import com.google.common.truth.Truth.assertThat
import com.squareup.moshi.Json
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import com.tangem.core.remote.moshi.SkipMalformedElements
import com.tangem.core.remote.moshi.SkipMalformedElementsAdapterFactory
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import java.math.BigDecimal

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class SkipMalformedElementsSerializerTest {

    private val json = NetworkJsonFactory.create()

    private val moshi = Moshi.Builder()
        .add(SkipMalformedElementsAdapterFactory)
        .addLast(KotlinJsonAdapterFactory())
        .build()

    @ParameterizedTest
    @MethodSource("provideTestModels")
    fun `GIVEN list payload WHEN decode THEN matches Moshi skipping malformed elements`(model: DecodeModel) {
        // Act
        val actual = json.decodeFromString(Container.serializer(), model.payload)
        val moshiActual = moshi.adapter(Container::class.java).fromJson(model.payload)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
        assertThat(actual).isEqualTo(moshiActual)
    }

    @Test
    fun `GIVEN list WHEN encode THEN every element is written`() {
        // Act
        val actual = json.encodeToString(
            Container.serializer(),
            Container(items = listOf(Item(id = 1), Item(id = 2)), optionalItems = null),
        )

        // Assert
        assertThat(actual).isEqualTo("""{"items":[{"id":1},{"id":2}]}""")
    }

    @Test
    fun `GIVEN malformed list syntax WHEN decode THEN it fails`() {
        // Act
        val error = runCatching { json.decodeFromString(Container.serializer(), """{"items":[{"id":1},]}""") }
            .exceptionOrNull()

        // Assert
        assertThat(error).isNotNull()
    }

    @Test
    fun `GIVEN element rejected by its custom serializer WHEN decode THEN only that element is dropped`() {
        // Act
        val actual = json.decodeFromString(AmountContainer.serializer(), """{"amounts":["1.5","not a number","2"]}""")

        // Assert
        assertThat(actual).isEqualTo(AmountContainer(amounts = listOf(BigDecimal("1.5"), BigDecimal("2"))))
    }

    private fun provideTestModels() = listOf(
        DecodeModel(
            payload = """{"items":[{"id":1},{"id":2}]}""",
            expected = Container(items = listOf(Item(id = 1), Item(id = 2))),
        ),
        DecodeModel(
            payload = """{"items":[{"id":1},{"id":"x"},{"name":"no id"},{"id":4}]}""",
            expected = Container(items = listOf(Item(id = 1), Item(id = 4))),
        ),
        DecodeModel(
            payload = """{"items":[{"id":"x"}]}""",
            expected = Container(items = emptyList()),
        ),
        DecodeModel(
            payload = """{"items":[],"optionalItems":[{"id":"x"},{"id":2}]}""",
            expected = Container(items = emptyList(), optionalItems = listOf(Item(id = 2))),
        ),
        DecodeModel(
            payload = """{"items":[],"optionalItems":null}""",
            expected = Container(items = emptyList(), optionalItems = null),
        ),
    )

    data class DecodeModel(val payload: String, val expected: Container)

    @Serializable
    data class Container(
        @SkipMalformedElements
        @Serializable(with = SkipMalformedElementsSerializer::class)
        @SerialName("items")
        @Json(name = "items")
        val items: List<Item>,
        @SkipMalformedElements
        @Serializable(with = SkipMalformedElementsSerializer::class)
        @SerialName("optionalItems")
        @Json(name = "optionalItems")
        val optionalItems: List<Item>? = null,
    )

    @Serializable
    data class AmountContainer(
        @SerialName("amounts")
        val amounts: @Serializable(with = SkipMalformedElementsSerializer::class) List<
            @Serializable(with = BigDecimalAsStringSerializer::class) BigDecimal,
            >,
    )

    /** Throws a plain [NumberFormatException], not a SerializationException, on a malformed number */
    object BigDecimalAsStringSerializer : KSerializer<BigDecimal> {
        override val descriptor = PrimitiveSerialDescriptor("BigDecimalAsString", PrimitiveKind.STRING)

        override fun serialize(encoder: Encoder, value: BigDecimal) = encoder.encodeString(value.toPlainString())

        override fun deserialize(decoder: Decoder): BigDecimal = BigDecimal(decoder.decodeString())
    }

    @Serializable
    data class Item(@SerialName("id") @Json(name = "id") val id: Int)
}