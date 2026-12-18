package com.tangem.domain.collectibles.repository

import com.tangem.domain.collectibles.CollectibleGachaMachineNftsBatchFlow
import com.tangem.domain.collectibles.CollectibleGachaMachineNftsBatchingContext
import com.tangem.domain.collectibles.CollectibleGachaMachinesBatchFlow
import com.tangem.domain.collectibles.CollectibleGachaMachinesBatchingContext
import com.tangem.domain.collectibles.models.*
import com.tangem.domain.models.wallet.UserWalletId

interface CollectiblesRepository {

    suspend fun getCategories(): CollectibleGachaMachineCategories

    suspend fun getMachine(externalId: String, skipCache: Boolean = false): CollectibleGachaMachine

    /** Packs opened from the machine [externalId] most recently, newest first. */
    suspend fun getRecentOpenings(externalId: String): List<CollectibleRecentOpening>

    /** A collectible of the prize pool or recent openings last read in this process; `null` for any other one. */
    suspend fun getPrizePoolNft(nftAddress: String): CollectibleNft?

    /** Card details of any collectible by its mint address, read from the backend, with no rarity. */
    suspend fun getNftMetadata(userWalletId: UserWalletId, nftAddress: String): CollectibleNft

    fun getMachinesBatchFlow(
        context: CollectibleGachaMachinesBatchingContext,
        batchSize: Int,
    ): CollectibleGachaMachinesBatchFlow

    fun clearMachinesCache()

    fun getMachineNftsBatchFlow(
        context: CollectibleGachaMachineNftsBatchingContext,
        batchSize: Int,
    ): CollectibleGachaMachineNftsBatchFlow

    suspend fun generatePurchaseTx(userWalletId: UserWalletId, params: GeneratePurchaseTxParams): CollectiblePurchaseTx

    /** Reports the hash of the spin sent on chain; the backend then starts watching the payment. */
    suspend fun reportPurchaseTxSent(userWalletId: UserWalletId, txId: String, txHash: String): CollectibleTxStatus

    /**
     * @param includeAutoBuyback asks for the Turbo mode payout, which the backend leaves out otherwise
     * @param includeNftWon asks for the card won, which the backend leaves out otherwise
     */
    suspend fun getTxState(
        userWalletId: UserWalletId,
        txId: String,
        includeAutoBuyback: Boolean,
        includeNftWon: Boolean = false,
    ): CollectibleTxState

    /**
     * The card may come later than the opening: the answer can be `pack-opened` without it.
     *
     * @param includeAutoBuyback asks for the Turbo mode payout, which the backend leaves out otherwise
     */
    suspend fun openPack(userWalletId: UserWalletId, txId: String, includeAutoBuyback: Boolean): CollectibleTxState

    /** `null` while the backend has no offer for [nftAddress] yet. */
    suspend fun getBuybackOffer(userWalletId: UserWalletId, nftAddress: String): CollectibleBuybackOffer?

    suspend fun generateBuybackTx(userWalletId: UserWalletId, params: GenerateBuybackTxParams): CollectibleBuybackTx

    /** Reports the hash of the buyback transaction sent on chain; the backend then starts watching it. */
    suspend fun reportBuybackTxSent(
        userWalletId: UserWalletId,
        buybackId: String,
        txHash: String,
    ): CollectibleBuybackStatus

    suspend fun getBuybackStatus(userWalletId: UserWalletId, buybackId: String): CollectibleBuybackStatus

    /**
     * @param skipCache asks the backend even when a verdict is known; a failed request keeps the known one
     */
    suspend fun getRegionStatus(userWalletId: UserWalletId, skipCache: Boolean = false): CollectiblesRegionStatus

    suspend fun getCachedRegionStatus(): CollectiblesRegionStatus?
}