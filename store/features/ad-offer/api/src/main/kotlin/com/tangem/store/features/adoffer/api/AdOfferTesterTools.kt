package com.tangem.store.features.adoffer.api

import kotlinx.coroutines.flow.Flow

interface AdOfferTesterTools {

    val storedKey: Flow<String?>

    /** Hands the values to the app the way a deferred AppsFlyer deep link does, referral params included */
    fun sendAppsFlyerDeepLink(deepLinkValue: String?, deepLinkSub1: String?, deepLinkSub2: String?)

    suspend fun clearStoredKey()
}