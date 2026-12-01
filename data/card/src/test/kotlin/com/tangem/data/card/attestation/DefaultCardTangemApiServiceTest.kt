package com.tangem.data.card.attestation

import com.google.common.truth.Truth.assertThat
import com.tangem.core.remote.json.NetworkJsonFactory
import com.tangem.core.remote.response.ApiResponse
import com.tangem.core.remote.response.ApiResponseError
import com.tangem.core.remote.response.ApiResponseError.HttpException.Code
import com.tangem.operations.attestation.api.TangemApiResult
import com.tangem.operations.attestation.api.models.CardArtworks
import com.tangem.operations.attestation.api.models.CardVerificationInfo
import com.tangem.test.core.ProvideTestModels
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class DefaultCardTangemApiServiceTest {

    private val api: CardVerificationApi = mockk()

    private val service = DefaultCardTangemApiService(
        api = api,
        json = NetworkJsonFactory.create(),
        dispatchers = TestingCoroutineDispatcherProvider(),
    )

    @BeforeEach
    fun setup() {
        clearMocks(api)
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN backend response WHEN getCardVerificationInfo THEN mapped to the SDK result`(model: VerificationModel) =
        runTest {
            // Arrange
            coEvery { api.getCardVerificationInfo(CARD_ID, CARD_PUBLIC_KEY) } returns model.response

            // Act
            val actual = service.getCardVerificationInfo(CARD_ID, CARD_PUBLIC_KEY)

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

    @Test
    fun `GIVEN malformed body WHEN getCardVerificationInfo THEN failure`() = runTest {
        // Arrange
        coEvery { api.getCardVerificationInfo(CARD_ID, CARD_PUBLIC_KEY) } returns success("not json")

        // Act
        val actual = service.getCardVerificationInfo(CARD_ID, CARD_PUBLIC_KEY)

        // Assert
        assertThat(actual).isInstanceOf(TangemApiResult.Failure::class.java)
    }

    @Test
    fun `GIVEN artworks body WHEN getCardArtworks THEN all links mapped`() = runTest {
        // Arrange
        coEvery { api.getCardArtworks(CARD_ID, CARD_PUBLIC_KEY) } returns success(
            """{"image_small_url":"s","image_small_signature":"ss","image_large_url":"l","image_large_signature":"ls"}""",
        )

        // Act
        val actual = service.getCardArtworks(CARD_ID, CARD_PUBLIC_KEY)

        // Assert
        val expected = CardArtworks(
            imageSmallUrl = "s",
            imageSmallSignature = "ss",
            imageLargeUrl = "l",
            imageLargeSignature = "ls",
        )
        assertThat(actual).isEqualTo(TangemApiResult.Success(expected))
    }

    @Test
    fun `GIVEN artworks body without large image WHEN getCardArtworks THEN failure`() = runTest {
        // Arrange
        coEvery { api.getCardArtworks(CARD_ID, CARD_PUBLIC_KEY) } returns success(
            """{"image_small_url":"s","image_small_signature":"ss","image_large_signature":"ls"}""",
        )

        // Act
        val actual = service.getCardArtworks(CARD_ID, CARD_PUBLIC_KEY)

        // Assert
        assertThat(actual).isInstanceOf(TangemApiResult.Failure::class.java)
    }

    private fun provideTestModels(): List<VerificationModel> {
        val serverError = ApiResponseError.HttpException(Code.INTERNAL_SERVER_ERROR, message = null, errorBody = null)
        val networkError = ApiResponseError.NetworkException()

        return listOf(
            VerificationModel(
                name = "200 with certificates",
                response = success("""{"manufacturer_signature":"m","issuer_signature":"i"}"""),
                expected = TangemApiResult.Success(CardVerificationInfo(manufacturerSignature = "m", issuerSignature = "i")),
            ),
            VerificationModel(name = "200 with empty body", response = success(""), expected = TangemApiResult.NotFound),
            VerificationModel(name = "200 with blank body", response = success("  "), expected = TangemApiResult.NotFound),
            VerificationModel(name = "403", response = httpError(Code.FORBIDDEN), expected = TangemApiResult.NotFound),
            VerificationModel(name = "404", response = httpError(Code.NOT_FOUND), expected = TangemApiResult.NotFound),
            VerificationModel(name = "204", response = httpError(Code.NO_CONTENT), expected = TangemApiResult.NotFound),
            VerificationModel(
                name = "500",
                response = error(serverError),
                expected = TangemApiResult.Failure(serverError),
            ),
            VerificationModel(
                name = "network error",
                response = error(networkError),
                expected = TangemApiResult.Failure(networkError),
            ),
        )
    }

    private fun success(body: String): ApiResponse<ResponseBody> = ApiResponse.Success(body.toResponseBody())

    private fun httpError(code: Code): ApiResponse<ResponseBody> =
        error(ApiResponseError.HttpException(code, message = null, errorBody = null))

    // The Retrofit adapter hands an error out as the declared ApiResponse<T> the same way
    @Suppress("UNCHECKED_CAST")
    private fun error(cause: ApiResponseError): ApiResponse<ResponseBody> =
        ApiResponse.Error(cause) as ApiResponse<ResponseBody>

    internal data class VerificationModel(
        val name: String,
        val response: ApiResponse<ResponseBody>,
        val expected: TangemApiResult<CardVerificationInfo>,
    ) {
        override fun toString(): String = name
    }

    private companion object {
        const val CARD_ID = "card_id"
        const val CARD_PUBLIC_KEY = "010203"
    }
}