package com.tangem.store.features.adoffer.impl

import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.google.common.truth.Truth.assertThat
import com.tangem.test.core.datastore.MockStateDataStore
import com.tangem.test.core.datastore.createAppPreferencesStore
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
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

    @Test
    fun `GIVEN saved key WHEN remove the same key THEN nothing is kept`() = runTest {
        // Arrange
        val store = createStore()
        store.save(adOfferKey(FIRST_KEY))

        // Act
        store.remove(adOfferKey(FIRST_KEY))

        // Assert
        assertThat(store.get()).isNull()
    }

    @Test
    fun `GIVEN newer key saved WHEN remove the older key THEN newer key is kept`() = runTest {
        // Arrange
        val store = createStore()
        store.save(adOfferKey(SECOND_KEY))

        // Act
        store.remove(adOfferKey(FIRST_KEY))

        // Assert
        assertThat(store.get()).isEqualTo(adOfferKey(SECOND_KEY))
    }

    @Test
    fun `GIVEN saved key WHEN clear THEN nothing is kept`() = runTest {
        // Arrange
        val store = createStore()
        store.save(adOfferKey(FIRST_KEY))

        // Act
        store.clear()

        // Assert
        assertThat(store.get()).isNull()
    }

    @Test
    fun `GIVEN key saved and then cleared WHEN observe THEN emits the key and then null`() = runTest {
        // Arrange
        val store = createStore()
        val actual = mutableListOf<String?>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { store.observe().toList(actual) }

        // Act
        store.save(adOfferKey(FIRST_KEY))
        store.clear()

        // Assert
        assertThat(actual).containsExactly(null, FIRST_KEY, null).inOrder()
    }

    @Test
    fun `GIVEN nothing stored WHEN hasAppsFlyerResponded THEN returns false`() = runTest {
        // Act
        val actual = createStore().hasAppsFlyerResponded()

        // Assert
        assertThat(actual).isFalse()
    }

    @Test
    fun `GIVEN AppsFlyer response marked and key saved WHEN clear THEN only the key is erased`() = runTest {
        // Arrange
        val store = createStore()
        store.save(adOfferKey(FIRST_KEY))
        store.markAppsFlyerResponded()

        // Act
        store.clear()

        // Assert
        assertThat(store.get()).isNull()
        assertThat(store.hasAppsFlyerResponded()).isTrue()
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