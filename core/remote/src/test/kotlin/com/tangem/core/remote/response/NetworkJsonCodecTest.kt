package com.tangem.core.remote.response

import com.google.common.truth.Truth.assertThat
import com.squareup.moshi.Json
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import com.tangem.core.remote.featuretoggles.NetworkFeatureToggles
import com.tangem.core.remote.json.NetworkJsonFactory
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import kotlin.reflect.KType
import kotlin.reflect.typeOf

internal class NetworkJsonCodecTest {

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Decode {

        @ParameterizedTest
        @MethodSource("provideTestModels")
        fun `GIVEN error body WHEN decode with either library THEN returns the DTO or null`(model: DecodeModel) {
            // Arrange
            val codec = createCodec(Toggles(isKotlinxSerializationEnabled = model.isKotlinx))

            // Act
            val actual = codec.decode<ErrorDto>(model.body)

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        @Test
        fun `GIVEN toggle switched after creation WHEN decode THEN keeps the library it was created with`() {
            // Arrange
            val toggles = Toggles(isKotlinxSerializationEnabled = true)
            val codec = createCodec(toggles)
            toggles.isKotlinxSerializationEnabled = false

            // Act
            val actual = codec.decode<ErrorDto>(body = """{"code":WALLET_NOT_AUTHORIZED}""")

            // Assert
            assertThat(actual).isEqualTo(ErrorDto(code = "WALLET_NOT_AUTHORIZED"))
        }

        private fun provideTestModels() = listOf(true, false).flatMap { isKotlinx ->
            listOf(
                DecodeModel(isKotlinx, """{"code":"WALLET_NOT_AUTHORIZED","extra":1}""", ErrorDto("WALLET_NOT_AUTHORIZED")),
                DecodeModel(isKotlinx, """{"error_code":"OTHER"}""", ErrorDto(code = null)),
                DecodeModel(isKotlinx, "<html>Bad gateway</html>", expected = null),
                DecodeModel(isKotlinx, "", expected = null),
            )
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Encode {

        @ParameterizedTest
        @MethodSource("provideTestModels")
        fun `GIVEN DTO WHEN encode THEN writes it with the library the toggle selects`(model: EncodeModel) {
            // Arrange
            val codec = createCodec(Toggles(isKotlinxSerializationEnabled = model.isKotlinx))

            // Act
            val actual = codec.encode(model.value, model.type)

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            EncodeModel(true, LibraryNamedDto("1"), typeOf<LibraryNamedDto>(), expected = """{"kotlinx_id":"1"}"""),
            EncodeModel(false, LibraryNamedDto("1"), typeOf<LibraryNamedDto>(), expected = """{"moshi_id":"1"}"""),
            EncodeModel(true, ErrorDto(code = null), typeOf<ErrorDto>(), expected = "{}"),
            EncodeModel(false, ErrorDto(code = null), typeOf<ErrorDto>(), expected = "{}"),
        )
    }

    private fun createCodec(toggles: NetworkFeatureToggles) = NetworkJsonCodec(
        moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build(),
        json = NetworkJsonFactory.create(),
        networkFeatureToggles = toggles,
    )

    private class Toggles(override var isKotlinxSerializationEnabled: Boolean) : NetworkFeatureToggles

    data class DecodeModel(val isKotlinx: Boolean, val body: String, val expected: ErrorDto?)

    data class EncodeModel(val isKotlinx: Boolean, val value: Any, val type: KType, val expected: String)

    @Serializable
    data class ErrorDto(@SerialName("code") @Json(name = "code") val code: String? = null)

    @Serializable
    data class LibraryNamedDto(@SerialName("kotlinx_id") @Json(name = "moshi_id") val id: String)
}