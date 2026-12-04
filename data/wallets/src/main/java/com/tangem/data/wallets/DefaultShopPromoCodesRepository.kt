package com.tangem.data.wallets

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.tangem.datasource.local.preferences.AppPreferencesStore
import com.tangem.domain.wallets.models.ShopExtraPromoCodes
import com.tangem.domain.wallets.repository.ShopPromoCodesRepository
import kotlinx.coroutines.flow.first

internal class DefaultShopPromoCodesRepository(
    private val appPreferencesStore: AppPreferencesStore,
) : ShopPromoCodesRepository {

    override suspend fun getExtraPromoCodes(): ShopExtraPromoCodes {
        val preferences = appPreferencesStore.data.first()
        return ShopExtraPromoCodes(extra = preferences[EXTRA_CODE_KEY], delivery = preferences[DELIVERY_CODE_KEY])
    }

    override suspend fun saveExtraPromoCodes(codes: ShopExtraPromoCodes) {
        appPreferencesStore.editData { preferences ->
            codes.extra?.let { preferences[EXTRA_CODE_KEY] = it }
            codes.delivery?.let { preferences[DELIVERY_CODE_KEY] = it }
        }
    }

    override suspend fun removeExtraPromoCodes(codes: ShopExtraPromoCodes) {
        appPreferencesStore.editData { preferences ->
            codes.extra?.let { preferences.removeIfEqual(key = EXTRA_CODE_KEY, value = it) }
            codes.delivery?.let { preferences.removeIfEqual(key = DELIVERY_CODE_KEY, value = it) }
        }
    }

    private fun MutablePreferences.removeIfEqual(key: Preferences.Key<String>, value: String) {
        if (this[key] == value) remove(key)
    }

    private companion object {
        val EXTRA_CODE_KEY = stringPreferencesKey(name = "shop_extra_promo_code")
        val DELIVERY_CODE_KEY = stringPreferencesKey(name = "shop_delivery_promo_code")
    }
}