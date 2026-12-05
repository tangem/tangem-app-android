package com.tangem.data.account.store

import androidx.annotation.VisibleForTesting
import androidx.datastore.core.DataStore
import com.tangem.datasource.api.tangemTech.models.account.GetWalletAccountsResponse
import com.tangem.datasource.utils.AppDataStoreFactory
import com.tangem.datasource.utils.create
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.utils.coroutines.runSuspendCatching
import com.tangem.utils.logging.TangemLogger
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

typealias AccountsResponseStore = DataStore<GetWalletAccountsResponse?>

/**
 * Factory class for creating and managing instances of [AccountsResponseStore].
 * This class is responsible for creating a [DataStore] for each unique [UserWalletId].
 *
[REDACTED_AUTHOR]
 */
@Singleton
internal class AccountsResponseStoreFactory @Inject constructor(
    private val dataStoreFactory: AppDataStoreFactory,
) {

    private val createdDataStores = ConcurrentHashMap<UserWalletId, AccountsResponseStore>()

    /**
     * Creates or retrieves an [AccountsResponseStore] for the given [UserWalletId].
     *
     * @param userWalletId the unique identifier of the user's wallet
     */
    fun create(userWalletId: UserWalletId): AccountsResponseStore {
        return createdDataStores.computeIfAbsent(userWalletId) {
            dataStoreFactory.create<GetWalletAccountsResponse?>(
                defaultValue = null,
                fileName = "wallet_accounts_${userWalletId.stringValue}",
            )
        }
    }

    /**
     * Clears the persisted accounts responses for the given [userWalletIds].
     *
     * Each wallet owns a separate store file, so they are reset concurrently. The store instances are kept alive
     * (DataStore forbids multiple instances for the same file), only their content is reset to the default `null`.
     *
     * @param userWalletIds the unique identifiers of the user's wallets
     */
    suspend fun clear(userWalletIds: List<UserWalletId>) = coroutineScope {
        // Best-effort: a failure clearing one wallet must not cancel clearing the others.
        userWalletIds.forEach { userWalletId ->
            launch {
                runSuspendCatching { create(userWalletId).updateData { null } }
                    .onFailure {
                        TangemLogger.e("Failed to clear accounts response for wallet: ${userWalletId.stringValue}", it)
                    }
            }
        }
    }

    @VisibleForTesting
    fun getAllStores(): Map<UserWalletId, AccountsResponseStore> = createdDataStores.toMap()

    @VisibleForTesting
    fun clearStores() {
        createdDataStores.clear()
    }
}