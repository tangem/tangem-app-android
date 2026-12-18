package com.tangem.data.earn.vault

import androidx.datastore.core.DataStore
import com.tangem.domain.common.wallets.UserWalletDataCleaner
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.grow.datasource.earnvault.models.EarnVaultMarketDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultPositionDto
import com.tangem.utils.coroutines.runSuspendCatching
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Last positions read, by wallet id, then by network:address */
internal class EarnVaultHeldPositionsStore(
    private val dataStore: DataStore<HeldPositionsByWallet>,
) : UserWalletDataCleaner {

    suspend fun get(userWalletId: UserWalletId, key: PositionsKey): EarnVaultHeldPositionsDto? =
        runSuspendCatching { dataStore.data.first()[userWalletId.stringValue]?.get(key.storeKey) }
            .onFailure { TangemLogger.e("Failed to read the held Earn vault positions", it) }
            .getOrNull()

    fun marketsFlow(userWalletId: UserWalletId): Flow<List<EarnVaultMarketDto>> = dataStore.data
        .map { all ->
            all[userWalletId.stringValue].orEmpty().values
                .flatMap(EarnVaultHeldPositionsDto::markets)
                .distinctBy { it.vaultId to it.network }
        }
        .catch { error ->
            TangemLogger.e("Failed to read the held Earn vault markets", error)
            emit(emptyList())
        }
        .distinctUntilChanged()

    suspend fun store(userWalletId: UserWalletId, key: PositionsKey, held: EarnVaultHeldPositionsDto) {
        update { all ->
            val walletId = userWalletId.stringValue
            val others = all[walletId].orEmpty() - key.storeKey
            val wallet = if (held.positions.isEmpty()) others else others + (key.storeKey to held)
            if (wallet.isEmpty()) all - walletId else all + (walletId to wallet)
        }
    }

    override suspend fun clear(userWalletIds: List<UserWalletId>) {
        update { all -> all - userWalletIds.map(UserWalletId::stringValue).toSet() }
    }

    private suspend fun update(transform: (HeldPositionsByWallet) -> HeldPositionsByWallet) {
        runSuspendCatching { dataStore.updateData(transform) }
            .onFailure { TangemLogger.e("Failed to save the held Earn vault positions", it) }
    }
}

internal typealias HeldPositionsByWallet = Map<String, Map<String, EarnVaultHeldPositionsDto>>

private val PositionsKey.storeKey: String
    get() = "$networkId:$address"

/** Raw backend items, so a restored position is read by the same converters as a fresh one */
@Serializable
internal data class EarnVaultHeldPositionsDto(
    @SerialName("positions")
    val positions: List<EarnVaultPositionDto>,
    @SerialName("markets")
    val markets: List<EarnVaultMarketDto>,
)