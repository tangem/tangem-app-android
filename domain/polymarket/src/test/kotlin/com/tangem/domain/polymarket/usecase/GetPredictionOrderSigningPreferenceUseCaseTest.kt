package com.tangem.domain.polymarket.usecase

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.polymarket.model.PredictionOrderSigningPreference
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class GetPredictionOrderSigningPreferenceUseCaseTest {

    private val useCase = GetPredictionOrderSigningPreferenceUseCase()

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN the confirmed button and the toggle WHEN invoke THEN picks the signer`(model: PreferenceModel) {
        // Act
        val actual = useCase(
            isSessionKeyConfirmed = model.isSessionKeyConfirmed,
            isFastOrdersEnabled = model.isFastOrdersEnabled,
        )

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    private fun provideTestModels() = listOf(
        PreferenceModel(
            isSessionKeyConfirmed = false,
            isFastOrdersEnabled = false,
            expected = PredictionOrderSigningPreference.OWNER_ONLY,
        ),
        PreferenceModel(
            isSessionKeyConfirmed = false,
            isFastOrdersEnabled = true,
            expected = PredictionOrderSigningPreference.OWNER_ONLY,
        ),
        PreferenceModel(
            isSessionKeyConfirmed = true,
            isFastOrdersEnabled = true,
            expected = PredictionOrderSigningPreference.SESSION_KEY_ONLY,
        ),
        PreferenceModel(isSessionKeyConfirmed = true, isFastOrdersEnabled = false, expected = null),
    )

    data class PreferenceModel(
        val isSessionKeyConfirmed: Boolean,
        val isFastOrdersEnabled: Boolean,
        val expected: PredictionOrderSigningPreference?,
    )
}