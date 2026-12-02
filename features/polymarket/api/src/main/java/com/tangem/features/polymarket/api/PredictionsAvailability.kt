package com.tangem.features.polymarket.api

interface PredictionsAvailability {
    suspend fun isAvailable(): Boolean

    suspend fun isAvailableForSelectedWallet(): Boolean
}