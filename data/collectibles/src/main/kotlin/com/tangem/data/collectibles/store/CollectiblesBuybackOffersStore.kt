package com.tangem.data.collectibles.store

import androidx.datastore.core.DataStore
import com.tangem.data.collectibles.store.CollectiblesBuybackOffersDTO.BuybackOfferDTO
import com.tangem.domain.collectibles.models.CollectibleBuybackOffer
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.time.Instant

internal class CollectiblesBuybackOffersStore(
    private val dataStore: DataStore<CollectiblesBuybackOffersDTO>,
) {

    fun observe(userWalletId: UserWalletId): Flow<Map<String, CollectibleBuybackOffer>> = dataStore.data
        .map { dto -> dto.offersByWallet[userWalletId.stringValue].orEmpty().toDomain() }
        .catch { error ->
            TangemLogger.e("Unable to read the collectibles buyback offers", error)
            emit(emptyMap())
        }
        .distinctUntilChanged()

    suspend fun store(userWalletId: UserWalletId, offers: Map<String, CollectibleBuybackOffer>) {
        dataStore.updateData { dto ->
            dto.copy(offersByWallet = dto.offersByWallet + (userWalletId.stringValue to offers.toDTO()))
        }
    }

    suspend fun clear(userWalletIds: List<UserWalletId>) {
        val keys = userWalletIds.map(UserWalletId::stringValue).toSet()
        dataStore.updateData { dto -> dto.copy(offersByWallet = dto.offersByWallet - keys) }
    }

    /** A malformed record is dropped instead of failing the read, which would end the flow for good. */
    private fun List<BuybackOfferDTO>.toDomain(): Map<String, CollectibleBuybackOffer> = mapNotNull { offer ->
        val amount = offer.amount.toBigDecimalOrNull() ?: return@mapNotNull null
        offer.nftAddress to CollectibleBuybackOffer(
            amount = amount,
            expiresAt = offer.expiresAt?.let { runCatching { Instant.parse(it) }.getOrNull() },
        )
    }.toMap()

    private fun Map<String, CollectibleBuybackOffer>.toDTO(): List<BuybackOfferDTO> = map { (nftAddress, offer) ->
        BuybackOfferDTO(
            nftAddress = nftAddress,
            amount = offer.amount.toPlainString(),
            expiresAt = offer.expiresAt?.toString(),
        )
    }
}