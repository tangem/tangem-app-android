package com.tangem.data.collectibles.converter

import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.nft.models.NFTAsset
import com.tangem.data.collectibles.InventoryFactory.createAsset
import com.tangem.data.collectibles.InventoryFactory.createAssetDto
import org.junit.jupiter.api.Test

internal class NFTAssetDtoConverterTest {

    @Test
    fun `GIVEN a Solana asset WHEN convert THEN it keeps its address, media and filled attributes`() {
        // Arrange
        val asset = createAsset(nftAddress = "nft_7", traits = mapOf("Card Name" to "Unown T", "Set" to " "))

        // Act
        val actual = NFTAssetDtoConverter.convert(asset)

        // Assert
        assertThat(actual).isEqualTo(createAssetDto(nftAddress = "nft_7", traits = mapOf("Card Name" to "Unown T")))
    }

    @Test
    fun `GIVEN an asset that is not a Solana token WHEN convert THEN it is skipped`() {
        // Arrange
        val asset = createAsset().copy(identifier = NFTAsset.Identifier.TON(tokenAddress = "ton_nft"))

        // Act
        val actual = NFTAssetDtoConverter.convert(asset)

        // Assert
        assertThat(actual).isNull()
    }
}