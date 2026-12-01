package com.tangem.core.remote.json

import com.google.common.truth.Truth.assertThat
import com.squareup.moshi.Json
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KeepGeneratedSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class StrictEnumSerializerTest {

    private val json = NetworkJsonFactory.create()

    private val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()

    @ParameterizedTest
    @MethodSource("provideTestModels")
    fun `GIVEN known or absent value WHEN decode THEN matches Moshi`(model: DecodeModel) {
        // Act
        val actual = json.decodeFromString(Container.serializer(), model.payload)
        val moshiActual = moshi.adapter(Container::class.java).fromJson(model.payload)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
        assertThat(actual).isEqualTo(moshiActual)
    }

    @ParameterizedTest
    @MethodSource("provideUnknownPayloads")
    fun `GIVEN value unknown to the enum WHEN decode THEN fails as Moshi does`(payload: String) {
        // Act
        val error = runCatching { json.decodeFromString(Container.serializer(), payload) }.exceptionOrNull()
        val moshiError = runCatching { moshi.adapter(Container::class.java).fromJson(payload) }.exceptionOrNull()

        // Assert
        assertThat(error).isInstanceOf(SerializationException::class.java)
        assertThat(moshiError).isNotNull()
    }

    @Test
    fun `GIVEN known value WHEN encode THEN the serial name is written`() {
        // Act
        val actual = json.encodeToString(Container.serializer(), Container(nullable = Status.ACTIVE))

        // Assert
        assertThat(actual).isEqualTo("""{"nullable":"active","withDefault":"active"}""")
    }

    private fun provideTestModels() = listOf(
        DecodeModel(payload = """{"nullable":"active"}""", expected = Container(nullable = Status.ACTIVE)),
        DecodeModel(payload = """{"nullable":null}""", expected = Container(nullable = null)),
        DecodeModel(payload = """{}""", expected = Container(nullable = null)),
        DecodeModel(
            payload = """{"withDefault":"paused"}""",
            expected = Container(nullable = null, withDefault = Status.PAUSED),
        ),
    )

    private fun provideUnknownPayloads() = listOf(
        """{"nullable":"archived"}""",
        """{"withDefault":"archived"}""",
    )

    data class DecodeModel(val payload: String, val expected: Container)

    @Serializable
    data class Container(
        @SerialName("nullable") @Json(name = "nullable") val nullable: Status? = null,
        @SerialName("withDefault") @Json(name = "withDefault") val withDefault: Status = Status.ACTIVE,
    )

    @OptIn(ExperimentalSerializationApi::class)
    @KeepGeneratedSerializer
    @Serializable(with = Status.Serializer::class)
    enum class Status {
        @SerialName("active")
        @Json(name = "active")
        ACTIVE,

        @SerialName("paused")
        @Json(name = "paused")
        PAUSED,
        ;

        object Serializer : StrictEnumSerializer<Status>(generatedSerializer())
    }
}