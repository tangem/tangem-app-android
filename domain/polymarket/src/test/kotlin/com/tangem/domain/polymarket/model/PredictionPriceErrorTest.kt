package com.tangem.domain.polymarket.model

import com.google.common.truth.Truth.assertThat
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class PredictionPriceErrorTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN price error WHEN isFinal THEN only closed market and refused asset are final`(model: IsFinalModel) {
        // Act
        val actual = model.error.isFinal

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    internal data class IsFinalModel(val error: PredictionPriceError, val expected: Boolean)

    private fun provideTestModels() = listOf(
        IsFinalModel(error = PredictionPriceError.MarketClosed, expected = true),
        IsFinalModel(error = PredictionPriceError.InvalidAsset, expected = true),
        IsFinalModel(error = PredictionPriceError.EmptyBook, expected = false),
        IsFinalModel(error = PredictionPriceError.Network, expected = false),
        IsFinalModel(error = PredictionPriceError.Unknown(httpCode = 500, detail = "server"), expected = false),
        IsFinalModel(error = PredictionPriceError.Unknown(httpCode = null, detail = null), expected = false),
    )
}