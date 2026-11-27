package com.tangem.store.features.adoffer.impl

import com.google.common.truth.Truth.assertThat
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class AdOfferKeyTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN deep link value WHEN from THEN only the offer key format is accepted`(model: FromModel) {
        // Act
        val actual = AdOfferKey.from(model.value)?.value

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    private fun provideTestModels() = listOf(
        accepted("offer_tron_swap"),
        accepted("offer_A-1_b"),
        accepted("offer_a"),
        accepted("offer__"),
        rejected(null),
        rejected(""),
        rejected("offer_"),
        rejected("OFFER_tron"),
        rejected("offertron"),
        rejected("tpay_for_harvard"),
        rejected("referral"),
        rejected("offer_tron swap"),
        rejected("offer_tron@swap"),
        rejected("offer_tron.swap"),
        rejected("offer_a/b"),
        rejected("offer_трон"),
        rejected("offer_é"),
        rejected("offer_١"),
        rejected(" offer_tron"),
        rejected("offer_tron "),
        rejected("offer_tron\n"),
        rejected("tangem://marketing?deep_link_value=offer_tron"),
    )

    private fun accepted(value: String) = FromModel(value = value, expected = value)

    private fun rejected(value: String?) = FromModel(value = value, expected = null)

    data class FromModel(val value: String?, val expected: String?)
}