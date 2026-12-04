package com.tangem.store.features.adoffer.impl

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.tangem.datasource.local.preferences.AppPreferencesStore
import com.tangem.datasource.local.preferences.utils.get
import com.tangem.datasource.local.preferences.utils.getSyncOrDefault
import com.tangem.datasource.local.preferences.utils.getSyncOrNull
import com.tangem.datasource.local.preferences.utils.store
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

internal class AdOfferKeyStore @Inject constructor(
    private val appPreferencesStore: AppPreferencesStore,
) {

    suspend fun get(): AdOfferKey? = AdOfferKey.from(appPreferencesStore.getSyncOrNull(AD_OFFER_KEY))

    fun observe(): Flow<String?> = appPreferencesStore.get(AD_OFFER_KEY)

    suspend fun save(key: AdOfferKey) {
        appPreferencesStore.store(AD_OFFER_KEY, key.value)
    }

    suspend fun remove(key: AdOfferKey) {
        appPreferencesStore.editData { preferences ->
            if (preferences[AD_OFFER_KEY] == key.value) preferences.remove(AD_OFFER_KEY)
        }
    }

    suspend fun clear() {
        appPreferencesStore.editData { preferences -> preferences.remove(AD_OFFER_KEY) }
    }

    suspend fun hasAppsFlyerResponded(): Boolean = appPreferencesStore.getSyncOrDefault(APPS_FLYER_RESPONDED, false)

    suspend fun markAppsFlyerResponded() {
        appPreferencesStore.store(APPS_FLYER_RESPONDED, true)
    }

    private companion object {
        val AD_OFFER_KEY = stringPreferencesKey("ad_offer_key")
        val APPS_FLYER_RESPONDED = booleanPreferencesKey("ad_offer_apps_flyer_responded")
    }
}