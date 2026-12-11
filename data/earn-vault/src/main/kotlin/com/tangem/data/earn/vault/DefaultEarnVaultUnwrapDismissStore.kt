package com.tangem.data.earn.vault

import androidx.datastore.core.DataStore
import com.tangem.domain.common.wallets.UserWalletDataCleaner
import com.tangem.domain.earn.vault.EarnVaultUnwrapDismissStore
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.utils.coroutines.runSuspendCatching
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.math.BigDecimal

/** Dismissed amounts by wallet id, then by notice key */
internal class DefaultEarnVaultUnwrapDismissStore(
    private val dataStore: DataStore<Map<String, Map<String, String>>>,
) : EarnVaultUnwrapDismissStore, UserWalletDataCleaner {

    override fun dismissedOwed(userWalletId: UserWalletId, key: String): Flow<BigDecimal?> = dataStore.data
        .map { dismissals ->
            val stored = dismissals[userWalletId.stringValue]?.get(key) ?: return@map null
            val amount = stored.toBigDecimalOrNull()
            if (amount == null) TangemLogger.e("Unwrap notice dismissal is not an amount: $stored")
            amount
        }
        .distinctUntilChanged()

    override suspend fun dismiss(userWalletId: UserWalletId, key: String, owed: BigDecimal) {
        update { dismissals ->
            val walletId = userWalletId.stringValue
            dismissals + (walletId to dismissals[walletId].orEmpty() + (key to owed.toPlainString()))
        }
    }

    override suspend fun forget(userWalletId: UserWalletId, key: String) {
        update { dismissals ->
            val walletId = userWalletId.stringValue
            val rest = dismissals[walletId].orEmpty() - key
            if (rest.isEmpty()) dismissals - walletId else dismissals + (walletId to rest)
        }
    }

    override suspend fun clear(userWalletIds: List<UserWalletId>) {
        update { dismissals -> dismissals - userWalletIds.map(UserWalletId::stringValue).toSet() }
    }

    private suspend fun update(transform: (Map<String, Map<String, String>>) -> Map<String, Map<String, String>>) {
        runSuspendCatching { dataStore.updateData(transform) }
            .onFailure { TangemLogger.e("Failed to save the unwrap notice dismissals", it) }
    }
}