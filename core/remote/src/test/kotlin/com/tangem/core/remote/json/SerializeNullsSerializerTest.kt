package com.tangem.core.remote.json

import com.google.common.truth.Truth.assertThat
import com.squareup.moshi.Json
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KeepGeneratedSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json as KotlinxJson
import kotlinx.serialization.json.JsonElement
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class SerializeNullsSerializerTest {

    private val json = NetworkJsonFactory.create()

    private val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()

    @ParameterizedTest
    @MethodSource("provideTestModels")
    fun `GIVEN value with nulls WHEN encode THEN matches Moshi serializeNulls`(model: EncodeModel) {
        // Act
        val actual = json.encodeToJsonElement(Account.serializer(), model.value)
        val moshiActual = moshi.adapter(Account::class.java).serializeNulls().toJson(model.value).toJsonElement()

        // Assert
        assertThat(actual).isEqualTo(model.expected.toJsonElement())
        assertThat(actual).isEqualTo(moshiActual)
    }

    @Test
    fun `GIVEN missing nullable keys WHEN decode THEN the value is read as is`() {
        // Act
        val actual = json.decodeFromString(Account.serializer(), """{"id":"1","nested":{}}""")

        // Assert
        assertThat(actual).isEqualTo(Account(id = "1", name = null, nested = Nested(note = null)))
    }

    private fun provideTestModels() = listOf(
        EncodeModel(
            value = Account(id = "1", name = "main", nested = Nested(note = "n"), items = listOf(Nested(note = "i"))),
            expected = """{"id":"1","name":"main","nested":{"note":"n"},"items":[{"note":"i"}],"byKey":null}""",
        ),
        EncodeModel(
            value = Account(id = "1", name = null, nested = Nested(note = null), items = listOf(Nested(note = null))),
            expected = """{"id":"1","name":null,"nested":{"note":null},"items":[{"note":null}],"byKey":null}""",
        ),
        EncodeModel(
            value = Account(id = "1", name = null, nested = null, items = null),
            expected = """{"id":"1","name":null,"nested":null,"items":null,"byKey":null}""",
        ),
        EncodeModel(
            value = Account(id = "1", name = null, nested = null, byKey = mapOf("a" to Nested(note = null), "b" to null)),
            expected = """{"id":"1","name":null,"nested":null,"items":null,"byKey":{"a":{"note":null},"b":null}}""",
        ),
    )

    private fun String.toJsonElement(): JsonElement = KotlinxJson.parseToJsonElement(this)

    data class EncodeModel(val value: Account, val expected: String)

    @OptIn(ExperimentalSerializationApi::class)
    @KeepGeneratedSerializer
    @Serializable(with = Account.Serializer::class)
    data class Account(
        @SerialName("id") @Json(name = "id") val id: String,
        @SerialName("name") @Json(name = "name") val name: String?,
        @SerialName("nested") @Json(name = "nested") val nested: Nested?,
        @SerialName("items") @Json(name = "items") val items: List<Nested>? = null,
        @SerialName("byKey") @Json(name = "byKey") val byKey: Map<String, Nested?>? = null,
    ) {

        object Serializer : SerializeNullsSerializer<Account>(generatedSerializer())
    }

    @Serializable
    data class Nested(@SerialName("note") @Json(name = "note") val note: String?)
}