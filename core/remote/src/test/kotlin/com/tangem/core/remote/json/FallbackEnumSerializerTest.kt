package com.tangem.core.remote.json

import com.google.common.truth.Truth.assertThat
import com.squareup.moshi.Json
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import com.tangem.core.remote.moshi.UnknownEnumMoshiAdapter
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KeepGeneratedSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class FallbackEnumSerializerTest {

    private val json = NetworkJsonFactory.create()

    private val moshi = Moshi.Builder()
        .add(Status::class.java, UnknownEnumMoshiAdapter.create(Status::class.java, Status.UNKNOWN).nullSafe())
        .addLast(KotlinJsonAdapterFactory())
        .build()

    @ParameterizedTest
    @MethodSource("provideTestModels")
    fun `GIVEN enum value WHEN decode THEN matches Moshi with the unknown fallback`(model: DecodeModel) {
        // Act
        val actual = json.decodeFromString(Container.serializer(), model.payload)
        val moshiActual = moshi.adapter(Container::class.java).fromJson(model.payload)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
        assertThat(actual).isEqualTo(moshiActual)
    }

    @Test
    fun `GIVEN known value WHEN encode THEN the serial name is written`() {
        // Act
        val actual = json.encodeToString(Container.serializer(), Container(status = Status.ACTIVE))

        // Assert
        assertThat(actual).isEqualTo("""{"status":"active","withDefault":"active","statuses":[]}""")
    }

    private fun provideTestModels() = listOf(
        DecodeModel(
            payload = """{"status":"active"}""",
            expected = Container(status = Status.ACTIVE),
        ),
        DecodeModel(
            payload = """{"status":"paused"}""",
            expected = Container(status = Status.UNKNOWN),
        ),
        DecodeModel(
            payload = """{"status":"active","nullable":"paused"}""",
            expected = Container(status = Status.ACTIVE, nullable = Status.UNKNOWN),
        ),
        DecodeModel(
            payload = """{"status":"active","nullable":null}""",
            expected = Container(status = Status.ACTIVE, nullable = null),
        ),
        DecodeModel(
            payload = """{"status":"active","withDefault":"paused"}""",
            expected = Container(status = Status.ACTIVE, withDefault = Status.UNKNOWN),
        ),
        DecodeModel(
            payload = """{"status":"active","statuses":["active","paused"]}""",
            expected = Container(status = Status.ACTIVE, statuses = listOf(Status.ACTIVE, Status.UNKNOWN)),
        ),
    )

    data class DecodeModel(val payload: String, val expected: Container)

    @Serializable
    data class Container(
        @SerialName("status") @Json(name = "status") val status: Status,
        @SerialName("nullable") @Json(name = "nullable") val nullable: Status? = null,
        @SerialName("withDefault") @Json(name = "withDefault") val withDefault: Status = Status.ACTIVE,
        @SerialName("statuses") @Json(name = "statuses") val statuses: List<Status> = emptyList(),
    )

    @OptIn(ExperimentalSerializationApi::class)
    @KeepGeneratedSerializer
    @Serializable(with = Status.Serializer::class)
    enum class Status {
        @SerialName("active")
        @Json(name = "active")
        ACTIVE,

        UNKNOWN,
        ;

        object Serializer : FallbackEnumSerializer<Status>(generatedSerializer(), UNKNOWN)
    }
}