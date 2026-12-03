package com.tangem.domain.collectibles.usecase

import arrow.core.Either
import arrow.core.right
import com.tangem.domain.collectibles.models.CollectibleImages
import com.tangem.domain.collectibles.models.CollectibleNft
import com.tangem.domain.collectibles.models.CollectibleRarity
import com.tangem.domain.collectibles.models.CollectibleRecentOpening
import com.tangem.domain.collectibles.models.CollectiblesError
import kotlinx.coroutines.delay
import java.math.BigDecimal
import java.time.Duration
import java.time.Instant
import javax.inject.Inject

/**
 * Packs opened from the machine [externalId] most recently, newest first.
 *
 * [REDACTED_TODO_COMMENT]
 */
class GetCollectibleRecentOpeningsUseCase @Inject constructor() {

    @Suppress("UnusedParameter")
    suspend operator fun invoke(externalId: String): Either<CollectiblesError, List<CollectibleRecentOpening>> {
        delay(MOCK_LOADING_DELAY_MS)
        val now = Instant.now()
        return listOf(
            mockOpening(
                nftAddress = "HHvHqr5FPX6c66wZ3EnDmVz1w7NoJjE1SrEWGj3up3Er",
                year = "1999",
                serialNumber = "13",
                cardName = "MUK-HOLO PSA 9 POKEMON",
                insuredValue = "228",
                rarity = CollectibleRarity.RARE,
                openedAt = now - Duration.parse("PT24S"),
            ),
            mockOpening(
                nftAddress = "3xYi4gjZ8HKp8N2yEHiYKjVrTKX3K9KcC33qYxWzbDFZ",
                year = "2002",
                serialNumber = null,
                cardName = "Pokemon Neo Destiny Unown T",
                insuredValue = "42",
                rarity = CollectibleRarity.UNCOMMON,
                openedAt = now - Duration.parse("PT1M"),
            ),
            mockOpening(
                nftAddress = "4ycYswb95r1CXx7PvrtXMAfGTXktAUAe2Q7KUNXMhE6p",
                year = "2026",
                serialNumber = null,
                cardName = "Pokemon Mega Evolution Promo",
                insuredValue = "82",
                rarity = CollectibleRarity.UNCOMMON,
                openedAt = now - Duration.parse("PT3M"),
            ),
        ).right()
    }

    @Suppress("LongParameterList")
    private fun mockOpening(
        nftAddress: String,
        year: String,
        serialNumber: String?,
        cardName: String,
        insuredValue: String,
        rarity: CollectibleRarity,
        openedAt: Instant,
    ) = CollectibleRecentOpening(
        nft = CollectibleNft(
            nftAddress = nftAddress,
            type = CollectibleNft.Type.CARD,
            name = null,
            description = null,
            cardName = cardName,
            serialNumber = serialNumber,
            year = year,
            set = null,
            grade = null,
            insuredValue = BigDecimal(insuredValue),
            rarity = rarity,
            images = CollectibleImages(
                front = mockImageUrl(nftAddress = nftAddress, face = "front"),
                back = mockImageUrl(nftAddress = nftAddress, face = "back"),
                thumbnail = mockImageUrl(nftAddress = nftAddress, face = "front"),
            ),
        ),
        ownerAddress = "DcKw9xK2pQ7vLmN4rT8sYbW3hJ6fGaF90",
        openedAt = openedAt,
    )

    private fun mockImageUrl(nftAddress: String, face: String): String {
        return "[REDACTED_ENV_URL]"
    }

    private companion object {
        const val MOCK_LOADING_DELAY_MS = 2_000L
    }
}