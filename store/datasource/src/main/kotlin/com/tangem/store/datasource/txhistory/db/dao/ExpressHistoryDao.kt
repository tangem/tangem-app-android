package com.tangem.store.datasource.txhistory.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.MapColumn
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.tangem.store.datasource.txhistory.db.entity.express.ExpressExchangeEntity
import com.tangem.store.datasource.txhistory.db.entity.express.ExpressOnrampEntity
import com.tangem.store.datasource.txhistory.db.entity.express.ExpressProviderEntity
import com.tangem.store.datasource.txhistory.db.entity.express.OnrampCurrencyEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ExpressHistoryDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProviders(items: List<ExpressProviderEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertExchanges(items: List<ExpressExchangeEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertOnramps(items: List<ExpressOnrampEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCurrencies(items: List<OnrampCurrencyEntity>)

    /**
     * All persisted providers keyed by [ExpressProviderEntity.id]
     */
    @Query("SELECT * FROM express_provider")
    fun getProvidersById(): Flow<Map<@MapColumn(columnName = "id") String, ExpressProviderEntity>>

    /** All persisted onramp fiat currencies keyed by [OnrampCurrencyEntity.code]. */
    @Query("SELECT * FROM onramp_currency")
    fun getCurrenciesByCode(): Flow<Map<@MapColumn(columnName = "code") String, OnrampCurrencyEntity>>

    /**
     * Outgoing swaps: the viewed currency is the swap's `from` side, so the row is looked up by its `from_address`.
     * Join to on-chain by `payin_hash`.
     *
     * [fromAddresses] holds every address the currency is watched under — all of the wallet's address types
     * (segwit, legacy, …) plus the dynamic (UTXO) addresses already used, so a swap paid from a non-default
     * address is still found.
     *

     * loading the whole table; [activeStatuses] keeps in-progress deals visible even outside the window.
     *
     * [excludedStatus] is a status to leave out entirely — an expired quote request, which is no operation of the
     * user's and only stands between them and their real transactions. `null` keeps every status, so each call site
     * decides whether it wants the whole table.
     */
    @Query(
        """
        SELECT * FROM express_exchange
        WHERE from_address IN (:fromAddresses)
          AND from_network = :network
          AND from_contract_address = :contract
          AND (created_at >= :fromCreatedAtIso OR status IN (:activeStatuses))
          AND (:excludedStatus IS NULL OR status != :excludedStatus)
        ORDER BY created_at DESC
        """,
    )
    fun observeOutgoingSwaps(
        fromAddresses: List<String>,
        network: String,
        contract: String,
        fromCreatedAtIso: String,
        activeStatuses: List<String>,
        excludedStatus: String? = null,
    ): Flow<List<ExpressExchangeEntity>>

    /**
     * Incoming swaps: the viewed currency is the swap's `to` side, so the row is looked up by its `payout_address`
     * (where the target assets landed = one of this currency's addresses). Join to on-chain by `payout_hash`.
     *
     * [excludedStatus] leaves the same deals out as on the from-token screen — see [observeOutgoingSwaps].
     */
    @Query(
        """
        SELECT * FROM express_exchange
        WHERE payout_address IN (:payoutAddresses)
          AND to_network = :network
          AND to_contract_address = :contract
          AND (created_at >= :fromCreatedAtIso OR status IN (:activeStatuses))
          AND (:excludedStatus IS NULL OR status != :excludedStatus)
        ORDER BY created_at DESC
        """,
    )
    fun observeIncomingSwaps(
        payoutAddresses: List<String>,
        network: String,
        contract: String,
        fromCreatedAtIso: String,
        activeStatuses: List<String>,
        excludedStatus: String? = null,
    ): Flow<List<ExpressExchangeEntity>>

    /**
     * Onramp is always incoming, looked up by its `payout_address`. Join by `payout_hash`.
     *
     * [excludedStatus] leaves the same deals out as for swaps — see [observeOutgoingSwaps].
     */
    @Query(
        """
        SELECT * FROM express_onramp
        WHERE payout_address IN (:payoutAddresses)
          AND to_network = :network
          AND to_contract_address = :contract
          AND (created_at >= :fromCreatedAtIso OR status IN (:activeStatuses))
          AND (:excludedStatus IS NULL OR status != :excludedStatus)
        ORDER BY created_at DESC
        """,
    )
    fun observeIncomingOnramps(
        payoutAddresses: List<String>,
        network: String,
        contract: String,
        fromCreatedAtIso: String,
        activeStatuses: List<String>,
        excludedStatus: String? = null,
    ): Flow<List<ExpressOnrampEntity>>

    /**
     * Ids of the swaps that are still in flight for one asset. The viewed currency can be either leg of a
     * deal — and both legs of the same one — so the `from` and the `to` side are matched independently and
     * the result is deduplicated by [ExpressExchangeEntity.txId].
     *
     * [activeStatuses] are the non-terminal statuses: a terminal deal expects no further update, so its
     * status is not worth re-reading from the backend.
     */
    @Query(
        """
        SELECT DISTINCT tx_id FROM express_exchange
        WHERE status IN (:activeStatuses)
          AND (
            (from_address IN (:addresses) AND from_network = :network AND from_contract_address = :contract)
            OR (payout_address IN (:addresses) AND to_network = :network AND to_contract_address = :contract)
          )
        """,
    )
    fun observeActiveExchangeIds(
        addresses: List<String>,
        network: String,
        contract: String,
        activeStatuses: List<String>,
    ): Flow<List<String>>

    /**
     * Ids of the onramps that are still in flight for one asset. Onramp is always incoming, so only the
     * payout side is matched. See [observeActiveExchangeIds] for [activeStatuses].
     */
    @Query(
        """
        SELECT tx_id FROM express_onramp
        WHERE status IN (:activeStatuses)
          AND payout_address IN (:addresses)
          AND to_network = :network
          AND to_contract_address = :contract
        """,
    )
    fun observeActiveOnrampIds(
        addresses: List<String>,
        network: String,
        contract: String,
        activeStatuses: List<String>,
    ): Flow<List<String>>

    /** Swap row for [txId], regardless of address/window; `null` if [txId] is not a swap. */
    @Query("SELECT * FROM express_exchange WHERE tx_id = :txId")
    fun observeExchangeById(txId: String): Flow<ExpressExchangeEntity?>

    /** Onramp row for [txId], regardless of address/window; `null` if [txId] is not an onramp. */
    @Query("SELECT * FROM express_onramp WHERE tx_id = :txId")
    fun observeOnrampById(txId: String): Flow<ExpressOnrampEntity?>

    /** Stored raw statuses of the swaps among [txIds], keyed by tx id; ids with no row are absent. */
    @Query("SELECT tx_id, status FROM express_exchange WHERE tx_id IN (:txIds)")
    suspend fun getExchangeStatuses(
        txIds: List<String>,
    ): Map<@MapColumn(columnName = "tx_id") String, @MapColumn(columnName = "status") String>

    /** Stored raw statuses of the onramps among [txIds], keyed by tx id; ids with no row are absent. */
    @Query("SELECT tx_id, status FROM express_onramp WHERE tx_id IN (:txIds)")
    suspend fun getOnrampStatuses(
        txIds: List<String>,
    ): Map<@MapColumn(columnName = "tx_id") String, @MapColumn(columnName = "status") String>
}