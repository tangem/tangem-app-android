package com.tangem.store.features.adoffer.api

import kotlinx.coroutines.flow.Flow

interface AdOfferService {

    /** The offer while it is ready and not yet shown: an opened start screen swaps its video for it. */
    val readyOffer: Flow<AdOfferUM?>

    fun start()

    /**
     * Suspends while the start screen may still open with the offer: until it is ready, AppsFlyer has nothing for it
     * or the time budget runs out. Returns at once when the feature is off or the wait has already ended in this
     * process, since recreating the activity is not a new launch. The load itself goes on after a timeout.
     */
    suspend fun awaitStartOffer()

    /** The offer the start screen opens with instead of its video: a ready one or the one shown in this process. */
    fun startScreenOffer(): AdOfferUM?

    /** Marks the ready offer shown; false when it is not ready, so the showing is reported once. */
    fun claimStartScreenOffer(offerKey: String): Boolean
}