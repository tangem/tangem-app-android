package com.tangem.core.ui.ds2.button

import androidx.compose.ui.unit.Constraints
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class TangemButtonLabelWidthTest {

    @ParameterizedTest
    @MethodSource("provideTestModels")
    fun `GIVEN button width and icons WHEN label width computed THEN label takes what the icons leave`(
        model: LabelWidthModel,
    ) {
        // Act
        val actual = labelMaxWidth(
            maxWidth = model.maxWidth,
            hasBoundedWidth = model.hasBoundedWidth,
            iconsWidth = model.iconsWidth,
        )

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    private fun provideTestModels() = listOf(
        LabelWidthModel(maxWidth = 300, hasBoundedWidth = true, iconsWidth = 40, expected = 260),
        LabelWidthModel(maxWidth = 30, hasBoundedWidth = true, iconsWidth = 40, expected = 0),
        LabelWidthModel(
            maxWidth = Constraints.Infinity,
            hasBoundedWidth = false,
            iconsWidth = 40,
            expected = Constraints.Infinity,
        ),
    )

    data class LabelWidthModel(
        val maxWidth: Int,
        val hasBoundedWidth: Boolean,
        val iconsWidth: Int,
        val expected: Int,
    )
}