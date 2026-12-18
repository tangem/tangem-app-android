package com.tangem.domain.polymarket.model

import com.google.common.truth.Truth.assertThat
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class PredictionOrderSigningPreferenceTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN the confirmed button WHEN of THEN picks the signer`(model: PreferenceModel) {
        // Act
        val actual = PredictionOrderSigningPreference.of(
            isSessionKeyConfirmed = model.isSessionKeyConfirmed,
        )

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    private fun provideTestModels() = listOf(
        PreferenceModel(isSessionKeyConfirmed = false, expected = PredictionOrderSigningPreference.OWNER_ONLY),
        PreferenceModel(isSessionKeyConfirmed = true, expected = PredictionOrderSigningPreference.SESSION_KEY_ONLY),
    )

    data class PreferenceModel(
        val isSessionKeyConfirmed: Boolean,
        val expected: PredictionOrderSigningPreference,
    )
}