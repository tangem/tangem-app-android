package com.tangem.data.txhistory.csv

import androidx.datastore.preferences.core.stringPreferencesKey
import com.tangem.core.remote.json.NetworkJson
import com.tangem.datasource.local.preferences.AppPreferencesStore
import com.tangem.datasource.local.preferences.utils.getJsonOrNull
import com.tangem.datasource.local.preferences.utils.setJson
import com.tangem.domain.txhistory.models.CsvHistoryLoadState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import javax.inject.Inject

/**
 * Where the export stands, and the only place it is kept: the state of the export is what is stored here, so a closed
 * or killed app starts with the state it had. An export that was interrupted goes on, one that failed shows the
 * failure, one that was completed shows its report. There is one export at a time, so there is one record, replaced as
 * a whole. A record that cannot be decoded reads as absent.
 *
 * What was loaded is in the databases of the loaders; this is only the state. A completed report lives in the cache of
 * the app, which the system may clear: a completed export whose file is gone reads as not started.
 */
internal class CsvHistoryStateStore @Inject constructor(
    private val appPreferencesStore: AppPreferencesStore,
    @NetworkJson private val json: Json,
) {

    /** The stored state, and each time it changes: nothing stored is [CsvHistoryLoadState.NotStarted] */
    val state: Flow<CsvHistoryLoadState> = appPreferencesStore.data
        .map { preferences ->
            preferences.getJsonOrNull(key = KEY, json = json, deserializer = CsvHistoryLoadState.serializer())
                ?.takeUnless { it is CsvHistoryLoadState.Completed && !it.file.exists() }
                ?: CsvHistoryLoadState.NotStarted
        }
        .distinctUntilChanged()

    suspend fun get(): CsvHistoryLoadState = state.first()

    /** [CsvHistoryLoadState.NotStarted] is no record: it clears the stored one */
    suspend fun save(state: CsvHistoryLoadState) {
        appPreferencesStore.editData { preferences ->
            if (state is CsvHistoryLoadState.NotStarted) {
                preferences.remove(KEY)
            } else {
                preferences.setJson(
                    key = KEY,
                    json = json,
                    serializer = CsvHistoryLoadState.serializer(),
                    value = state,
                )
            }
        }
    }

    suspend fun clear() = save(CsvHistoryLoadState.NotStarted)

    private companion object {
        val KEY = stringPreferencesKey(name = "csv_history_load_state")
    }
}