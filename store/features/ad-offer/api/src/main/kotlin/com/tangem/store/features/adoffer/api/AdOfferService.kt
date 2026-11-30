package com.tangem.store.features.adoffer.api

interface AdOfferService {

    fun start()

    /**
     * Suspends while the start screen may still open with the offer: until it is ready, AppsFlyer has nothing for it
     * or the time budget runs out. The load itself goes on after a timeout.
     */
    suspend fun awaitStartOffer()
}