package com.tangem.data.collectibles

import com.tangem.data.collectibles.converter.CollectibleImagesFactory
import com.tangem.domain.collectibles.models.CollectibleImages
import com.tangem.utils.Provider

internal object ImagesFactory {

    private const val BASE_URL = "https://collectibles.test/"

    val imagesFactory = CollectibleImagesFactory(baseUrl = Provider { BASE_URL })

    fun createImages(nftAddress: String) = CollectibleImages(
        front = "${BASE_URL}api/v1/nft-metadata/$nftAddress/front?width=1024",
        back = "${BASE_URL}api/v1/nft-metadata/$nftAddress/back?width=1024",
        thumbnail = "${BASE_URL}api/v1/nft-metadata/$nftAddress/front?width=512",
    )
}