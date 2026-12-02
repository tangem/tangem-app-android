package com.tangem.test.core.network

import com.google.common.truth.Truth.assertThat
import com.tangem.core.remote.response.ApiResponse
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import okhttp3.MediaType
import okhttp3.RequestBody
import okhttp3.ResponseBody
import okio.BufferedSink
import org.junit.jupiter.api.Test
import retrofit2.Call
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Query

internal class RetrofitApiContractTest {

    @Test
    fun `GIVEN api with serializable bodies and responses WHEN assert THEN it passes`() {
        // Act
        val error = runCatching { assertRetrofitApiSerializable(SerializableApi::class) }.exceptionOrNull()

        // Assert
        assertThat(error).isNull()
    }

    @Test
    fun `GIVEN api with a non-serializable response and body WHEN assert THEN both are reported`() {
        // Act
        val error = runCatching { assertRetrofitApiSerializable(BrokenApi::class) }.exceptionOrNull()

        // Assert
        assertThat(error).isInstanceOf(AssertionError::class.java)
        assertThat(error).hasMessageThat().contains("getPlain: ${PlainDto::class.java.name}")
        assertThat(error).hasMessageThat().contains("postPlain: ${PlainDto::class.java.name}")
        assertThat(error).hasMessageThat().doesNotContain("getSerializable")
    }

    private interface SerializableApi {

        @GET("item")
        suspend fun getItem(): ApiResponse<Dto>

        @GET("items")
        suspend fun getItems(@Query("limit") limit: Int): ApiResponse<List<Dto>>

        @POST("item")
        suspend fun postItem(@Body body: Dto): Response<Unit>

        @POST("ping")
        suspend fun ping(): ApiResponse<Unit>

        @GET("item")
        fun callItem(): Call<Dto>

        @GET("raw")
        suspend fun getRaw(): ResponseBody

        @POST("raw")
        suspend fun postRaw(@Body body: OneShotBody): ApiResponse<Dto>
    }

    private interface BrokenApi {

        @GET("item")
        suspend fun getSerializable(): ApiResponse<Dto>

        @GET("item")
        suspend fun getPlain(): ApiResponse<PlainDto>

        @POST("item")
        suspend fun postPlain(@Body body: PlainDto): ApiResponse<Unit>
    }

    @Serializable
    data class Dto(@SerialName("id") val id: String)

    data class PlainDto(val id: String)

    class OneShotBody : RequestBody() {

        override fun contentType(): MediaType? = null

        override fun writeTo(sink: BufferedSink) = Unit

        override fun isOneShot(): Boolean = true
    }
}