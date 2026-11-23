package com.tangem.features.collectibles.impl.machinedetails.model.converter

import com.google.common.truth.Truth.assertThat
import com.tangem.core.ui.extensions.stringReference
import com.tangem.domain.collectibles.models.CollectibleNft
import com.tangem.features.collectibles.impl.createNft
import org.junit.jupiter.api.Test
import java.math.BigDecimal

internal class CollectiblesPrizeConverterTest {

    private val clickedAddresses = mutableListOf<String>()

    private val converter = CollectiblesPrizeConverter(onPrizeClick = { clickedAddresses += it })

    @Test
    fun `GIVEN a collectible WHEN its prize clicked THEN its mint address is passed on`() {
        // Arrange
        val nft = createNft(nftAddress = "mint_1")

        // Act
        converter.convert(nft).onClick()

        // Assert
        assertThat(clickedAddresses).containsExactly("mint_1")
    }

    @Test
    fun `GIVEN a graded collectible WHEN convert THEN the badge joins grader and grade`() {
        // Arrange
        val nft = createNft(grade = CollectibleNft.Grade(company = "PSA", value = "10", label = null, id = null, gemrate = null))

        // Act
        val actual = converter.convert(nft)

        // Assert
        assertThat(actual.grade).isEqualTo(stringReference("PSA10"))
    }

    @Test
    fun `GIVEN card details WHEN convert THEN the title is year, serial number and card name`() {
        // Arrange
        val nft = createNft(year = "2000", serialNumber = "236", cardName = "Tom Brady")

        // Act
        val actual = converter.convert(nft)

        // Assert
        assertThat(actual.title).isEqualTo(stringReference("2000 #236 Tom Brady"))
    }

    @Test
    fun `GIVEN an ungraded collectible WHEN convert THEN there is no badge`() {
        // Arrange
        val nft = createNft(grade = null)

        // Act
        val actual = converter.convert(nft)

        // Assert
        assertThat(actual.grade).isNull()
    }

    @Test
    fun `GIVEN an insured value WHEN convert THEN it is grouped and dropped of trailing zeros`() {
        // Arrange
        val nft = createNft(insuredValue = BigDecimal("4000"))

        // Act
        val actual = converter.convert(nft)

        // Assert
        assertThat(actual.value).isEqualTo(stringReference("$4,000"))
    }

    @Test
    fun `GIVEN no insured value WHEN convert THEN the value falls back to a dash`() {
        // Arrange
        val nft = createNft(insuredValue = null)

        // Act
        val actual = converter.convert(nft)

        // Assert
        assertThat(actual.value).isEqualTo(stringReference("—"))
    }
}