@file:RemoveWithToggle("AND_20241_KOTLINX_NETWORK_ENABLED")

package com.tangem.test.core.network

import com.google.common.truth.Truth.assertThat
import com.squareup.moshi.Json
import com.tangem.core.remote.json.FallbackEnumSerializer
import com.tangem.core.remote.json.SerializeNullsSerializer
import com.tangem.core.remote.moshi.NetworkMoshiConfigurer
import com.tangem.core.remote.moshi.UnknownEnumMoshiAdapter
import com.tangem.datasource.utils.SerializeNulls
import com.tangem.utils.annotations.RemoveWithToggle
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KeepGeneratedSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import org.junit.jupiter.api.Test

internal class NetworkSerializationParityTest {

    private val statusFallbackConfigurer = NetworkMoshiConfigurer { builder ->
        builder.add(Status::class.java, UnknownEnumMoshiAdapter.create(Status::class.java, Status.UNKNOWN).nullSafe())
    }

    @Test
    fun `GIVEN DTO annotated for both libraries WHEN assert decoding THEN returns the decoded value`() {
        // Act
        val actual = assertDecodesLikeMoshi<Item>(payload = """{"item_id":"1","note":null,"extra":true}""")

        // Assert
        assertThat(actual).isEqualTo(Item(id = "1", note = null))
    }

    @Test
    fun `GIVEN serial name that differs from the Moshi name WHEN assert decoding THEN it fails`() {
        // Act
        val error = runCatching { assertDecodesLikeMoshi<MismatchedItem>(payload = """{"id":"1","itemId":"2"}""") }
            .exceptionOrNull()

        // Assert
        assertThat(error).isInstanceOf(AssertionError::class.java)
    }

    @Test
    fun `GIVEN unknown enum value and stream configurer WHEN assert decoding THEN both fall back`() {
        // Act
        val actual = assertDecodesLikeMoshi<List<Status>>(
            payload = """["active","paused"]""",
            moshi = legacyNetworkMoshi(statusFallbackConfigurer),
        )

        // Assert
        assertThat(actual).containsExactly(Status.ACTIVE, Status.UNKNOWN).inOrder()
    }

    @Test
    fun `GIVEN payload both decode WHEN assert decoding fails THEN it fails`() {
        // Act
        val error = runCatching { assertFailsToDecodeLikeMoshi<Item>(payload = """{"item_id":1}""") }
            .exceptionOrNull()

        // Assert
        assertThat(error).isInstanceOf(AssertionError::class.java)
    }

    @Test
    fun `GIVEN payload both reject WHEN assert decoding fails THEN it passes`() {
        // Act
        val error = runCatching { assertFailsToDecodeLikeMoshi<Item>(payload = """{"note":"n"}""") }.exceptionOrNull()

        // Assert
        assertThat(error).isNull()
    }

    @Test
    fun `GIVEN class that serializes nulls WHEN assert encoding THEN nulls are written by both`() {
        // Act
        val error = runCatching { assertEncodesLikeMoshi(NullsRequest(id = "1", name = null)) }.exceptionOrNull()

        // Assert
        assertThat(error).isNull()
    }

    @Test
    fun `GIVEN class that serializes nulls only in Moshi WHEN assert encoding THEN it fails`() {
        // Act
        val error = runCatching { assertEncodesLikeMoshi(MoshiOnlyNullsRequest(id = "1", name = null)) }
            .exceptionOrNull()

        // Assert
        assertThat(error).isInstanceOf(AssertionError::class.java)
    }

    @Serializable
    data class Item(
        @SerialName("item_id") @Json(name = "item_id") val id: String,
        @SerialName("note") @Json(name = "note") val note: String?,
    )

    @Serializable
    data class MismatchedItem(
        @SerialName("id") @Json(name = "itemId") val id: String,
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

    @SerializeNulls
    @OptIn(ExperimentalSerializationApi::class)
    @KeepGeneratedSerializer
    @Serializable(with = NullsRequest.Serializer::class)
    data class NullsRequest(
        @SerialName("id") @Json(name = "id") val id: String,
        @SerialName("name") @Json(name = "name") val name: String?,
    ) {

        object Serializer : SerializeNullsSerializer<NullsRequest>(generatedSerializer())
    }

    @SerializeNulls
    @Serializable
    data class MoshiOnlyNullsRequest(
        @SerialName("id") @Json(name = "id") val id: String,
        @SerialName("name") @Json(name = "name") val name: String?,
    )
}