package com.tangem.data.collectibles.converter

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.data.collectibles.InventoryFactory.createAsset
import com.tangem.data.collectibles.InventoryFactory.createCollections
import com.tangem.data.collectibles.InventoryFactory.network
import com.tangem.domain.collectibles.models.CollectibleBuybackOffer
import com.tangem.domain.collectibles.models.CollectibleInventoryItem
import com.tangem.domain.collectibles.models.CollectiblesError
import com.tangem.domain.models.StatusSource
import com.tangem.domain.nft.models.NFTCollections
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class CollectibleInventoryConverterTest {

    private val offer = CollectibleBuybackOffer(amount = BigDecimal("11.05"), expiresAt = null)
    private val offered = createAsset(nftAddress = "offered")
    private val collected = createAsset(nftAddress = "collected")
    private val error = IllegalStateException("moralis")

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN collections state WHEN convert THEN inventory follows it`(model: ConvertModel) {
        // Act
        val actual = CollectibleInventoryConverter.convert(model.collections, offers = mapOf("offered" to offer))

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    data class ConvertModel(
        val description: String,
        val collections: List<NFTCollections>,
        val expected: Either<CollectiblesError, List<CollectibleInventoryItem>>?,
    ) {
        override fun toString() = description
    }

    private fun provideTestModels() = listOf(
        ConvertModel(
            description = "loaded: each card carries its offer",
            collections = createCollections(assets = listOf(offered, collected)),
            expected = listOf(
                CollectibleInventoryItem(nft = CollectibleNftConverter.convert(offered), buybackOffer = offer),
                CollectibleInventoryItem(nft = CollectibleNftConverter.convert(collected), buybackOffer = null),
            ).right(),
        ),
        ConvertModel(
            description = "neither cached nor loaded",
            collections = createCollections(assets = null, source = StatusSource.CACHE),
            expected = null,
        ),
        ConvertModel(
            description = "loaded and empty",
            collections = createCollections(assets = null, source = StatusSource.ACTUAL),
            expected = emptyList<CollectibleInventoryItem>().right(),
        ),
        ConvertModel(
            description = "collection without loaded cards",
            collections = createCollections(assets = emptyList()),
            expected = emptyList<CollectibleInventoryItem>().right(),
        ),
        ConvertModel(
            description = "load failed",
            collections = listOf(NFTCollections(network = network, content = NFTCollections.Content.Error(error))),
            expected = CollectiblesError.Api(error).left(),
        ),
        ConvertModel(
            description = "no network",
            collections = emptyList(),
            expected = emptyList<CollectibleInventoryItem>().right(),
        ),
    )
}