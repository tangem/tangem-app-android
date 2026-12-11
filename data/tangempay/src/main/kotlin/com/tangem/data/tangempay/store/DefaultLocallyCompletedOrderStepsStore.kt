package com.tangem.data.tangempay.store

import com.tangem.datasource.local.preferences.AppPreferencesStore
import com.tangem.datasource.local.preferences.utils.getSyncOrDefault
import com.tangem.domain.tangempay.model.MoneyAccountEurActivationState
import com.tangem.domain.tangempay.order.LocallyCompletedOrderStepsStore
import com.tangem.spend.datasource.preferences.SpendPreferencesKeys
import com.tangem.utils.coroutines.runSuspendCatching
import com.tangem.utils.logging.TangemLogger

// TODO v_rodionov: #[REDACTED_TASK_KEY] remove once the backend moves the order on after accept and signature
internal class DefaultLocallyCompletedOrderStepsStore(
    private val prefs: AppPreferencesStore,
    private val spendPreferencesKeys: SpendPreferencesKeys,
) : LocallyCompletedOrderStepsStore {

    override suspend fun markCompleted(orderId: String, step: MoneyAccountEurActivationState.Issuing.Step) {
        edit { entries -> entries + entry(orderId, step) }
    }

    override suspend fun isCompleted(orderId: String, step: MoneyAccountEurActivationState.Issuing.Step): Boolean {
        return entry(orderId, step) in getEntries()
    }

    override suspend fun reset(orderId: String) {
        val prefix = entryPrefix(orderId)
        if (getEntries().none { it.startsWith(prefix) }) return

        edit { entries -> entries.filterNot { it.startsWith(prefix) }.toSet() }
    }

    private suspend fun getEntries(): Set<String> {
        return runSuspendCatching {
            prefs.getSyncOrDefault(spendPreferencesKeys.moneyAccountEurCompletedOrderStepsKey, emptySet())
        }.getOrElse { error ->
            TangemLogger.e("Failed to read locally completed order steps", error)
            emptySet()
        }
    }

    private suspend fun edit(transform: (Set<String>) -> Set<String>) {
        val key = spendPreferencesKeys.moneyAccountEurCompletedOrderStepsKey
        runSuspendCatching {
            prefs.editData { preferences ->
                preferences[key] = transform(preferences.getOrDefault(key, emptySet()))
            }
        }.onFailure { error ->
            TangemLogger.e("Failed to update locally completed order steps", error)
        }
    }

    private fun entry(orderId: String, step: MoneyAccountEurActivationState.Issuing.Step): String {
        return entryPrefix(orderId) + step.name
    }

    private fun entryPrefix(orderId: String): String = "$orderId$ENTRY_SEPARATOR"

    private companion object {
        const val ENTRY_SEPARATOR = "|"
    }
}