package com.tangem.grow.datasource.express

import com.google.common.truth.Truth.assertThat
import com.squareup.moshi.Moshi
import com.tangem.grow.datasource.express.models.response.ExchangeSentResponseBody
import org.junit.jupiter.api.Test

internal class ExchangeSentResponseBodyTest {

    private val adapter = Moshi.Builder().build().adapter(ExchangeSentResponseBody::class.java)

    @Test
    fun `GIVEN exchange-sent response WHEN parsed THEN id and status are read`() {
        // Arrange
        val json = """{"id":"2f6b1c0e-express-tx","status":"exchange-tx-sent"}"""

        // Act
        val actual = adapter.fromJson(json)

        // Assert
        assertThat(actual).isEqualTo(
            ExchangeSentResponseBody(id = "2f6b1c0e-express-tx", status = "exchange-tx-sent"),
        )
    }
}