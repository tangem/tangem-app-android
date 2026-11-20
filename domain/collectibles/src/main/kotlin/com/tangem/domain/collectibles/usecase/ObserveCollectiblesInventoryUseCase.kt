package com.tangem.domain.collectibles.usecase

import arrow.core.Either
import com.tangem.domain.collectibles.models.CollectibleInventoryItem
import com.tangem.domain.collectibles.models.CollectibleInventoryListType
import com.tangem.domain.collectibles.models.CollectiblesError
import com.tangem.domain.collectibles.repository.CollectiblesInventoryRepository
import com.tangem.domain.models.wallet.UserWalletId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject

class ObserveCollectiblesInventoryUseCase @Inject constructor(
    private val repository: CollectiblesInventoryRepository,
) {

    operator fun invoke(
        userWalletId: UserWalletId,
        listType: CollectibleInventoryListType,
    ): Flow<Either<CollectiblesError, List<CollectibleInventoryItem>>> = repository.observe(userWalletId)
        .map { result -> result.map { items -> items.toList(listType) } }
        .distinctUntilChanged()

    private fun List<CollectibleInventoryItem>.toList(listType: CollectibleInventoryListType) = when (listType) {
        CollectibleInventoryListType.WITH_BUYBACK -> filter { it.buybackOffer != null }
            .sortedWith(compareBy(nullsLast(reverseOrder())) { it.buybackOffer?.expiresAt })
        CollectibleInventoryListType.WITHOUT_BUYBACK -> filter { it.buybackOffer == null }
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.nft.cardName ?: it.nft.name.orEmpty() })
    }
}