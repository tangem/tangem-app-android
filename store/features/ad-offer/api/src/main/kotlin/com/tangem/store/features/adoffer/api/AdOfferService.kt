package com.tangem.store.features.adoffer.api

interface AdOfferService {

    fun start()

    /**
     * Suspends while the start screen may still open with the offer: until it is ready, AppsFlyer has nothing for it
     * or the time budget runs out. Returns at once when the feature is off or the wait has already ended in this
     * process, since recreating the activity is not a new launch. The load itself goes on after a timeout.
     */
    suspend fun awaitStartOffer()

    /**
     * The offer the start screen opens with instead of its video, or null when there is none or the feature is off.

     */
    fun takeStartScreenOffer(): StartScreenAdOffer?
}