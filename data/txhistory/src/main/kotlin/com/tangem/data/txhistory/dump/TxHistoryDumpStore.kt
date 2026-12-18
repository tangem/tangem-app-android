package com.tangem.data.txhistory.dump

import androidx.datastore.preferences.core.stringPreferencesKey
import com.tangem.core.remote.json.NetworkJson
import com.tangem.datasource.local.preferences.AppPreferencesStore
import com.tangem.datasource.local.preferences.utils.getJsonSyncOrNull
import com.tangem.datasource.local.preferences.utils.setJson
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.txhistory.models.TxHistoryDump
import kotlinx.serialization.json.Json
import javax.inject.Inject

/**
 * One dump per wallet, written and replaced as a whole in one write. A dump that cannot be decoded reads as absent.
 */
internal class TxHistoryDumpStore @Inject constructor(
    private val appPreferencesStore: AppPreferencesStore,
    @NetworkJson private val json: Json,
) {

    suspend fun get(userWalletId: UserWalletId): TxHistoryDump? {
        return appPreferencesStore.getJsonSyncOrNull(
            key = getKey(userWalletId),
            json = json,
            deserializer = TxHistoryDump.serializer(),
        )
    }

    suspend fun store(userWalletId: UserWalletId, dump: TxHistoryDump) {
        appPreferencesStore.editData { preferences ->
            preferences.setJson(
                key = getKey(userWalletId),
                json = json,
                serializer = TxHistoryDump.serializer(),
                value = dump,
            )
        }
    }

    suspend fun remove(userWalletId: UserWalletId) {
        appPreferencesStore.editData { preferences -> preferences.remove(getKey(userWalletId)) }
    }

    private fun getKey(userWalletId: UserWalletId) =
        stringPreferencesKey(name = "tx_history_dump_${userWalletId.stringValue}")
}