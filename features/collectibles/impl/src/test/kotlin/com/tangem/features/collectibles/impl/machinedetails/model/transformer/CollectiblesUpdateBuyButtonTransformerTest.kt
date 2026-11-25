package com.tangem.features.collectibles.impl.machinedetails.model.transformer

import com.google.common.truth.Truth.assertThat
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.features.collectibles.impl.createMachine
import com.tangem.features.collectibles.impl.machinedetails.model.state.CollectiblesBuyButtonState
import com.tangem.features.collectibles.impl.machinedetails.model.transformer.CollectiblesUpdateBuyButtonTransformer.Update
import com.tangem.features.collectibles.impl.machinedetails.ui.state.CollectiblesMachineDetailsUM
import com.tangem.features.collectibles.impl.machinedetails.ui.state.CollectiblesMachineDetailsUM.BuyButtonUM
import kotlinx.collections.immutable.persistentListOf
import org.junit.jupiter.api.Test

internal class CollectiblesUpdateBuyButtonTransformerTest {

    @Test
    fun `GIVEN an open button WHEN loading starts THEN only the spinner is turned on`() {
        // Arrange
        val transformer = CollectiblesUpdateBuyButtonTransformer(Update.Loading(isLoading = true))

        // Act
        val actual = transformer.transform(createContent(OPEN_BUTTON))

        // Assert
        assertThat(actual.buyButton()).isEqualTo(OPEN_BUTTON.copy(isLoading = true))
    }

    @Test
    fun `GIVEN a relink arrived during the region check WHEN loading stops THEN the relink button stays`() {
        // Arrange
        val loading = CollectiblesUpdateBuyButtonTransformer(Update.Loading(isLoading = true))
        val relink = CollectiblesUpdateBuyButtonTransformer(
            Update.Status(machine = createMachine(), state = CollectiblesBuyButtonState.RelinkRequired),
        )
        val loaded = CollectiblesUpdateBuyButtonTransformer(Update.Loading(isLoading = false))

        // Act
        val actual = loaded.transform(relink.transform(loading.transform(createContent(OPEN_BUTTON))))

        // Assert
        assertThat(actual.buyButton()).isEqualTo(
            BuyButtonUM(
                textRef = resourceReference(R.string.collectibles_machine_relink_button),
                isEnabled = false,
                isLoading = false,
            ),
        )
    }

    @Test
    fun `GIVEN the screen is loading WHEN transform THEN the state is left untouched`() {
        // Arrange
        val loading = CollectiblesMachineDetailsUM.Loading(onCloseClick = {})
        val transformer = CollectiblesUpdateBuyButtonTransformer(Update.Loading(isLoading = true))

        // Act
        val actual = transformer.transform(loading)

        // Assert
        assertThat(actual).isSameInstanceAs(loading)
    }

    private fun CollectiblesMachineDetailsUM.buyButton() = (this as CollectiblesMachineDetailsUM.Content).footer.buyButton

    private fun createContent(buyButton: BuyButtonUM) = CollectiblesMachineDetailsUM.Content(
        onCloseClick = {},
        title = stringReference("Elite pack"),
        imageUrl = null,
        tiers = persistentListOf(),
        details = persistentListOf(),
        prizePool = CollectiblesMachineDetailsUM.PrizePoolUM.Loading,
        footer = CollectiblesMachineDetailsUM.FooterUM(
            isTurboEnabled = false,
            onTurboCheckedChange = {},
            onTurboInfoClick = {},
            expectedValue = stringReference("$53.95"),
            buyButton = buyButton,
            onBuyClick = {},
        ),
    )

    private companion object {
        val OPEN_BUTTON = BuyButtonUM(textRef = stringReference("Open for 50 USDC"), isEnabled = true, isLoading = false)
    }
}