package com.tangem.features.polymarket.api

interface PredictionsAvailability {
    suspend fun isAvailable(): Boolean
}