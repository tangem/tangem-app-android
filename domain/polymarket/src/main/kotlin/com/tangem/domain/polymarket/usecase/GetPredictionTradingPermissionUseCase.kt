package com.tangem.domain.polymarket.usecase

import com.tangem.domain.polymarket.model.PolymarketGeoblock
import com.tangem.domain.polymarket.model.PredictionTradingPermission

class GetPredictionTradingPermissionUseCase(
    private val checkGeoblock: CheckPolymarketGeoblockUseCase,
) {

    suspend operator fun invoke(): PredictionTradingPermission = when (checkGeoblock().getOrNull()) {
        PolymarketGeoblock.ALLOWED -> PredictionTradingPermission.ALLOWED
        PolymarketGeoblock.BLOCKED -> PredictionTradingPermission.RESTRICTED
        PolymarketGeoblock.UNRECOGNIZED_RESPONSE,
        PolymarketGeoblock.NO_RESPONSE,
        null,
        -> PredictionTradingPermission.UNKNOWN
    }
}