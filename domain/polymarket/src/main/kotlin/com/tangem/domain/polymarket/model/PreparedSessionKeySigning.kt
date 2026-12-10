package com.tangem.domain.polymarket.model

import java.time.Duration
import java.time.Instant

data class PreparedSessionKeySigning(
    val route: PredictionOrderSigningRoute.Session,
    val validUntil: Instant,
)

data class PredictionOrderSessionKeyWindow(
    val window: Duration,
    val prepared: PreparedSessionKeySigning?,
)