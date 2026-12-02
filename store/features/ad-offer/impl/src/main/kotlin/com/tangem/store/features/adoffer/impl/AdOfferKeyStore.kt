package com.tangem.store.features.adoffer.impl

import androidx.datastore.preferences.core.stringPreferencesKey
import com.tangem.datasource.local.preferences.AppPreferencesStore
import com.tangem.datasource.local.preferences.utils.getSyncOrNull
import com.tangem.datasource.local.preferences.utils.store
import javax.inject.Inject

internal class AdOfferKeyStore @Inject constructor(
    private val appPreferencesStore: AppPreferencesStore,
) {

    suspend fun get(): AdOfferKey? = AdOfferKey.from(appPreferencesStore.getSyncOrNull(AD_OFFER_KEY))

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

    private companion object {
        val AD_OFFER_KEY = stringPreferencesKey("ad_offer_key")
    }
}