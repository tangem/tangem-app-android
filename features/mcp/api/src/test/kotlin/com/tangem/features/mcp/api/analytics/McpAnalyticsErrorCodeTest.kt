package com.tangem.features.mcp.api.analytics

import com.google.common.truth.Truth.assertThat
import com.tangem.core.remote.response.ApiResponseError
import com.tangem.domain.mcp.models.McpWalletNotLinkedException
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.io.IOException

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class McpAnalyticsErrorCodeTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN error WHEN mapped THEN error code matches the spec`(model: ErrorCodeModel) {
        // Act
        val actual = McpAnalyticsErrorCode.of(model.error)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    private fun provideTestModels() = listOf(
        ErrorCodeModel(error = httpException(ApiResponseError.HttpException.Code.BAD_REQUEST), expected = "400"),
        ErrorCodeModel(error = httpException(ApiResponseError.HttpException.Code.FORBIDDEN), expected = "403"),
        ErrorCodeModel(error = httpException(ApiResponseError.HttpException.Code.NOT_FOUND), expected = "404"),
        ErrorCodeModel(
            error = httpException(ApiResponseError.HttpException.Code.INTERNAL_SERVER_ERROR),
            expected = "500",
        ),
        ErrorCodeModel(error = ApiResponseError.NetworkException(), expected = "network"),
        ErrorCodeModel(error = ApiResponseError.TimeoutException(), expected = "timeout"),
        ErrorCodeModel(error = ApiResponseError.UnknownException(IOException()), expected = "unknown"),
        ErrorCodeModel(error = IOException(), expected = "unknown"),
        ErrorCodeModel(error = McpWalletNotLinkedException(), expected = "403"),
    )

    private fun httpException(code: ApiResponseError.HttpException.Code) =
        ApiResponseError.HttpException(code = code, message = null, errorBody = null)

    data class ErrorCodeModel(val error: Throwable, val expected: String)
}