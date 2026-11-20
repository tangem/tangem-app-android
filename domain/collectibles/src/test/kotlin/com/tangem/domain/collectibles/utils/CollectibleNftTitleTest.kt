package com.tangem.domain.collectibles.utils

import com.google.common.truth.Truth.assertThat
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class CollectibleNftTitleTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN card attributes WHEN create title THEN it is year number and card name`(model: TitleModel) {
        // Act
        val actual = createCollectibleNftTitle(
            year = model.year,
            serialNumber = model.serialNumber,
            cardName = model.cardName,
        )

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    data class TitleModel(
        val year: String? = null,
        val serialNumber: String? = null,
        val cardName: String? = null,
        val expected: String,
    )

    private fun provideTestModels() = listOf(
        TitleModel(year = "2002", serialNumber = "88/105", cardName = "Unown T", expected = "2002 #88/105 Unown T"),
        TitleModel(year = "2002", serialNumber = "88/105", expected = "2002 #88/105"),
        TitleModel(serialNumber = "236", cardName = "Tom Brady", expected = "#236 Tom Brady"),
        TitleModel(year = "2000", cardName = "Tom Brady", expected = "2000 Tom Brady"),
        TitleModel(expected = ""),
    )
}