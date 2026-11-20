package com.tangem.domain.collectibles.usecase

import com.tangem.domain.collectibles.models.CollectibleInventoryItem
import com.tangem.domain.collectibles.models.CollectibleNft
import com.tangem.domain.collectibles.repository.CollectiblesInventoryRepository
import com.tangem.domain.models.wallet.UserWalletId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.time.Instant
import javax.inject.Inject

/**
 * Searches both lists at once, over the cards already loaded; a failed load finds nothing. Open buyback windows go
 * first, closest to their end first; every other card follows by card name.
 */
class SearchCollectiblesInventoryUseCase @Inject constructor(
    private val repository: CollectiblesInventoryRepository,
) {

    operator fun invoke(userWalletId: UserWalletId, query: String): Flow<List<CollectibleInventoryItem>> {
        val trimmedQuery = query.trim()

        return repository.observe(userWalletId)
            .map { result ->
                val now = Instant.now()
                result.getOrNull().orEmpty()
                    .filter { it.nft.matches(trimmedQuery) }
                    .sortedWith(
                        compareBy<CollectibleInventoryItem> { it.openBuybackEnd(now) == null }
                            .thenBy { it.openBuybackEnd(now) }
                            .thenBy(String.CASE_INSENSITIVE_ORDER) { it.nft.cardName ?: it.nft.name.orEmpty() },
                    )
            }
            .distinctUntilChanged()
    }

    private fun CollectibleInventoryItem.openBuybackEnd(now: Instant): Instant? =
        buybackOffer?.expiresAt?.takeIf { it.isAfter(now) }

    private fun CollectibleNft.matches(query: String): Boolean {
        val searchableFields = listOf(name, description, cardName, grade?.gemrate, grade?.company, set, year)
        return searchableFields.any { field -> field?.contains(query, ignoreCase = true) == true }
    }
}