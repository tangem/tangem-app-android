package com.tangem.data.tangempay.store

import com.tangem.datasource.local.preferences.AppPreferencesStore
import com.tangem.datasource.local.preferences.utils.getSyncOrDefault
import com.tangem.domain.tangempay.order.AcceptedTermsOrdersStore
import com.tangem.spend.datasource.preferences.SpendPreferencesKeys
import com.tangem.utils.coroutines.runSuspendCatching

// TODO v_rodionov: #[REDACTED_TASK_KEY] remove once the backend moves the order off AWAITING_TERMS_ACCEPTANCE on accept
internal class DefaultAcceptedTermsOrdersStore(
    private val prefs: AppPreferencesStore,
    private val spendPreferencesKeys: SpendPreferencesKeys,
) : AcceptedTermsOrdersStore {

    override suspend fun markAccepted(orderId: String) {
        edit { orderIds -> orderIds + orderId }
    }

    override suspend fun isAccepted(orderId: String): Boolean {
        return orderId in getOrderIds()
    }

    override suspend fun reset(orderId: String) {
        if (orderId !in getOrderIds()) return

        edit { orderIds -> orderIds - orderId }
    }

    private suspend fun getOrderIds(): Set<String> {
        return runSuspendCatching {
            prefs.getSyncOrDefault(spendPreferencesKeys.moneyAccountAcceptedTermsOrderIdsKey, emptySet())
        }.getOrElse { error ->
            emptySet()
        }
    }

    private suspend fun edit(transform: (Set<String>) -> Set<String>) {
        val key = spendPreferencesKeys.moneyAccountAcceptedTermsOrderIdsKey
        runSuspendCatching {
            prefs.editData { preferences ->
                preferences[key] = transform(preferences.getOrDefault(key, emptySet()))
            }
        }
    }
}