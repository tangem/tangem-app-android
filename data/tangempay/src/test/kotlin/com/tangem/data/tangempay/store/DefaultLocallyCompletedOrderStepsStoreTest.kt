package com.tangem.data.tangempay.store

import androidx.datastore.preferences.core.emptyPreferences
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.tangempay.model.MoneyAccountEurActivationState
import com.tangem.spend.datasource.preferences.SpendPreferencesKeys
import com.tangem.test.core.datastore.MockStateDataStore
import com.tangem.test.core.datastore.createAppPreferencesStore
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

internal class DefaultLocallyCompletedOrderStepsStoreTest {

    private val prefs = createAppPreferencesStore(
        dispatchers = TestingCoroutineDispatcherProvider(),
        preferencesDataStore = MockStateDataStore(default = emptyPreferences()),
    )
    private val store = DefaultLocallyCompletedOrderStepsStore(
        prefs = prefs,
        spendPreferencesKeys = SpendPreferencesKeys(),
    )

    @Test
    fun `GIVEN empty store WHEN isCompleted THEN false`() = runTest {
        // Act
        val actual = store.isCompleted(ORDER_ID, TERMS_STEP)

        // Assert
        assertThat(actual).isFalse()
    }

    @Test
    fun `GIVEN step marked completed WHEN isCompleted THEN true`() = runTest {
        // Arrange
        store.markCompleted(ORDER_ID, TERMS_STEP)

        // Act
        val actual = store.isCompleted(ORDER_ID, TERMS_STEP)

        // Assert
        assertThat(actual).isTrue()
    }

    @Test
    fun `GIVEN another step of order marked completed WHEN isCompleted THEN false`() = runTest {
        // Arrange
        store.markCompleted(ORDER_ID, TERMS_STEP)

        // Act
        val actual = store.isCompleted(ORDER_ID, SIGNATURE_STEP)

        // Assert
        assertThat(actual).isFalse()
    }

    @Test
    fun `GIVEN step of another order marked completed WHEN isCompleted THEN false`() = runTest {
        // Arrange
        store.markCompleted(ANOTHER_ORDER_ID, TERMS_STEP)

        // Act
        val actual = store.isCompleted(ORDER_ID, TERMS_STEP)

        // Assert
        assertThat(actual).isFalse()
    }

    @Test
    fun `GIVEN steps of two orders marked completed WHEN reset THEN only that order cleared`() = runTest {
        // Arrange
        store.markCompleted(ORDER_ID, TERMS_STEP)
        store.markCompleted(ORDER_ID, SIGNATURE_STEP)
        store.markCompleted(ANOTHER_ORDER_ID, SIGNATURE_STEP)

        // Act
        store.reset(ORDER_ID)

        // Assert
        assertThat(store.isCompleted(ORDER_ID, TERMS_STEP)).isFalse()
        assertThat(store.isCompleted(ORDER_ID, SIGNATURE_STEP)).isFalse()
        assertThat(store.isCompleted(ANOTHER_ORDER_ID, SIGNATURE_STEP)).isTrue()
    }

    private companion object {
        const val ORDER_ID = "order-1"
        const val ANOTHER_ORDER_ID = "order-2"
        val TERMS_STEP = MoneyAccountEurActivationState.Issuing.Step.AWAITING_TERMS_ACCEPTANCE
        val SIGNATURE_STEP = MoneyAccountEurActivationState.Issuing.Step.AWAITING_WALLET_SIGNATURE
    }
}