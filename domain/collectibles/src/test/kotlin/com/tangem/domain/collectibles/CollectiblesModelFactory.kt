package com.tangem.domain.collectibles

import com.tangem.domain.collectibles.models.CollectibleBuybackOffer
import com.tangem.domain.collectibles.models.CollectibleGachaMachine
import com.tangem.domain.collectibles.models.CollectibleInventoryItem
import com.tangem.domain.collectibles.models.CollectibleImages
import com.tangem.domain.collectibles.models.CollectibleNft
import com.tangem.domain.collectibles.models.CollectibleGachaMachineCategories
import com.tangem.domain.models.wallet.UserWalletId
import java.math.BigDecimal
import java.time.Instant

internal object CollectiblesModelFactory {

    val userWalletId = UserWalletId("011")

    fun createInventoryItem(
        nftAddress: String = "nft_1",
        name: String? = "2002 Pokemon Neo Destiny Unown T",
        description: String? = null,
        cardName: String? = null,
        set: String? = null,
        year: String? = null,
        grade: CollectibleNft.Grade? = null,
        buybackExpiresAt: Instant? = null,
        hasBuyback: Boolean = buybackExpiresAt != null,
    ) = CollectibleInventoryItem(
        nft = CollectibleNft(
            nftAddress = nftAddress,
            type = CollectibleNft.Type.CARD,
            name = name,
            description = description,
            cardName = cardName,
            serialNumber = null,
            year = year,
            set = set,
            grade = grade,
            insuredValue = null,
            rarity = null,
            images = CollectibleImages(front = "front", back = "back", thumbnail = "thumbnail"),
        ),
        buybackOffer = if (hasBuyback) {
            CollectibleBuybackOffer(amount = BigDecimal("11.05"), expiresAt = buybackExpiresAt)
        } else {
            null
        },
    )

    fun createMachine(
        id: String = "uid",
        externalId: String = "pokemon_50",
        categoryId: String = "pokemons",
    ) = CollectibleGachaMachine(
        id = id,
        externalId = externalId,
        name = "Elite Pokémon Gacha Pack",
        shortName = "PKMN 50",
        price = BigDecimal("50"),
        fee = BigDecimal("200"),
        feeAmount = BigDecimal("100"),
        contains = 1,
        instantBuybackPercent = 85,
        lowThreshold = 50,
        odds = CollectibleGachaMachine.Odds(common = 80, uncommon = 15, rare = 4, epic = 1),
        tierRanges = CollectibleGachaMachine.TierRanges(
            common = CollectibleGachaMachine.TierRange(start = BigDecimal("30"), end = BigDecimal("60")),
            uncommon = CollectibleGachaMachine.TierRange(start = BigDecimal("60"), end = BigDecimal("110")),
            rare = CollectibleGachaMachine.TierRange(start = BigDecimal("110"), end = BigDecimal("250")),
            epic = CollectibleGachaMachine.TierRange(start = BigDecimal("250"), end = BigDecimal("5001")),
        ),
        stock = CollectibleGachaMachine.Stock(common = 1949, uncommon = 3225, rare = 2375, epic = 2628),
        expectedValue = BigDecimal("54.578583779326468"),
        imageUrl = "s3 url",
        categoryId = categoryId,
        revealAssets = null,
    )

    fun createCategories(
        categories: List<CollectibleGachaMachineCategories.MachineCategory> = listOf(createCategory()),
        totalMachinesQuantity: Int = 47,
    ) = CollectibleGachaMachineCategories(
        categories = categories,
        totalMachinesQuantity = totalMachinesQuantity,
    )

    fun createCategory(
        id: String = "pokemons",
        name: String = "Pokemons",
        machinesQuantity: Int = 10,
    ) = CollectibleGachaMachineCategories.MachineCategory(
        id = id,
        name = name,
        machinesQuantity = machinesQuantity,
    )
}