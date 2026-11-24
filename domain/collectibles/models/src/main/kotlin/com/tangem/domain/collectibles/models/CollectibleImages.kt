package com.tangem.domain.collectibles.models

/**
 * A card's faces as the backend serves them. A face the provider lacks fails to load (404).
 *
 * @property front the front face for a full-screen card: the reward case, the details screen
 * @property back the back face for a full-screen card
 * @property thumbnail the front face for a tile, smaller than [front]
 */
data class CollectibleImages(
    val front: String,
    val back: String,
    val thumbnail: String,
)