package com.tangem.store.features.adoffer.impl

import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.google.common.truth.Truth.assertThat
import com.tangem.test.core.datastore.MockStateDataStore
import com.tangem.test.core.datastore.createAppPreferencesStore
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

internal class AdOfferKeyStoreTest {

    @Test
    fun `GIVEN no saved key WHEN get THEN returns null`() = runTest {
        // Arrange
        val store = createStore()

        // Act
        val actual = store.get()

        // Assert
        assertThat(actual).isNull()
    }

    @Test
    fun `GIVEN two saved keys WHEN get THEN the last one is kept`() = runTest {
        // Arrange
        val store = createStore()
        store.save(adOfferKey(FIRST_KEY))
        store.save(adOfferKey(SECOND_KEY))

        // Act
        val actual = store.get()

        // Assert
        assertThat(actual).isEqualTo(adOfferKey(SECOND_KEY))
    }

    @Test
    fun `GIVEN key WHEN save THEN it is written under the ad_offer_key preference`() = runTest {
        // Arrange
        val dataStore = MockStateDataStore(default = emptyPreferences())
        val store = createStore(dataStore)

        // Act
        store.save(adOfferKey(FIRST_KEY))

        // Assert
        assertThat(dataStore.data.first()[AD_OFFER_KEY]).isEqualTo(FIRST_KEY)
    }

    private fun createStore(
        dataStore: MockStateDataStore<Preferences> = MockStateDataStore(default = emptyPreferences()),
    ) = AdOfferKeyStore(
        appPreferencesStore = createAppPreferencesStore(
            dispatchers = TestingCoroutineDispatcherProvider(),
            preferencesDataStore = dataStore,
        ),
    )

    private fun adOfferKey(value: String) = requireNotNull(AdOfferKey.from(value))

    private companion object {
        const val FIRST_KEY = "offer_tron_swap"
        const val SECOND_KEY = "offer_yield_mode"
        val AD_OFFER_KEY = stringPreferencesKey("ad_offer_key")
    }
}