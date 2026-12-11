package com.tangem.feature.referral.mainbutton

import androidx.datastore.preferences.core.emptyPreferences
import com.google.common.truth.Truth.assertThat
import com.tangem.test.core.datastore.MockStateDataStore
import com.tangem.test.core.datastore.createAppPreferencesStore
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours

internal class ReferralButtonAnimationStoreTest {

    private var now = 0L
    private val store = ReferralButtonAnimationStore(
        appPreferencesStore = createAppPreferencesStore(
            dispatchers = TestingCoroutineDispatcherProvider(),
            preferencesDataStore = MockStateDataStore(emptyPreferences()),
        ),
        currentTimeProvider = { now },
    )

    @Test
    fun `GIVEN animation never shown WHEN isAnimationDue THEN true`() = runTest {
        assertThat(store.isAnimationDue()).isTrue()
    }

    @Test
    fun `GIVEN shown less than a week ago WHEN isAnimationDue THEN false`() = runTest {
        // Arrange
        store.markAnimationShown()
        passTime(7.days - 1.hours)

        // Act
        val actual = store.isAnimationDue()

        // Assert
        assertThat(actual).isFalse()
    }

    @Test
    fun `GIVEN shown a week ago WHEN isAnimationDue THEN true`() = runTest {
        // Arrange
        store.markAnimationShown()
        passTime(7.days)

        // Act
        val actual = store.isAnimationDue()

        // Assert
        assertThat(actual).isTrue()
    }

    private fun passTime(duration: Duration) {
        now += duration.inWholeMilliseconds
    }
}