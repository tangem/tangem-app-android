package com.tangem.data.tangempay.store

import com.tangem.datasource.local.preferences.AppPreferencesStore
import com.tangem.domain.models.kyc.KycStatus
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.KycSdkState
import com.tangem.domain.tangempay.repository.TangemPayKycStore
import com.tangem.spend.datasource.preferences.SpendPreferencesKeys
import kotlinx.coroutines.flow.first

internal class DefaultTangemPayKycStore(
    private val prefs: AppPreferencesStore,
    private val spendPreferencesKeys: SpendPreferencesKeys,
) : TangemPayKycStore {

    override suspend fun getAndSetKycStatus(userWalletId: UserWalletId, status: KycStatus): KycStatus? {
        val key = spendPreferencesKeys.kycLastStatus(userWalletId)
        var previous: String? = null
        prefs.editData { preferences ->
            previous = preferences[key]
            preferences[key] = status.name
        }
        return KycStatus.entries.firstOrNull { it.name == previous }
    }

    override suspend fun getSdkState(userWalletId: UserWalletId): KycSdkState? {
        val stored = prefs.data.first()[spendPreferencesKeys.kycSdkState(userWalletId)]
        return KycSdkState.entries.firstOrNull { it.name == stored }
    }

    override suspend fun saveSdkState(userWalletId: UserWalletId, state: KycSdkState) {
        prefs.editData { preferences -> preferences[spendPreferencesKeys.kycSdkState(userWalletId)] = state.name }
    }

    override suspend fun clear(userWalletId: UserWalletId) {
        prefs.editData { preferences ->
            preferences.remove(spendPreferencesKeys.kycLastStatus(userWalletId))
            preferences.remove(spendPreferencesKeys.kycSdkState(userWalletId))
        }
    }
}