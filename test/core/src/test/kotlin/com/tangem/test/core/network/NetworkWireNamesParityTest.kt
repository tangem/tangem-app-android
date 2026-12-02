@file:RemoveWithToggle("AND_20241_KOTLINX_NETWORK_ENABLED")

package com.tangem.test.core.network

import com.google.common.truth.Truth.assertThat
import com.squareup.moshi.Json
import com.tangem.core.remote.json.FallbackEnumSerializer
import com.tangem.core.remote.response.ApiResponse
import com.tangem.test.core.ProvideTestModels
import com.tangem.utils.annotations.RemoveWithToggle
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KeepGeneratedSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import kotlin.reflect.KClass

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class NetworkWireNamesParityTest {

    @Test
    fun `GIVEN DTOs annotated with the same names WHEN assert wire names THEN it passes`() {
        // Act
        val error = runCatching { assertWireNamesLikeMoshi(MatchingApi::class) }.exceptionOrNull()

        // Assert
        assertThat(error).isNull()
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN a Moshi name without the serial name WHEN assert wire names THEN it names the class`(
        model: MismatchModel,
    ) {
        // Act
        val error = runCatching { assertWireNamesLikeMoshi(model.api) }.exceptionOrNull()

        // Assert
        assertThat(error).isInstanceOf(AssertionError::class.java)
        assertThat(error).hasMessageThat().contains(requireNotNull(model.mismatched.qualifiedName))
    }

    private fun provideTestModels() = listOf(
        MismatchModel(api = PropertyMismatchApi::class, mismatched = MismatchedItem::class),
        MismatchModel(api = EnumMismatchApi::class, mismatched = PlainStatus::class),
        MismatchModel(api = FallbackEnumMismatchApi::class, mismatched = MismatchedStatus::class),
    )

    data class MismatchModel(val api: KClass<*>, val mismatched: KClass<*>)

    interface MatchingApi {
        @POST("items")
        suspend fun save(@Body body: List<Item>): ApiResponse<Envelope<Map<String, Status>>>
    }

    interface PropertyMismatchApi {
        @GET("items")
        suspend fun get(): ApiResponse<Envelope<List<MismatchedItem>>>
    }

    interface EnumMismatchApi {
        @GET("items")
        suspend fun get(): Response<Envelope<PlainStatus?>>
    }

    interface FallbackEnumMismatchApi {
        @GET("items")
        suspend fun get(): Envelope<MismatchedStatus>
    }

    @Serializable
    data class Envelope<T>(
        @SerialName("result") @Json(name = "result") val data: T,
    )

    @Serializable
    data class Item(
        @SerialName("item_id") @Json(name = "item_id") val id: String,
        val note: String?,
    )

    @Serializable
    data class MismatchedItem(
        @Json(name = "item_id") val id: String,
    )

    enum class PlainStatus {
        @Json(name = "active")
        ACTIVE,
    }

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

    @OptIn(ExperimentalSerializationApi::class)
    @KeepGeneratedSerializer
    @Serializable(with = MismatchedStatus.Serializer::class)
    enum class MismatchedStatus {
        @Json(name = "active")
        ACTIVE,

        UNKNOWN,
        ;

        object Serializer : FallbackEnumSerializer<MismatchedStatus>(generatedSerializer(), UNKNOWN)
    }
}