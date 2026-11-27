package com.tangem.domain.collectibles.usecase

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.tangem.domain.collectibles.models.CollectibleBuybackOffer
import com.tangem.domain.collectibles.models.CollectibleInventoryItem
import com.tangem.domain.collectibles.models.CollectibleNftOwnership
import com.tangem.domain.collectibles.models.CollectiblesError
import com.tangem.domain.collectibles.repository.CollectiblesInventoryRepository
import com.tangem.domain.collectibles.repository.CollectiblesRepository
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.utils.coroutines.runSuspendCatching
import javax.inject.Inject

/** Reads a card from its cache (inventory or prize pool), else from the backend; only an owned card gets an offer. */
class GetCollectibleNftDetailsUseCase @Inject constructor(
    private val inventoryRepository: CollectiblesInventoryRepository,
    private val collectiblesRepository: CollectiblesRepository,
) {

    suspend operator fun invoke(
        userWalletId: UserWalletId,
        nftAddress: String,
        ownership: CollectibleNftOwnership,
    ): Either<CollectiblesError, CollectibleInventoryItem> {
        val cached = runSuspendCatching {
            when (ownership) {
                CollectibleNftOwnership.Owned -> inventoryRepository.getByAddress(userWalletId, nftAddress)
                CollectibleNftOwnership.NotOwned -> getPrizePoolItem(nftAddress)
            }
        }.getOrNull()

        return cached?.right() ?: fetchNft(userWalletId, nftAddress, ownership)
    }

    private suspend fun getPrizePoolItem(nftAddress: String): CollectibleInventoryItem? {
        val nft = collectiblesRepository.getPrizePoolNft(nftAddress) ?: return null

        return CollectibleInventoryItem(
            nft = nft,
            buybackOffer = null,
        )
    }

    private suspend fun fetchNft(
        userWalletId: UserWalletId,
        nftAddress: String,
        ownership: CollectibleNftOwnership,
    ): Either<CollectiblesError, CollectibleInventoryItem> =
        runSuspendCatching { collectiblesRepository.getNftMetadata(userWalletId, nftAddress) }
            .fold(
                onSuccess = { nft ->
                    CollectibleInventoryItem(
                        nft = nft,
                        buybackOffer = when (ownership) {
                            CollectibleNftOwnership.Owned -> fetchBuybackOffer(userWalletId, nftAddress)
                            CollectibleNftOwnership.NotOwned -> null
                        },
                    ).right()
                },
                onFailure = { CollectiblesError.Api(it).left() },
            )

    private suspend fun fetchBuybackOffer(userWalletId: UserWalletId, nftAddress: String): CollectibleBuybackOffer? =
        runSuspendCatching { collectiblesRepository.getBuybackOffer(userWalletId, nftAddress) }.getOrNull()
}