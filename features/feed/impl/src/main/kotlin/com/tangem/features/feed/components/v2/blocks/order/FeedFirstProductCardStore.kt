package com.tangem.features.feed.components.v2.blocks.order

import androidx.datastore.preferences.core.stringPreferencesKey
import com.tangem.datasource.local.preferences.AppPreferencesStore
import com.tangem.datasource.local.preferences.utils.getSyncOrNull
import com.tangem.datasource.local.preferences.utils.store
import javax.inject.Inject

/** Block key of the product card the previous session showed first, see [rotatedProductCardKeys]. */
internal class FeedFirstProductCardStore @Inject constructor(
    private val appPreferencesStore: AppPreferencesStore,
) {

    suspend fun get(): String? = appPreferencesStore.getSyncOrNull(FIRST_PRODUCT_CARD_KEY)

    suspend fun set(blockKey: String) {
        appPreferencesStore.store(key = FIRST_PRODUCT_CARD_KEY, value = blockKey)
    }

    private companion object {
        val FIRST_PRODUCT_CARD_KEY = stringPreferencesKey(name = "feedFirstProductCard")
    }
}