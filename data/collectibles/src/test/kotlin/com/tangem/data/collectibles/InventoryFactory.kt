package com.tangem.data.collectibles

import com.tangem.blockchain.nft.models.NFTAsset
import com.tangem.blockchain.nft.models.NFTCollection
import com.tangem.data.collectibles.store.CollectiblesInventoryDTO.NFTAssetDto
import com.tangem.domain.models.network.Network
import io.mockk.mockk

internal object InventoryFactory {

    val network: Network = mockk()

    private val collectionId = NFTCollection.Identifier.Solana(collectionAddress = "collector_crypt")

    fun createAsset(
        nftAddress: String = "nft_1",
        name: String? = "2002 Pokemon Neo Destiny Unown T",
        description: String? = "Moralis description",
        imageUrl: String? = "https://arweave.net/front",
        traits: Map<String, String> = emptyMap(),
    ) = NFTAsset(
        identifier = NFTAsset.Identifier.Solana(tokenAddress = nftAddress, tokenStandard = "MplCore"),
        collectionIdentifier = collectionId,
        blockchainId = "solana",
        contractType = "MplCore",
        owner = null,
        name = name,
        description = description,
        amount = null,
        decimals = null,
        salePrice = null,
        rarity = null,
        media = NFTAsset.Media(animationUrl = null, imageUrl = imageUrl),
        traits = traits.map { (traitName, value) -> NFTAsset.Trait(name = traitName, value = value) },
    )

    fun createAssetDto(
        nftAddress: String = "nft_1",
        name: String? = "2002 Pokemon Neo Destiny Unown T",
        description: String? = "Moralis description",
        imageUrl: String? = "https://arweave.net/front",
        traits: Map<String, String> = emptyMap(),
    ) = NFTAssetDto(
        nftAddress = nftAddress,
        name = name,
        description = description,
        imageUrl = imageUrl,
        traits = traits,
    )

    fun createCollections(assets: List<NFTAsset>) = listOf(
        NFTCollection(
            identifier = collectionId,
            blockchainId = "solana",
            name = "Collector Crypt",
            description = null,
            logoUrl = null,
            count = assets.size,
            assets = assets,
        ),
    )
}