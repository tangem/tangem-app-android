package com.tangem.domain.earn.vault

import arrow.core.Either
import com.tangem.domain.earn.vault.models.EarnVaultApyHistory
import com.tangem.domain.earn.vault.models.EarnVaultApyPeriod
import com.tangem.domain.earn.vault.models.EarnVaultDepositPreparation
import com.tangem.domain.earn.vault.models.EarnVaultError
import com.tangem.domain.earn.vault.models.EarnVaultMarket
import com.tangem.domain.earn.vault.models.EarnVaultMarketId
import com.tangem.domain.earn.vault.models.EarnVaultPositions
import com.tangem.domain.earn.vault.models.EarnVaultRegistration
import com.tangem.domain.earn.vault.models.EarnVaultSendResult
import com.tangem.domain.earn.vault.models.EarnVaultTransaction
import com.tangem.domain.earn.vault.models.EarnVaultWithdrawPreparation
import com.tangem.domain.models.wallet.UserWalletId
import kotlinx.coroutines.flow.Flow
import java.math.BigDecimal

/** Only EVM markets: the backend's other chain families are not supported by the app */
interface EarnVaultRepository {

    /** Emits null while the list has not been read by this process: an empty list means "no markets" */
    fun marketsFlow(): Flow<List<EarnVaultMarket>?>

    suspend fun updateMarkets(): Either<EarnVaultError, Unit>

    /**
     * Emits null while the positions of [address] have been neither read by this process nor restored from disk. Every
     * successful read is emitted, even one equal to the last: a reader whose own read failed tells by it that the
     * positions are fresh again
     */
    fun positionsFlow(networkId: String, address: String): Flow<EarnVaultPositions?>

    /**
     * A failure keeps the previously stored positions. The last positions of [address] are also kept on disk for
     * [userWalletId]: after a restart a market the backend reports unavailable keeps its last known position, stale.
     *
     * @param refresh skips the backend's 5-minute position cache: for a pull-to-refresh and after own transactions
     */
    suspend fun updatePositions(
        userWalletId: UserWalletId,
        networkId: String,
        address: String,
        refresh: Boolean,
    ): Either<EarnVaultError, Unit>

    /**
     * Fills the positions of [address] from disk, all stale, when this process has not read them yet: without network a
     * cold start still shows the money held. Does nothing once a read has stored positions.
     */
    suspend fun restoreHeldPositions(userWalletId: UserWalletId, networkId: String, address: String)

    /**
     * Markets of the positions last read for the wallet, kept across restarts: one gone from [marketsFlow] may still
     * hold the user's money
     */
    fun heldMarketsFlow(userWalletId: UserWalletId): Flow<List<EarnVaultMarket>>

    suspend fun getApyHistory(
        marketId: EarnVaultMarketId,
        period: EarnVaultApyPeriod,
    ): Either<EarnVaultError, EarnVaultApyHistory>

    /** [amount] is in the market token's units and must be positive and representable in its decimals */
    suspend fun prepareDeposit(
        userWalletId: UserWalletId,
        marketId: EarnVaultMarketId,
        address: String,
        amount: BigDecimal,
    ): Either<EarnVaultError, EarnVaultDepositPreparation>

    /** A null [amount] withdraws the entire position */
    suspend fun prepareWithdraw(
        userWalletId: UserWalletId,
        marketId: EarnVaultMarketId,
        address: String,
        amount: BigDecimal?,
    ): Either<EarnVaultError, EarnVaultWithdrawPreparation>

    /** Idempotent by the hashes of the transactions */
    suspend fun registerTransactions(
        userWalletId: UserWalletId,
        registration: EarnVaultRegistration,
    ): Either<EarnVaultError, Unit>

    /** @param id the transaction hash, or the batch id of a gasless batch */
    suspend fun reportSendResult(
        userWalletId: UserWalletId,
        networkId: String,
        id: String,
        result: EarnVaultSendResult,
    ): Either<EarnVaultError, Unit>

    /**
     * Looks among the newest transactions of [address] only: a just-sent one is at the top. The hash is compared
     * ignoring case.
     */
    suspend fun findTransaction(
        networkId: String,
        address: String,
        vaultId: String,
        txHash: String,
    ): Either<EarnVaultError, EarnVaultTransaction?>

    /** @param id the Tangem transaction id from a registration or a push */
    suspend fun getTransaction(id: String): Either<EarnVaultError, EarnVaultTransaction>
}