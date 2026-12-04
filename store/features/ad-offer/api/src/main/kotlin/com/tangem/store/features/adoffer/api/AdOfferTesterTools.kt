package com.tangem.store.features.adoffer.api

import kotlinx.coroutines.flow.Flow

interface AdOfferTesterTools {

    val storedKey: Flow<String?>

    suspend fun clearStoredKey()
}