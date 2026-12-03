package com.tangem.data.tangempay.store

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.preferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.kyc.KycStatus
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.KycSdkState
import com.tangem.spend.datasource.preferences.SpendPreferencesKeys
import com.tangem.test.core.datastore.MockStateDataStore
import com.tangem.test.core.datastore.createAppPreferencesStore
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

internal class DefaultTangemPayKycStoreTest {

    private val preferencesDataStore = MockStateDataStore(default = emptyPreferences())
    private val store = createStore(preferencesDataStore)

    @Nested
    inner class GetAndSetKycStatus {

        @Test
        fun `GIVEN no remembered status WHEN getAndSetKycStatus THEN returns null`() = runTest {
            // Act
            val previous = store.getAndSetKycStatus(WALLET_A, KycStatus.REJECTED)

            // Assert
            assertThat(previous).isNull()
        }

        @Test
        fun `GIVEN remembered status WHEN getAndSetKycStatus with the same status THEN returns it`() = runTest {
            // Arrange
            store.getAndSetKycStatus(WALLET_A, KycStatus.REJECTED)

            // Act
            val previous = store.getAndSetKycStatus(WALLET_A, KycStatus.REJECTED)

            // Assert
            assertThat(previous).isEqualTo(KycStatus.REJECTED)
        }

        @Test
        fun `GIVEN remembered status WHEN getAndSetKycStatus with another status THEN returns the old one`() =
            runTest {
                // Arrange
                store.getAndSetKycStatus(WALLET_A, KycStatus.PENDING)
                store.getAndSetKycStatus(WALLET_A, KycStatus.REJECTED)

                // Act
                val previous = store.getAndSetKycStatus(WALLET_A, KycStatus.APPROVED)

                // Assert
                assertThat(previous).isEqualTo(KycStatus.REJECTED)
            }

        @Test
        fun `GIVEN status remembered for one wallet WHEN getAndSetKycStatus for another wallet THEN returns null`() =
            runTest {
                // Arrange
                store.getAndSetKycStatus(WALLET_A, KycStatus.REJECTED)

                // Act
                val previous = store.getAndSetKycStatus(WALLET_B, KycStatus.REJECTED)

                // Assert
                assertThat(previous).isNull()
            }

        @Test
        fun `GIVEN remembered status WHEN a new store over the same data reads it THEN returns it`() = runTest {
            // Arrange
            store.getAndSetKycStatus(WALLET_A, KycStatus.REJECTED)

            // Act
            val previous = createStore(preferencesDataStore).getAndSetKycStatus(WALLET_A, KycStatus.PENDING)

            // Assert
            assertThat(previous).isEqualTo(KycStatus.REJECTED)
        }
    }

    @Nested
    inner class SdkState {

        @Test
        fun `GIVEN nothing saved WHEN getSdkState THEN null`() = runTest {
            // Act
            val actual = store.getSdkState(WALLET_A)

            // Assert
            assertThat(actual).isNull()
        }

        @Test
        fun `GIVEN saved sdk state WHEN getSdkState THEN the last saved state`() = runTest {
            // Arrange
            store.saveSdkState(WALLET_A, KycSdkState.INCOMPLETE)
            store.saveSdkState(WALLET_A, KycSdkState.PENDING)

            // Act
            val actual = store.getSdkState(WALLET_A)

            // Assert
            assertThat(actual).isEqualTo(KycSdkState.PENDING)
        }

        @Test
        fun `GIVEN sdk state saved for one wallet WHEN getSdkState for another wallet THEN null`() = runTest {
            // Arrange
            store.saveSdkState(WALLET_A, KycSdkState.PENDING)

            // Act
            val actual = store.getSdkState(WALLET_B)

            // Assert
            assertThat(actual).isNull()
        }

        @Test
        fun `GIVEN saved sdk state WHEN read by a new store over the same data THEN restored`() = runTest {
            // Arrange
            store.saveSdkState(WALLET_A, KycSdkState.TEMPORARILY_DECLINED)

            // Act
            val actual = createStore(preferencesDataStore).getSdkState(WALLET_A)

            // Assert
            assertThat(actual).isEqualTo(KycSdkState.TEMPORARILY_DECLINED)
        }

        @Test
        fun `GIVEN stored sdk state this build does not know WHEN getSdkState THEN null`() = runTest {
            // Arrange
            preferencesDataStore.updateData { preferences ->
                preferences.toMutablePreferences().apply { this[SDK_STATE_KEY_A] = "ON_HOLD" }
            }

            // Act
            val actual = store.getSdkState(WALLET_A)

            // Assert
            assertThat(actual).isNull()
        }
    }

    @Test
    fun `GIVEN kyc data of two wallets WHEN clear one wallet THEN only its data is removed`() = runTest {
        // Arrange
        store.getAndSetKycStatus(WALLET_A, KycStatus.REJECTED)
        store.saveSdkState(WALLET_A, KycSdkState.FINALLY_REJECTED)
        store.getAndSetKycStatus(WALLET_B, KycStatus.PENDING)
        store.saveSdkState(WALLET_B, KycSdkState.PENDING)

        // Act
        store.clear(WALLET_A)

        // Assert
        assertThat(preferencesDataStore.data.first()).isEqualTo(
            preferencesOf(LAST_STATUS_KEY_B to "PENDING", SDK_STATE_KEY_B to "PENDING"),
        )
    }

    @Test
    fun `GIVEN cleared wallet WHEN getAndSetKycStatus THEN returns null`() = runTest {
        // Arrange
        store.getAndSetKycStatus(WALLET_A, KycStatus.REJECTED)
        store.clear(WALLET_A)

        // Act
        val previous = store.getAndSetKycStatus(WALLET_A, KycStatus.REJECTED)

        // Assert
        assertThat(previous).isNull()
    }

    private fun createStore(preferencesDataStore: DataStore<Preferences>) = DefaultTangemPayKycStore(
        prefs = createAppPreferencesStore(
            dispatchers = TestingCoroutineDispatcherProvider(),
            preferencesDataStore = preferencesDataStore,
        ),
        spendPreferencesKeys = SpendPreferencesKeys(),
    )

    private companion object {
        val WALLET_A = UserWalletId("011")
        val WALLET_B = UserWalletId("022")
        val SDK_STATE_KEY_A = stringPreferencesKey("tangem_pay_kyc_sdk_state_011")
        val LAST_STATUS_KEY_B = stringPreferencesKey("tangem_pay_kyc_last_status_022")
        val SDK_STATE_KEY_B = stringPreferencesKey("tangem_pay_kyc_sdk_state_022")
    }
}