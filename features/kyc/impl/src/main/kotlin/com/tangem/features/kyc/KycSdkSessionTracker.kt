package com.tangem.features.kyc

import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.domain.models.kyc.KycOrigin
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.KycSdkState
import com.tangem.domain.tangempay.TangemPayAnalyticsEvents
import com.tangem.domain.tangempay.repository.TangemPayKycStore
import com.tangem.utils.coroutines.AppCoroutineScope
import com.tangem.utils.coroutines.runSuspendCatching
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class KycSdkSessionTracker @Inject constructor(
    private val appScope: AppCoroutineScope,
    private val kycStore: TangemPayKycStore,
    private val analytics: AnalyticsEventHandler,
) {

    private val latestStates = ConcurrentHashMap<UserWalletId, KycSdkState>()
    private val saveMutex = Mutex()

    fun onStateChanged(userWalletId: UserWalletId, state: KycSdkState) {
        latestStates[userWalletId] = state
        appScope.launch { saveLatestState(userWalletId) }
    }

    fun onClosed(origin: KycOrigin, status: TangemPayAnalyticsEvents.KycSdkStatus) {
        analytics.send(
            TangemPayAnalyticsEvents.KycSdkClosed(status = status, source = origin.source, kycCase = origin.kycCase),
        )
    }

    private suspend fun saveLatestState(userWalletId: UserWalletId) {
        saveMutex.withLock {
            val state = latestStates[userWalletId] ?: return

            runSuspendCatching { kycStore.saveSdkState(userWalletId, state) }
                .onFailure { TangemLogger.e("Failed to save KYC SDK state", it) }
        }
    }
}