package com.tangem.data.collectibles

import com.tangem.domain.collectibles.models.CollectibleGachaMachine
import com.tangem.domain.collectibles.models.CollectibleGachaMachineNftsListConfig
import com.tangem.domain.collectibles.models.CollectibleGachaMachinesListConfig
import com.tangem.domain.collectibles.models.CollectibleNft
import com.tangem.domain.collectibles.models.CollectibleRarity
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.grow.datasource.collectibles.models.response.MachineCategoriesResponse
import com.tangem.grow.datasource.collectibles.models.response.MachineNftsResponse
import com.tangem.grow.datasource.collectibles.models.response.MachinesResponse
import com.tangem.grow.datasource.collectibles.models.response.model.CollectiblesNftDTO
import com.tangem.grow.datasource.collectibles.models.response.model.MachineCategoryDTO
import com.tangem.grow.datasource.collectibles.models.response.model.MachineDTO
import java.math.BigDecimal
import com.tangem.grow.datasource.collectibles.models.response.model.MachineDTO.MachineTierRangesDTO.MachineTierRangeDTO as TierRangeDTO

/**
 * Fixtures for the collectibles data tests.
 *

 * does, in whole currency units. The two are related by `MachineConverter`, so they take different literals
 * for the same pack: `5000` on the dto, `50.00` on the model.
 */
internal object MachineFactory {

    val userWalletId = UserWalletId("011")

    fun create(
        id: String = "uid",
        externalId: String = "pokemon_50",
        price: BigDecimal = BigDecimal("50.00"),
        expectedValue: BigDecimal = BigDecimal("54.85"),
        categoryId: String = "pokemons",
        contains: Int? = 1,
        imageUrl: String? = "s3 url",
        epicOdds: Int? = 1,
        epicStock: Int? = 2628,
        epicRange: CollectibleGachaMachine.TierRange? =
            CollectibleGachaMachine.TierRange(start = BigDecimal("250.00"), end = BigDecimal("5001.00")),
    ) = CollectibleGachaMachine(
        id = id,
        externalId = externalId,
        name = "Elite Pokémon Gacha Pack",
        shortName = "PKMN 50",
        price = price,
        fee = BigDecimal("2.00"),
        feeAmount = BigDecimal("1.00"),
        contains = contains,
        instantBuybackPercent = 85,
        lowThreshold = 50,
        odds = CollectibleGachaMachine.Odds(common = 80, uncommon = 15, rare = 4, epic = epicOdds),
        tierRanges = CollectibleGachaMachine.TierRanges(
            common = CollectibleGachaMachine.TierRange(start = BigDecimal("30.00"), end = BigDecimal("60.00")),
            uncommon = CollectibleGachaMachine.TierRange(start = BigDecimal("60.00"), end = BigDecimal("110.00")),
            rare = CollectibleGachaMachine.TierRange(start = BigDecimal("110.00"), end = BigDecimal("250.00")),
            epic = epicRange,
        ),
        stock = CollectibleGachaMachine.Stock(common = 1949, uncommon = 3225, rare = 2375, epic = epicStock),
        expectedValue = expectedValue,
        imageUrl = imageUrl,
        categoryId = categoryId,
        revealAssets = CollectibleGachaMachine.RevealAssets(
            lightVideoUrl = "light video url",
            darkVideoUrl = "dark video url",
            skipAudioUrl = "skip audio url",
        ),
    )

    fun createDto(
        id: String = "uid",
        externalId: String = "pokemon_50",
        price: BigDecimal = BigDecimal("5000"),
        expectedValue: BigDecimal = BigDecimal("5485"),
        categoryId: String = "pokemons",
        contains: Int? = 1,
        image: String? = "s3 url",
        createdAt: String = "2025-02-17 10:31:20.050 +0000",
        updatedAt: String = "2025-02-17 10:31:20.050 +0000",
        epicOdds: Int? = 1,
        epicStock: Int? = 2628,
        epicRange: TierRangeDTO? = TierRangeDTO(start = BigDecimal("25000"), end = BigDecimal("500100")),
        openPackMedia: MachineDTO.OpenPackMediaDTO? = MachineDTO.OpenPackMediaDTO(
            videoLight = "light video url",
            videoDark = "dark video url",
            skipAnimationAudio = "skip audio url",
        ),
    ) = MachineDTO(
        id = id,
        externalId = externalId,
        name = "Elite Pokémon Gacha Pack",
        shortName = "PKMN 50",
        price = price,
        fee = BigDecimal("200"),
        feeAmount = BigDecimal("100"),
        contains = contains,
        instantBuybackPercent = 85,
        lowThreshold = 50,
        odds = MachineDTO.MachineOddsDTO(common = 80, uncommon = 15, rare = 4, epic = epicOdds),
        tierRanges = MachineDTO.MachineTierRangesDTO(
            common = TierRangeDTO(start = BigDecimal("3000"), end = BigDecimal("6000")),
            uncommon = TierRangeDTO(start = BigDecimal("6000"), end = BigDecimal("11000")),
            rare = TierRangeDTO(start = BigDecimal("11000"), end = BigDecimal("25000")),
            epic = epicRange,
        ),
        stock = MachineDTO.MachineStockDTO(common = 1949, uncommon = 3225, rare = 2375, epic = epicStock),
        expectedValue = expectedValue,
        image = image,
        categoryId = categoryId,
        createdAt = createdAt,
        updatedAt = updatedAt,
        openPackMedia = openPackMedia,
    )

    fun createListConfig(categoryId: String? = null, search: String? = null) =
        CollectibleGachaMachinesListConfig(categoryId = categoryId, search = search)

    fun createCategoryDto(id: String = "pokemons", name: String = "Pokemons", machinesQuantity: Int = 10) =
        MachineCategoryDTO(id = id, name = name, machinesQuantity = machinesQuantity)

    fun createCategoriesResponse(
        categories: List<MachineCategoryDTO> = listOf(createCategoryDto()),
        totalMachinesQuantity: Int = 47,
    ) = MachineCategoriesResponse(categories = categories, totalMachinesQuantity = totalMachinesQuantity)

    fun createMachinesResponse(
        machines: List<MachineDTO> = listOf(createDto()),
        hasNext: Boolean = false,
        cursor: String? = null,
    ) = MachinesResponse(machines = machines, hasNext = hasNext, cursor = cursor)

    fun createNft(
        nftAddress: String = "GmnqDr9HsNd7o54YksNHrTQGGpFbY7w7aBugL3heUZhZ",
        year: String? = "2024",
        serialNumber: String? = "208",
        cardName: String? = "Raging Bolt EX",
        rarity: CollectibleRarity? = CollectibleRarity.RARE,
        grade: CollectibleNft.Grade? = CollectibleNft.Grade(
            company = "PSA",
            value = "10",
            label = "GEM MT 10",
            id = "12345678",
            gemrate = null,
        ),
        frontImageUrl: String? = "https://cdn.tangem.com/nft.png",
        backImageUrl: String? = "https://cdn.tangem.com/nft_back.png",
        insuredValue: BigDecimal? = BigDecimal("2.40"),
    ) = CollectibleNft(
        nftAddress = nftAddress,
        type = CollectibleNft.Type.CARD,
        name = null,
        description = null,
        cardName = cardName,
        serialNumber = serialNumber,
        year = year,
        set = null,
        grade = grade,
        insuredValue = insuredValue,
        rarity = rarity,
        frontImageUrl = frontImageUrl,
        backImageUrl = backImageUrl,
    )

    fun createNftDto(
        nftAddress: String = "GmnqDr9HsNd7o54YksNHrTQGGpFbY7w7aBugL3heUZhZ",
        gradingCompany: String? = "PSA",
        grade: String? = "GEM MT 10",
        gradeNum: String? = "10",
        gradingId: String? = "12345678",
        imageFront: String? = "https://cdn.tangem.com/nft.png",
        imageBack: String? = "https://cdn.tangem.com/nft_back.png",
        rarity: String? = "rare",
        year: String? = "2024",
        cardName: String? = "Raging Bolt EX",
        serialNumber: String? = "208",
        insuredValue: BigDecimal? = BigDecimal("240"),
    ) = CollectiblesNftDTO(
        nftAddress = nftAddress,
        gradingCompany = gradingCompany,
        grade = grade,
        gradeNum = gradeNum,
        gradingId = gradingId,
        imageFront = imageFront,
        imageBack = imageBack,
        rarity = rarity,
        year = year,
        cardName = cardName,
        serialNumber = serialNumber,
        insuredValue = insuredValue,
    )

    fun createNftsResponse(
        nfts: List<CollectiblesNftDTO> = listOf(createNftDto()),
        hasMore: Boolean = false,
        limit: Int = 50,
        nextCursor: String? = null,
    ) = MachineNftsResponse(nfts = nfts, hasMore = hasMore, limit = limit, nextCursor = nextCursor)

    fun createNftsListConfig(externalId: String = "pokemon_50") =
        CollectibleGachaMachineNftsListConfig(externalId = externalId)
}