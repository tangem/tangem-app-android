package com.tangem.data.collectibles.converter

import com.google.common.truth.Truth.assertThat
import com.tangem.data.collectibles.ImagesFactory
import com.tangem.data.collectibles.InventoryFactory.createAssetDto
import com.tangem.domain.collectibles.models.CollectibleNft
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class CollectibleNftConverterTest {

    private val converter = CollectibleNftConverter(ImagesFactory.imagesFactory)

    @Test
    fun `GIVEN a Collector Crypt card WHEN convert THEN its attributes become the card`() {
        // Arrange
        val card = createAssetDto(traits = MORALIS_TRAITS)

        // Act
        val actual = converter.convert(card)

        // Assert
        val expected = CollectibleNft(
            nftAddress = "nft_1",
            type = CollectibleNft.Type.CARD,
            name = "2002 Pokemon Neo Destiny Unown T",
            description = "2002 Neo Destiny - Unlimited - English Unown T Common 88/105",
            cardName = "Unown T",
            serialNumber = "88/105",
            year = "2002",
            set = "Neo Destiny - Unlimited - English",
            grade = CollectibleNft.Grade(
                company = "CGC",
                value = "9",
                label = "MINT 9",
                id = "6165560022",
                gemrate = "g9",
            ),
            insuredValue = BigDecimal("13"),
            rarity = null,
            images = ImagesFactory.createImages(nftAddress = "nft_1"),
        )
        assertThat(actual).isEqualTo(expected)
    }

    @Test
    fun `GIVEN no attributes WHEN convert THEN the card keeps its name and Moralis description only`() {
        // Arrange
        val card = createAssetDto(traits = emptyMap())

        // Act
        val actual = converter.convert(card)

        // Assert
        val expected = CollectibleNft(
            nftAddress = "nft_1",
            type = CollectibleNft.Type.UNKNOWN,
            name = "2002 Pokemon Neo Destiny Unown T",
            description = "Moralis description",
            cardName = null,
            serialNumber = null,
            year = null,
            set = null,
            grade = null,
            insuredValue = null,
            rarity = null,
            images = ImagesFactory.createImages(nftAddress = "nft_1"),
        )
        assertThat(actual).isEqualTo(expected)
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN a type attribute WHEN convert THEN the type is mapped`(model: TypeModel) {
        // Arrange
        val card = createAssetDto(traits = mapOf("Type" to model.trait))

        // Act
        val actual = converter.convert(card).type

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    @Test
    fun `GIVEN a malformed insured value WHEN convert THEN it is dropped`() {
        // Arrange
        val card = createAssetDto(traits = mapOf("Insured Value" to "n/a"))

        // Act
        val actual = converter.convert(card).insuredValue

        // Assert
        assertThat(actual).isNull()
    }

    data class TypeModel(val trait: String, val expected: CollectibleNft.Type)

    private fun provideTestModels() = listOf(
        TypeModel(trait = "Card", expected = CollectibleNft.Type.CARD),
        TypeModel(trait = "sealed", expected = CollectibleNft.Type.SEALED),
        TypeModel(trait = "Booster", expected = CollectibleNft.Type.UNKNOWN),
    )

    private companion object {
        val MORALIS_TRAITS = mapOf(
            "Collector Crypt ID" to "2026071640C204450",
            "Serial Number" to "88/105",
            "Type" to "Card",
            "Year" to "2002",
            "Insured Value" to "13",
            "Grading ID" to "6165560022",
            "Grading Company" to "CGC",
            "The Grade" to "MINT 9",
            "GradeNum" to "9",
            "Set" to "Neo Destiny - Unlimited - English",
            "Gemrate Grade" to "g9",
            "Card Name" to "Unown T",
            "Description" to "2002 Neo Destiny - Unlimited - English Unown T Common 88/105",
        )
    }
}