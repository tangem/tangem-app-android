package com.tangem.core.remote.response

import com.google.common.truth.Truth.assertThat
import com.squareup.moshi.Json
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import com.tangem.core.remote.featuretoggles.NetworkFeatureToggles
import com.tangem.core.remote.json.NetworkJsonFactory
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class NetworkErrorBodyDecoderTest {

    @ParameterizedTest
    @MethodSource("provideTestModels")
    fun `GIVEN error body WHEN decode with either library THEN returns the DTO or null`(model: DecodeModel) {
        // Arrange
        val decoder = NetworkErrorBodyDecoder(
            moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build(),
            json = NetworkJsonFactory.create(),
            networkFeatureToggles = object : NetworkFeatureToggles {
                override val isKotlinxSerializationEnabled: Boolean = model.isKotlinx
            },
        )

        // Act
        val actual = decoder.decode<ErrorDto>(model.body)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    private fun provideTestModels() = listOf(true, false).flatMap { isKotlinx ->
        listOf(
            DecodeModel(isKotlinx, """{"code":"WALLET_NOT_AUTHORIZED","extra":1}""", ErrorDto("WALLET_NOT_AUTHORIZED")),
            DecodeModel(isKotlinx, """{"error_code":"OTHER"}""", ErrorDto(code = null)),
            DecodeModel(isKotlinx, "<html>Bad gateway</html>", expected = null),
            DecodeModel(isKotlinx, "", expected = null),
        )
    }

    data class DecodeModel(val isKotlinx: Boolean, val body: String, val expected: ErrorDto?)

    @Serializable
    data class ErrorDto(@SerialName("code") @Json(name = "code") val code: String? = null)
}