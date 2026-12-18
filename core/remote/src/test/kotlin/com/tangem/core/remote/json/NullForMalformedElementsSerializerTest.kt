package com.tangem.core.remote.json

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class NullForMalformedElementsSerializerTest {

    private val json = NetworkJsonFactory.create()

    @ParameterizedTest
    @MethodSource("provideTestModels")
    fun `GIVEN list payload WHEN decode THEN malformed elements become null in place`(model: DecodeModel) {
        // Act
        val actual = json.decodeFromString(Container.serializer(), model.payload)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    @Test
    fun `GIVEN list WHEN encode THEN every element is written`() {
        // Act
        val actual = json.encodeToString(Container.serializer(), Container(items = listOf(Item(id = 1), Item(id = 2))))

        // Assert
        assertThat(actual).isEqualTo("""{"items":[{"id":1},{"id":2}]}""")
    }

    private fun provideTestModels() = listOf(
        DecodeModel(
            payload = """{"items":[{"id":1},{"id":2}]}""",
            expected = Container(items = listOf(Item(id = 1), Item(id = 2))),
        ),
        DecodeModel(
            payload = """{"items":[{"id":1},{"id":"x"},{"name":"no id"},{"id":4}]}""",
            expected = Container(items = listOf(Item(id = 1), null, null, Item(id = 4))),
        ),
        DecodeModel(
            payload = """{"items":[{"id":"x"}]}""",
            expected = Container(items = listOf(null)),
        ),
        DecodeModel(
            payload = """{"items":[]}""",
            expected = Container(items = emptyList()),
        ),
    )

    data class DecodeModel(val payload: String, val expected: Container)

    @Serializable
    data class Container(
        @SerialName("items")
        val items: @Serializable(with = NullForMalformedElementsSerializer::class) List<Item?>,
    )

    @Serializable
    data class Item(@SerialName("id") val id: Int)
}