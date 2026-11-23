package com.tangem.data.collectibles.converter

import com.tangem.blockchain.nft.models.NFTAsset
import com.tangem.data.collectibles.store.CollectiblesInventoryDTO.NFTAssetDto
import com.tangem.utils.converter.Converter

/**
 * Keeps what [CollectibleNftConverter] reads a Collector Crypt card from; blank attributes are dropped.
 * `null` for an asset that is not a Solana token, as the owner network holds no other.
 */
internal object NFTAssetDtoConverter : Converter<NFTAsset, NFTAssetDto?> {

    override fun convert(value: NFTAsset): NFTAssetDto? {
        val identifier = value.identifier as? NFTAsset.Identifier.Solana ?: return null

        return NFTAssetDto(
            nftAddress = identifier.tokenAddress,
            name = value.name,
            description = value.description,
            imageUrl = value.media?.imageUrl,
            traits = value.traits
                .filter { trait -> trait.value.isNotBlank() }
                .associate { trait -> trait.name to trait.value },
        )
    }
}