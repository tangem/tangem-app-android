package com.tangem.data.collectibles

import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.network.Network
import com.tangem.domain.nft.models.NFTAsset
import com.tangem.domain.nft.models.NFTCollection
import com.tangem.domain.nft.models.NFTCollections
import com.tangem.domain.nft.models.NFTSalePrice
import io.mockk.mockk

internal object InventoryFactory {

    val network: Network = mockk()

    fun createAsset(
        nftAddress: String = "nft_1",
        name: String? = "2002 Pokemon Neo Destiny Unown T",
        description: String? = "Moralis description",
        imageUrl: String? = "https://arweave.net/front",
        traits: Map<String, String> = emptyMap(),
    ): NFTAsset {
        val id = NFTAsset.Identifier.Solana(tokenAddress = nftAddress, tokenStandard = "MplCore")
        return NFTAsset(
            id = id,
            collectionId = NFTCollection.Identifier.Solana(collectionAddress = "collector_crypt"),
            network = network,
            contractType = "MplCore",
            owner = null,
            name = name,
            description = description,
            amount = null,
            decimals = null,
            salePrice = NFTSalePrice.Empty(id),
            rarity = null,
            media = NFTAsset.Media(animationUrl = null, imageUrl = imageUrl),
            traits = traits.map { (traitName, value) -> NFTAsset.Trait(name = traitName, value = value) },
            source = StatusSource.ACTUAL,
        )
    }

    fun createCollections(
        assets: List<NFTAsset>?,
        source: StatusSource = StatusSource.ACTUAL,
        count: Int = assets.orEmpty().size,
    ) = listOf(
        NFTCollections(
            network = network,
            content = NFTCollections.Content.Collections(
                collections = assets?.let {
                    listOf(
                        NFTCollection(
                            id = NFTCollection.Identifier.Solana(collectionAddress = "collector_crypt"),
                            network = network,
                            name = "Collector Crypt",
                            description = null,
                            logoUrl = null,
                            count = count,
                            assets = if (assets.isEmpty()) {
                                NFTCollection.Assets.Empty
                            } else {
                                NFTCollection.Assets.Value(items = assets, source = source)
                            },
                        ),
                    )
                },
                source = source,
            ),
        ),
    )
}