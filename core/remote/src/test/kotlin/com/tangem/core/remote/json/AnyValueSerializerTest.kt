package com.tangem.core.remote.json

import com.google.common.truth.Truth.assertThat
import com.squareup.moshi.FromJson
import com.squareup.moshi.Json
import com.squareup.moshi.Moshi
import com.squareup.moshi.ToJson
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json as KotlinxJson
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import java.math.BigDecimal

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class AnyValueSerializerTest {

    private val json = NetworkJsonFactory.create()

    private val moshi = Moshi.Builder()
        .add(BigDecimalStringAdapter)
        .addLast(KotlinJsonAdapterFactory())
        .build()

    @ParameterizedTest
    @MethodSource("provideDecodeModels")
    fun `GIVEN untyped JSON WHEN decode THEN matches Moshi`(model: DecodeModel) {
        // Act
        val actual = json.decodeFromString(Answer.serializer(), model.payload)
        val moshiActual = moshi.adapter(Answer::class.java).fromJson(model.payload)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
        assertThat(actual).isEqualTo(moshiActual)
    }

    @ParameterizedTest
    @MethodSource("provideEncodeModels")
    fun `GIVEN plain values WHEN encode THEN matches Moshi`(model: EncodeModel) {
        // Act
        val actual = json.encodeToJsonElement(Answer.serializer(), model.value)
        val moshiActual = KotlinxJson.parseToJsonElement(moshi.adapter(Answer::class.java).toJson(model.value))

        // Assert
        assertThat(actual).isEqualTo(KotlinxJson.parseToJsonElement(model.expected))
        assertThat(actual).isEqualTo(moshiActual)
    }

    @Test
    fun `GIVEN value that is not JSON WHEN encode THEN it fails`() {
        // Act
        val error = runCatching { json.encodeToString(Answer.serializer(), Answer(value = Any())) }.exceptionOrNull()

        // Assert
        assertThat(error).isNotNull()
    }

    private fun provideDecodeModels() = listOf(
        DecodeModel(payload = """{"value":"start"}""", expected = Answer(value = "start")),
        DecodeModel(payload = """{"value":42}""", expected = Answer(value = 42.0)),
        DecodeModel(payload = """{"value":true}""", expected = Answer(value = true)),
        DecodeModel(payload = """{"value":null}""", expected = Answer(value = null)),
        DecodeModel(
            payload = """{"value":{"a":1,"b":[true,"s",null,2.5],"c":{}}}""",
            expected = Answer(value = mapOf("a" to 1.0, "b" to listOf(true, "s", null, 2.5), "c" to emptyMap<String, Any>())),
        ),
    )

    private fun provideEncodeModels() = listOf(
        EncodeModel(value = Answer(value = "0xabc"), expected = """{"value":"0xabc"}"""),
        EncodeModel(value = Answer(value = 21000), expected = """{"value":21000}"""),
        EncodeModel(value = Answer(value = 1.5), expected = """{"value":1.5}"""),
        EncodeModel(value = Answer(value = BigDecimal("1.10")), expected = """{"value":"1.10"}"""),
        EncodeModel(
            value = Answer(value = listOf(mapOf("from" to "0x1", "gas" to 21000L), "0x2", false)),
            expected = """{"value":[{"from":"0x1","gas":21000},"0x2",false]}""",
        ),
    )

    data class DecodeModel(val payload: String, val expected: Answer)

    data class EncodeModel(val value: Answer, val expected: String)

    @Serializable
    data class Answer(
        @Serializable(with = AnyValueSerializer::class)
        @SerialName("value")
        @Json(name = "value")
        val value: Any?,
    )

    private object BigDecimalStringAdapter {

        @FromJson
        fun fromJson(value: String): BigDecimal = BigDecimal(value)

        @ToJson
        fun toJson(value: BigDecimal): String = value.toString()
    }
}