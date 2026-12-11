package com.tangem.features.collectibles.impl.main.model.converter

import com.google.common.truth.Truth.assertThat
import com.tangem.core.ui.ds2.glowring.TangemGlowRing
import com.tangem.domain.collectibles.models.CollectiblePendingPack
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class CollectiblesPendingPacksConverterTest {

    private val converter = CollectiblesPendingPacksConverter(
        onOpenPackClick = {},
        onGetAssistanceClick = {},
        onCloseClick = {},
    )

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN a pending pack WHEN convert THEN the banner glows in the color of its status`(model: VariantModel) {
        // Act
        val actual = converter.convert(listOf(model.pack)).single().glow

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    internal data class VariantModel(val pack: CollectiblePendingPack, val expected: TangemGlowRing.Variant)

    private fun provideTestModels() = listOf(
        VariantModel(
            pack = CollectiblePendingPack.PaymentInProgress(txId = TX_ID),
            expected = TangemGlowRing.Variant.Info,
        ),
        VariantModel(
            pack = CollectiblePendingPack.ReadyToOpen(txId = TX_ID, machineId = "pokemon_50", isTurboModeEnabled = false),
            expected = TangemGlowRing.Variant.Warning,
        ),
        VariantModel(
            pack = CollectiblePendingPack.OpenFailed(txId = TX_ID),
            expected = TangemGlowRing.Variant.Error,
        ),
        VariantModel(
            pack = CollectiblePendingPack.Refunding(txId = TX_ID),
            expected = TangemGlowRing.Variant.Info,
        ),
    )

    private companion object {
        const val TX_ID = "tx"
    }
}