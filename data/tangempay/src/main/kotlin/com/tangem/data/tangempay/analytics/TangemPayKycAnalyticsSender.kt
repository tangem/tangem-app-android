package com.tangem.data.tangempay.analytics

import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.domain.models.kyc.KycStatus
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.TangemPayAnalyticsEvents
import com.tangem.domain.tangempay.model.CustomerSummary
import com.tangem.domain.tangempay.repository.TangemPayKycStore
import com.tangem.utils.coroutines.runSuspendCatching
import com.tangem.utils.logging.TangemLogger
import javax.inject.Inject

internal class TangemPayKycAnalyticsSender @Inject constructor(
    private val analytics: AnalyticsEventHandler,
    private val kycStore: TangemPayKycStore,
) {

    suspend fun onCustomerInfoFetched(userWalletId: UserWalletId, kycStatus: KycStatus) {
        if (kycStatus == KycStatus.UNKNOWN) return

        val isStatusChanged = rememberKycStatus(userWalletId, kycStatus)
        when (kycStatus) {
            KycStatus.APPROVED -> analytics.send(TangemPayAnalyticsEvents.KycPassedAndOrderCreated())
            KycStatus.REJECTED -> if (isStatusChanged) analytics.send(TangemPayAnalyticsEvents.KycRejected())
            KycStatus.UNKNOWN,
            KycStatus.REQUIRED,
            KycStatus.INIT,
            KycStatus.PENDING,
            -> Unit
        }
    }

    suspend fun onSummaryFetched(userWalletId: UserWalletId, summary: CustomerSummary) {
        val kycStatus = summary.kycStatus.toKycStatus() ?: return

        val isStatusChanged = rememberKycStatus(userWalletId, kycStatus)
        if (kycStatus == KycStatus.REJECTED && isStatusChanged) {
            analytics.send(TangemPayAnalyticsEvents.KycRejected())
        }
    }

    private suspend fun rememberKycStatus(userWalletId: UserWalletId, kycStatus: KycStatus): Boolean {
        return runSuspendCatching { kycStore.getAndSetKycStatus(userWalletId, kycStatus) != kycStatus }
            .onFailure { TangemLogger.e("Failed to remember the KYC status of $userWalletId", it) }
            .getOrDefault(false)
    }

    private fun CustomerSummary.KycStatus.toKycStatus(): KycStatus? = when (this) {
        CustomerSummary.KycStatus.REQUIRED -> KycStatus.REQUIRED
        CustomerSummary.KycStatus.IN_PROGRESS -> KycStatus.PENDING
        CustomerSummary.KycStatus.APPROVED -> KycStatus.APPROVED
        CustomerSummary.KycStatus.DECLINED -> KycStatus.REJECTED
        CustomerSummary.KycStatus.UNKNOWN -> null
    }
}