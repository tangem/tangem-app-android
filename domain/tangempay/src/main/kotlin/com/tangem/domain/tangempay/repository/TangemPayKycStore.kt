package com.tangem.domain.tangempay.repository

import com.tangem.domain.models.kyc.KycStatus
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.KycSdkState

interface TangemPayKycStore {

    suspend fun getAndSetKycStatus(userWalletId: UserWalletId, status: KycStatus): KycStatus?

    suspend fun getSdkState(userWalletId: UserWalletId): KycSdkState?

    suspend fun saveSdkState(userWalletId: UserWalletId, state: KycSdkState)

    suspend fun clear(userWalletId: UserWalletId)
}