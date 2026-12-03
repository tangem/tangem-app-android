package com.tangem.common

import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.AppInstanceIdProvider
import com.tangem.test.core.ProvideTestModels
import io.mockk.mockk
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class TangemSiteUrlBuilderTest {

    private val builder = TangemSiteUrlBuilder(appInstanceIdProvider = mockk<AppInstanceIdProvider>())

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN promo codes WHEN getPromoCodesTag THEN each code is encoded and joined by a bare comma`(
        model: PromoCodesTagModel,
    ) {
        // Act
        val actual = builder.getPromoCodesTag(model.promoCodes)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    data class PromoCodesTagModel(val promoCodes: List<String>, val expected: String)

    private fun provideTestModels() = listOf(
        PromoCodesTagModel(promoCodes = emptyList(), expected = ""),
        PromoCodesTagModel(promoCodes = listOf("GG10"), expected = "promocode=GG10"),
        PromoCodesTagModel(promoCodes = listOf("Code_1.2-3"), expected = "promocode=Code_1.2-3"),
        PromoCodesTagModel(
            promoCodes = listOf("GG10", "SEEDLESS", "FREESHIP"),
            expected = "promocode=GG10,SEEDLESS,FREESHIP",
        ),
        PromoCodesTagModel(promoCodes = listOf("GG10", "GG10"), expected = "promocode=GG10,GG10"),
        PromoCodesTagModel(
            promoCodes = listOf("A&B+C,D E", "FREESHIP"),
            expected = "promocode=A%26B%2BC%2CD%20E,FREESHIP",
        ),
    )
}