package com.tangem.features.polymarket.api

import com.tangem.core.ui.message.SnackbarMessage
import kotlinx.coroutines.flow.Flow

interface PolymarketFastTradingOutcomeToasts {

    fun observe(): Flow<SnackbarMessage>
}