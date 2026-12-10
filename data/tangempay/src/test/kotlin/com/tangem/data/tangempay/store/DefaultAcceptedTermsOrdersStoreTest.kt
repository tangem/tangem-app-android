package com.tangem.data.tangempay.store

import androidx.datastore.preferences.core.emptyPreferences
import com.google.common.truth.Truth.assertThat
import com.tangem.spend.datasource.preferences.SpendPreferencesKeys
import com.tangem.test.core.datastore.MockStateDataStore
import com.tangem.test.core.datastore.createAppPreferencesStore
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

internal class DefaultAcceptedTermsOrdersStoreTest {

    private val prefs = createAppPreferencesStore(
        dispatchers = TestingCoroutineDispatcherProvider(),
        preferencesDataStore = MockStateDataStore(default = emptyPreferences()),
    )
    private val store = DefaultAcceptedTermsOrdersStore(prefs = prefs, spendPreferencesKeys = SpendPreferencesKeys())

    @Test
    fun `GIVEN empty store WHEN isAccepted THEN false`() = runTest {
        // Act
        val actual = store.isAccepted(ORDER_ID)

        // Assert
        assertThat(actual).isFalse()
    }

    @Test
    fun `GIVEN order marked accepted WHEN isAccepted THEN true`() = runTest {
        // Arrange
        store.markAccepted(ORDER_ID)

        // Act
        val actual = store.isAccepted(ORDER_ID)

        // Assert
        assertThat(actual).isTrue()
    }

    @Test
    fun `GIVEN another order marked accepted WHEN isAccepted THEN false`() = runTest {
        // Arrange
        store.markAccepted(ANOTHER_ORDER_ID)

        // Act
        val actual = store.isAccepted(ORDER_ID)

        // Assert
        assertThat(actual).isFalse()
    }

    @Test
    fun `GIVEN order marked accepted WHEN reset THEN not accepted and other order kept`() = runTest {
        // Arrange
        store.markAccepted(ORDER_ID)
        store.markAccepted(ANOTHER_ORDER_ID)

        // Act
        store.reset(ORDER_ID)

        // Assert
        assertThat(store.isAccepted(ORDER_ID)).isFalse()
        assertThat(store.isAccepted(ANOTHER_ORDER_ID)).isTrue()
    }

    private companion object {
        const val ORDER_ID = "order-1"
        const val ANOTHER_ORDER_ID = "order-2"
    }
}