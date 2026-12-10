package com.tangem.domain.polymarket.model

import java.time.Instant

data class PreparedSessionKeySigning(
    val route: PredictionOrderSigningRoute.Session,
    val validUntil: Instant,
)

data class PredictionOrderSessionKeyWindow(
    val prepared: PreparedSessionKeySigning?,
    val closesAt: Instant,
)