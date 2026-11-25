package com.tangem.features.collectibles.impl.machinedetails.model.converter

import com.google.common.truth.Truth.assertThat
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.format.bigdecimal.anyDecimals
import com.tangem.core.ui.format.bigdecimal.crypto
import com.tangem.core.ui.format.bigdecimal.format
import com.tangem.features.collectibles.impl.createMachine
import com.tangem.features.collectibles.impl.machinedetails.model.state.CollectiblesBuyButtonState
import com.tangem.features.collectibles.impl.machinedetails.ui.state.CollectiblesMachineDetailsUM.BuyButtonUM
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class CollectiblesBuyButtonConverterTest {

    private val converter = CollectiblesBuyButtonConverter(machine = createMachine(price = BigDecimal("50")))

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN a button state WHEN convert THEN the button matches it`(model: ConvertModel) {
        // Act
        val actual = converter.convert(model.state)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    data class ConvertModel(val state: CollectiblesBuyButtonState, val expected: BuyButtonUM)

    private fun provideTestModels() = listOf(
        ConvertModel(
            state = CollectiblesBuyButtonState.Ready,
            expected = BuyButtonUM(textRef = openText(), isEnabled = true, isLoading = false),
        ),
        ConvertModel(
            state = CollectiblesBuyButtonState.RelinkRequired,
            expected = BuyButtonUM(
                textRef = resourceReference(R.string.collectibles_machine_relink_button),
                isEnabled = false,
                isLoading = false,
            ),
        ),
    )

    private fun openText() = resourceReference(
        id = R.string.collectibles_machine_open_button,
        formatArgs = wrappedList(
            BigDecimal("50").format {
                crypto(symbol = "USDC", decimals = 6, ignoreSymbolPosition = true).anyDecimals(minDecimals = 0)
            },
        ),
    )
}