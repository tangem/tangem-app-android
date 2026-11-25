package com.tangem.data.collectibles.converter

import com.tangem.domain.collectibles.models.CollectibleImages
import com.tangem.utils.Provider

/**
 * Card image links on the collectibles backend, which redirects them to the provider's CDN.
 * Widths are fixed so that the preload and the screen hit the same cached file.
 */
internal class CollectibleImagesFactory(private val baseUrl: Provider<String>) {

    fun create(nftAddress: String): CollectibleImages = CollectibleImages(
        front = url(nftAddress = nftAddress, face = FRONT, width = CARD_WIDTH),
        back = url(nftAddress = nftAddress, face = BACK, width = CARD_WIDTH),
        thumbnail = url(nftAddress = nftAddress, face = FRONT, width = THUMBNAIL_WIDTH),
    )

    private fun url(nftAddress: String, face: String, width: Int): String =
        "${baseUrl()}api/v1/nft-metadata/$nftAddress/$face?width=$width"

    private companion object {
        const val FRONT = "front"
        const val BACK = "back"
        const val CARD_WIDTH = 1024
        const val THUMBNAIL_WIDTH = 512
    }
}