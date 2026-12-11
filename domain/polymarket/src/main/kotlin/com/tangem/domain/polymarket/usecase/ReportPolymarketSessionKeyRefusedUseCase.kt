package com.tangem.domain.polymarket.usecase

import com.tangem.domain.polymarket.model.PolymarketAddresses
import com.tangem.domain.polymarket.model.PolymarketClobIdentity
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeyStateService
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeyTradingStore
import com.tangem.utils.logging.TangemLogger

class ReportPolymarketSessionKeyRefusedUseCase(
    private val tradingStore: PolymarketSessionKeyTradingStore,
    private val stateService: PolymarketSessionKeyStateService,
) {

    suspend operator fun invoke(
        addresses: PolymarketAddresses,
        identity: PolymarketClobIdentity.Session,
        reason: String,
    ) {
        TangemLogger.e("Session key ${identity.address} is out of trading: $reason")
        tradingStore.markRefused(addresses.userWalletId, identity.address)
        stateService.refresh(addresses.userWalletId)
    }
}