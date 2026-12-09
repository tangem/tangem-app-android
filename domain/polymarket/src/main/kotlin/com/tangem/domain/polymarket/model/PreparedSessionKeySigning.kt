package com.tangem.domain.polymarket.model

import com.tangem.domain.models.wallet.UserWalletId
import java.time.Duration
import java.time.Instant

data class PreparedSessionKeySigning(
    val userWalletId: UserWalletId,
    val route: PredictionOrderSigningRoute.Session,
    val validUntil: Instant,
)

data class PredictionOrderSessionKeyWindow(
    val window: Duration,
    val prepared: PreparedSessionKeySigning?,
)