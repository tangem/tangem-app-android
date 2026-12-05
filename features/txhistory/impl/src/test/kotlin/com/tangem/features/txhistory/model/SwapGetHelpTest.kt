package com.tangem.features.txhistory.model

import com.google.common.truth.Truth.assertThat
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.domain.txhistory.model.ExpressTx
import com.tangem.domain.txhistory.model.TxHistoryInfo
import com.tangem.features.txhistory.entity.TxHistoryDetailsUM
import com.tangem.features.txhistory.impl.R
import com.tangem.test.core.ProvideTestModels
import io.mockk.mockk
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class SwapGetHelpTest {

    private val swap: ExpressTx.Swap = mockk()
    private val onramp: ExpressTx.Onramp = mockk()
    private val twoAssets = TxHistoryDetailsUM.TwoAssets(header = mockk(), isBalanceHidden = false)
    private val singleAsset: TxHistoryDetailsUM.SingleAsset = mockk()

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN no get help conditions met WHEN withSwapGetHelp THEN details unchanged`(model: UnchangedModel) {
        // Act
        val actual = model.details.withSwapGetHelp(txInfo = model.txInfo, isEnabled = model.isEnabled, onClick = {})

        // Assert
        assertThat(actual).isSameInstanceAs(model.details)
    }

    private fun provideTestModels() = listOf(
        UnchangedModel(name = "toggle off, swap", isEnabled = false, txInfo = swap, details = twoAssets),
        UnchangedModel(name = "toggle on, onramp", isEnabled = true, txInfo = onramp, details = twoAssets),
        UnchangedModel(name = "toggle on, single asset layout", isEnabled = true, txInfo = swap, details = singleAsset),
    )

    @Test
    fun `GIVEN toggle on and swap WHEN withSwapGetHelp THEN get help button added and opens chat for the swap`() {
        // Arrange
        val opened = mutableListOf<ExpressTx.Swap>()

        // Act
        val actual = twoAssets.withSwapGetHelp(txInfo = swap, isEnabled = true, onClick = { opened += it })

        // Assert
        val button = (actual as TxHistoryDetailsUM.TwoAssets).getHelpButton
        assertThat(button?.text).isEqualTo(resourceReference(R.string.tx_history_details_get_help_button))
        assertThat(actual.copy(getHelpButton = null)).isEqualTo(twoAssets)
        button?.onClick?.invoke()
        assertThat(opened).containsExactly(swap)
    }

    data class UnchangedModel(
        val name: String,
        val isEnabled: Boolean,
        val txInfo: TxHistoryInfo,
        val details: TxHistoryDetailsUM,
    ) {
        override fun toString(): String = name
    }
}