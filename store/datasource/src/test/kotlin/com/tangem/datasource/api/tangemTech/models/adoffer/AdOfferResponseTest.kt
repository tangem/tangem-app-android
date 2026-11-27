package com.tangem.datasource.api.tangemTech.models.adoffer

import com.google.common.truth.Truth.assertThat
import com.squareup.moshi.Moshi
import org.junit.jupiter.api.Test

internal class AdOfferResponseTest {

    private val adapter = Moshi.Builder().build().adapter(AdOfferResponse::class.java)

    @Test
    fun `GIVEN offer json with an unknown field WHEN parsed THEN the offer fields are read`() {
        // Arrange
        val json = """
            {"key":"offer_tron_swap","language":"de","imageUrl":"https://cdn.tangem.com/offer.png",
            "title":"Swap on TRON","subtitle":"Zero fees","disclaimer":"Terms apply"}
        """.trimIndent()

        // Act
        val actual = adapter.fromJson(json)

        // Assert
        assertThat(actual).isEqualTo(response(disclaimer = "Terms apply"))
    }

    @Test
    fun `GIVEN offer json with null disclaimer WHEN parsed THEN disclaimer is null`() {
        // Arrange
        val json = """
            {"key":"offer_tron_swap","imageUrl":"https://cdn.tangem.com/offer.png",
            "title":"Swap on TRON","subtitle":"Zero fees","disclaimer":null}
        """.trimIndent()

        // Act
        val actual = adapter.fromJson(json)

        // Assert
        assertThat(actual).isEqualTo(response(disclaimer = null))
    }

    private fun response(disclaimer: String?) = AdOfferResponse(
        key = "offer_tron_swap",
        imageUrl = "https://cdn.tangem.com/offer.png",
        title = "Swap on TRON",
        subtitle = "Zero fees",
        disclaimer = disclaimer,
    )
}