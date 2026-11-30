package com.tangem.features.polymarket.impl.fasttrading.model

import com.tangem.domain.polymarket.interactor.PolymarketSessionKeyOverview
import com.tangem.domain.polymarket.model.PolymarketSessionKey
import com.tangem.domain.polymarket.model.PolymarketSessionKeyStatus
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeyDeviceState
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeyReconciliation
import com.tangem.domain.polymarket.sessionkey.operation.PolymarketSessionKeyOperation
import com.tangem.domain.polymarket.sessionkey.operation.PolymarketSessionKeyOperationStage
import com.tangem.features.polymarket.impl.fasttrading.ui.state.FastTradingActivateBannerUM
import com.tangem.features.polymarket.impl.fasttrading.ui.state.FastTradingKeyRowUM
import com.tangem.features.polymarket.impl.fasttrading.ui.state.FastTradingThisDeviceNoticeUM

internal data class FastTradingThisDeviceSection(
    val rows: List<FastTradingKeyRowUM>,
    val activateBanner: FastTradingActivateBannerUM?,
    val notice: FastTradingThisDeviceNoticeUM?,
) {

    companion object {
        val STATUS_UNAVAILABLE = FastTradingThisDeviceSection(
            rows = emptyList(),
            activateBanner = null,
            notice = FastTradingThisDeviceNoticeUM.StatusUnavailable,
        )
    }
}

internal fun PolymarketSessionKeyOverview.isExchangeUnreadable(): Boolean {
    if (assessment.reconciliation != PolymarketSessionKeyReconciliation.Unavailable) return false
    return when (val state = assessment.deviceState) {
        is PolymarketSessionKeyDeviceState.Replace -> true
        is PolymarketSessionKeyDeviceState.Reenable -> state.sessionKey.status == PolymarketSessionKeyStatus.FAILED
        else -> false
    }
}

internal fun activateBannerOf(
    isActivationOffered: Boolean,
    operation: PolymarketSessionKeyOperation?,
): FastTradingActivateBannerUM? = when {
    !isActivationOffered -> null
    operation == null -> FastTradingActivateBannerUM(isLoading = false, isEnabled = true)
    operation.request.isStartedFromRow -> null
    !operation.request.isActivation -> FastTradingActivateBannerUM(isLoading = false, isEnabled = false)
    operation.stage == PolymarketSessionKeyOperationStage.SIGNING -> {
        FastTradingActivateBannerUM(isLoading = true, isEnabled = false)
    }
    else -> null
}

internal fun PolymarketSessionKeyDeviceState.isActivationOffered(): Boolean = when (this) {
    PolymarketSessionKeyDeviceState.OfferEnable,
    is PolymarketSessionKeyDeviceState.Reenable,
    is PolymarketSessionKeyDeviceState.RepairByRenewal,
    is PolymarketSessionKeyDeviceState.Replace,
    -> true
    is PolymarketSessionKeyDeviceState.Enabling,
    is PolymarketSessionKeyDeviceState.Revoking,
    is PolymarketSessionKeyDeviceState.Active,
    is PolymarketSessionKeyDeviceState.Disabled,
    is PolymarketSessionKeyDeviceState.RenewalRequired,
    is PolymarketSessionKeyDeviceState.WaitingForPrevious,
    -> false
}

internal fun PolymarketSessionKeyDeviceState.isHeldBack(
    operation: PolymarketSessionKeyOperation?,
    settlingKey: PolymarketSessionKey?,
): Boolean = operation == null && settlingKey != null && isActivationOffered()

internal fun pendingChangeNoticeOf(
    settlingKey: PolymarketSessionKey?,
    deviceState: PolymarketSessionKeyDeviceState,
): FastTradingThisDeviceNoticeUM {
    val isRevocationPending = settlingKey?.status == PolymarketSessionKeyStatus.REVOKING && !deviceState.hasLiveOwnKey()
    return if (isRevocationPending) {
        FastTradingThisDeviceNoticeUM.RevocationPending
    } else {
        FastTradingThisDeviceNoticeUM.ChangeInProgress
    }
}

private fun PolymarketSessionKeyDeviceState.hasLiveOwnKey(): Boolean = this is PolymarketSessionKeyDeviceState.Active ||
    this is PolymarketSessionKeyDeviceState.Disabled ||
    this is PolymarketSessionKeyDeviceState.RenewalRequired