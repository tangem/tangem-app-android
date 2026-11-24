package com.tangem.features.collectibles.impl

import com.tangem.domain.collectibles.CollectibleGachaMachineNftsBatchListState
import com.tangem.domain.collectibles.CollectibleGachaMachinesBatchListState
import com.tangem.domain.collectibles.models.CollectibleBuybackOffer
import com.tangem.domain.collectibles.models.CollectibleGachaMachine
import com.tangem.domain.collectibles.models.CollectibleGachaMachineCategories
import com.tangem.domain.collectibles.models.CollectibleGachaMachinesBatch
import com.tangem.domain.collectibles.models.CollectibleInventoryItem
import com.tangem.domain.collectibles.models.CollectibleNft
import com.tangem.domain.collectibles.models.CollectibleRarity
import com.tangem.domain.collectibles.models.OpenedCollectiblePack
import com.tangem.pagination.Batch
import com.tangem.pagination.PaginationStatus
import java.math.BigDecimal

/**
 * Fixtures for the discovery tests. Every argument is defaulted, so a test overrides only the fields it is
 * about — [CollectibleGachaMachine] alone has sixteen of them.
 */
internal fun createMachine(
    id: String = "machine_1",
    externalId: String = "pokemon_1",
    name: String = "Pokemon Legendary Collection",
    shortName: String = "Pokemon",
    price: BigDecimal = BigDecimal("10.00"),
    fee: BigDecimal = BigDecimal("0.05"),
    feeAmount: BigDecimal = BigDecimal("0.50"),
    contains: Int? = 3,
    instantBuybackPercent: Int = 0,
    lowThreshold: Int = 5,
    odds: CollectibleGachaMachine.Odds = createOdds(),
    tierRanges: CollectibleGachaMachine.TierRanges = createTierRanges(),
    stock: CollectibleGachaMachine.Stock = createStock(),
    expectedValue: BigDecimal = BigDecimal("12.00"),
    imageUrl: String? = "https://tangem.com/pack.png",
    categoryId: String = "sports",
    revealAssets: CollectibleGachaMachine.RevealAssets? = null,
): CollectibleGachaMachine = CollectibleGachaMachine(
    id = id,
    externalId = externalId,
    name = name,
    shortName = shortName,
    price = price,
    fee = fee,
    feeAmount = feeAmount,
    contains = contains,
    instantBuybackPercent = instantBuybackPercent,
    lowThreshold = lowThreshold,
    odds = odds,
    tierRanges = tierRanges,
    stock = stock,
    expectedValue = expectedValue,
    imageUrl = imageUrl,
    categoryId = categoryId,
    revealAssets = revealAssets,
)

internal fun createOdds(
    common: Int = 70,
    uncommon: Int = 20,
    rare: Int = 9,
    epic: Int? = 1,
): CollectibleGachaMachine.Odds = CollectibleGachaMachine.Odds(
    common = common,
    uncommon = uncommon,
    rare = rare,
    epic = epic,
)

internal fun createStock(
    common: Int = 100,
    uncommon: Int = 50,
    rare: Int = 10,
    epic: Int? = 1,
): CollectibleGachaMachine.Stock = CollectibleGachaMachine.Stock(
    common = common,
    uncommon = uncommon,
    rare = rare,
    epic = epic,
)

internal fun createTierRanges(
    common: CollectibleGachaMachine.TierRange = CollectibleGachaMachine.TierRange(start = BigDecimal("1"), end = BigDecimal("10")),
    uncommon: CollectibleGachaMachine.TierRange = CollectibleGachaMachine.TierRange(start = BigDecimal("11"), end = BigDecimal("50")),
    rare: CollectibleGachaMachine.TierRange = CollectibleGachaMachine.TierRange(start = BigDecimal("51"), end = BigDecimal("200")),
    epic: CollectibleGachaMachine.TierRange? = CollectibleGachaMachine.TierRange(start = BigDecimal("201"), end = BigDecimal("1000")),
): CollectibleGachaMachine.TierRanges = CollectibleGachaMachine.TierRanges(
    common = common,
    uncommon = uncommon,
    rare = rare,
    epic = epic,
)

internal fun createCategory(
    id: String = "sports",
    name: String = "Sports",
    machinesQuantity: Int = 12,
): CollectibleGachaMachineCategories.MachineCategory = CollectibleGachaMachineCategories.MachineCategory(
    id = id,
    name = name,
    machinesQuantity = machinesQuantity,
)

internal fun createCategories(
    categories: List<CollectibleGachaMachineCategories.MachineCategory> = listOf(
        createCategory(id = "sports", name = "Sports", machinesQuantity = 12),
        createCategory(id = "anime", name = "Anime", machinesQuantity = 7),
    ),
    totalMachinesQuantity: Int = 19,
): CollectibleGachaMachineCategories = CollectibleGachaMachineCategories(
    categories = categories,
    totalMachinesQuantity = totalMachinesQuantity,
)

internal fun createBatch(
    key: Int = 0,
    machines: List<CollectibleGachaMachine> = listOf(createMachine()),
    requestCursor: String? = null,
): Batch<Int, CollectibleGachaMachinesBatch> = Batch(
    key = key,
    data = CollectibleGachaMachinesBatch(collectibleGachaMachines = machines, requestCursor = requestCursor),
)

/** Builds the pagination state the transformer and the model read; [batches] is one list of machines per page. */
internal fun createBatchListState(
    batches: List<List<CollectibleGachaMachine>> = listOf(listOf(createMachine())),
    status: PaginationStatus<CollectibleGachaMachinesBatch> = PaginationStatus.EndOfPagination,
    totalCount: Int? = null,
): CollectibleGachaMachinesBatchListState = CollectibleGachaMachinesBatchListState(
    data = batches.mapIndexed { index, machines -> createBatch(key = index, machines = machines) },
    status = status,
    totalCount = totalCount,
)

internal fun createNft(
    nftAddress: String = "GmnqDr9HsNd7o54YksNHrTQGGpFbY7w7aBugL3heUZhZ",
    year: String? = "2024",
    serialNumber: String? = "208",
    cardName: String? = "Raging Bolt EX",
    rarity: CollectibleRarity? = CollectibleRarity.RARE,
    grade: CollectibleNft.Grade? = CollectibleNft.Grade(
        company = "PSA",
        value = "10",
        label = null,
        id = "12345678",
        gemrate = null,
    ),
    frontImageUrl: String? = "https://tangem.com/nft.png",
    backImageUrl: String? = null,
    insuredValue: BigDecimal? = BigDecimal("240"),
): CollectibleNft = CollectibleNft(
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

internal fun createOpenedPack(
    txId: String = "tx-id",
    imageFrontUrl: String? = "https://tangem.com/front.png",
    imageBackUrl: String? = "https://tangem.com/back.png",
    rarity: CollectibleRarity? = CollectibleRarity.UNCOMMON,
    gradingCompany: String? = "PSA",
    gradeNum: String? = "10",
    gradingId: String? = "00000000",
    year: String? = "2024",
    cardName: String? = "Pikachu",
    serialNumber: String? = "216",
    insuredValue: BigDecimal? = BigDecimal("62"),
): OpenedCollectiblePack = OpenedCollectiblePack(
    txId = txId,
    nftAddress = "nft",
    imageFrontUrl = imageFrontUrl,
    imageBackUrl = imageBackUrl,
    rarity = rarity,
    gradingCompany = gradingCompany,
    gradeNum = gradeNum,
    gradingId = gradingId,
    year = year,
    cardName = cardName,
    serialNumber = serialNumber,
    insuredValue = insuredValue,
)

internal fun createNftBatch(
    key: Int = 0,
    nfts: List<CollectibleNft> = listOf(createNft()),
): Batch<Int, List<CollectibleNft>> = Batch(key = key, data = nfts)

/** Builds the prize-pool pagination state; [batches] is one list of collectibles per page. */
internal fun createNftsBatchListState(
    batches: List<List<CollectibleNft>> = listOf(listOf(createNft())),
    status: PaginationStatus<List<CollectibleNft>> = PaginationStatus.EndOfPagination,
    totalCount: Int? = null,
): CollectibleGachaMachineNftsBatchListState = CollectibleGachaMachineNftsBatchListState(
    data = batches.mapIndexed { index, nfts -> createNftBatch(key = index, nfts = nfts) },
    status = status,
    totalCount = totalCount,
)

internal fun createInventoryNft(
    nftAddress: String = "nft_1",
    year: String? = "2002",
    serialNumber: String? = "88/105",
    cardName: String? = "Unown T",
    grade: CollectibleNft.Grade? = CollectibleNft.Grade(
        company = "CGC",
        value = "9",
        label = "MINT 9",
        id = "6165560022",
        gemrate = "g9",
    ),
    insuredValue: BigDecimal? = BigDecimal("13"),
    rarity: CollectibleRarity? = null,
    frontImageUrl: String? = null,
    backImageUrl: String? = null,
): CollectibleNft = CollectibleNft(
    nftAddress = nftAddress,
    type = CollectibleNft.Type.CARD,
    name = "2002 Pokemon Neo Destiny Unown T",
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

internal fun createInventoryItem(
    nft: CollectibleNft = createInventoryNft(),
    buybackOffer: CollectibleBuybackOffer? = null,
): CollectibleInventoryItem = CollectibleInventoryItem(nft = nft, buybackOffer = buybackOffer)