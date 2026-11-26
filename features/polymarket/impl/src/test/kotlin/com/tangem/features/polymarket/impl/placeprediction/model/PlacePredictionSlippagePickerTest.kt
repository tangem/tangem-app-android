package com.tangem.features.polymarket.impl.placeprediction.model

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test
import java.math.BigDecimal

internal class PlacePredictionSlippagePickerTest {

    private val confirmed = mutableListOf<BigDecimal>()
    private var closings = 0
    private val picker = PlacePredictionSlippagePicker(onConfirm = confirmed::add, onClose = { closings++ })

    @Test
    fun `GIVEN the slippage of the order WHEN start THEN the picker shows it ready to confirm`() {
        // Act
        picker.start(percent = BigDecimal("5"))

        // Assert
        assertThat(picker.state.value.value to picker.state.value.isConfirmEnabled).isEqualTo("5" to true)
        assertThat(closings).isEqualTo(0)
    }

    @Test
    fun `GIVEN a preset picked WHEN confirm THEN it is handed over once AND the picker closes`() {
        // Arrange
        picker.start(percent = BigDecimal("3"))
        picker.onSlippagePresetClick(percent = BigDecimal("15"))

        // Act
        picker.onSlippageConfirmClick()

        // Assert
        assertThat(confirmed).containsExactly(BigDecimal("15"))
        assertThat(closings).isEqualTo(1)
    }

    @Test
    fun `GIVEN a slippage out of range WHEN confirm THEN nothing is handed over AND the picker stays`() {
        // Arrange
        picker.start(percent = BigDecimal("3"))
        picker.onSlippageValueChange(value = "45")

        // Act
        picker.onSlippageConfirmClick()

        // Assert
        assertThat(confirmed).isEmpty()
        assertThat(closings).isEqualTo(0)
        assertThat(picker.state.value.error).isNotNull()
    }

    @Test
    fun `GIVEN a value typed WHEN back THEN the picker closes with nothing handed over AND starts clean next time`() {
        // Arrange
        picker.start(percent = BigDecimal("3"))
        picker.onSlippageValueChange(value = "20")

        // Act
        picker.onBackClick()
        picker.start(percent = BigDecimal("3"))

        // Assert
        assertThat(closings).isEqualTo(1)
        assertThat(confirmed).isEmpty()
        assertThat(picker.state.value.value).isEqualTo("3")
    }
}