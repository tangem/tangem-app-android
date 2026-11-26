package com.tangem.features.polymarket.impl.placeprediction.model

import com.tangem.features.polymarket.impl.placeprediction.entity.SlippagePickerUM
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.math.BigDecimal

/** The slippage picker, whichever way it is shown: a step of the order screens or a sheet over the quick order. */
internal class PlacePredictionSlippagePicker(
    private val onConfirm: (BigDecimal) -> Unit,
    private val onClose: () -> Unit,
) : PlacePredictionSlippageIntents {

    val state: StateFlow<SlippagePickerUM>
        field = MutableStateFlow(SlippagePickerUM.empty())

    fun start(percent: BigDecimal) {
        state.value = SlippagePickerUM.of(value = percent.toPlainString())
    }

    override fun onSlippageValueChange(value: String) {
        state.value = SlippagePickerUM.of(value = value)
    }

    override fun onSlippagePresetClick(percent: BigDecimal) {
        onSlippageValueChange(value = percent.toPlainString())
    }

    override fun onSlippageConfirmClick() {
        val percent = state.value.acceptedPercent() ?: return

        onConfirm(percent)
        onClose()
    }

    override fun onBackClick() {
        onClose()
    }
}