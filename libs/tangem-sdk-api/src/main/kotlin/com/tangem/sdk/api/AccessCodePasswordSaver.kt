package com.tangem.sdk.api

/** Offers to save an access code to the device password manager after it has been written to the card. */
interface AccessCodePasswordSaver {

    suspend fun offerToSave(cardId: String, isRing: Boolean, accessCode: String): AccessCodeSaveResult
}

enum class AccessCodeSaveResult {
    Saved,
    Dismissed,
    NotShown,
}