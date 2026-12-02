package com.tangem.features.onboarding.v2.multiwallet.impl.common

import androidx.credentials.CreatePasswordRequest
import androidx.credentials.CredentialManager
import androidx.credentials.exceptions.CreateCredentialCancellationException
import com.tangem.core.decompose.utils.ForegroundActivityProvider
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext

/** The code is the same on every card of the set, so it is saved once, under the primary card. */
internal class AccessCodePasswordSaver(
    private val credentialManager: CredentialManager,
    private val foregroundActivityProvider: ForegroundActivityProvider,
    private val dispatchers: CoroutineDispatcherProvider,
) {

    @Suppress("TooGenericExceptionCaught")
    suspend fun offerToSave(primaryCardId: String, isRing: Boolean, accessCode: String) {
        withContext(dispatchers.main) {
            val activity = foregroundActivityProvider.foregroundActivity
            if (activity == null) {
                TangemLogger.e("Cannot offer to save the access code: no foreground activity")
                return@withContext
            }

            try {
                credentialManager.createCredential(
                    context = activity,
                    request = CreatePasswordRequest(id = username(primaryCardId, isRing), password = accessCode),
                )
            } catch (e: CreateCredentialCancellationException) {
                TangemLogger.i("The user declined saving the access code")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // providers without Google services throw their own exception types
                TangemLogger.e("Saving the access code to the password manager failed", e)
            }
        }
    }

    private fun username(primaryCardId: String, isRing: Boolean): String {
        val product = if (isRing) "Tangem Ring" else "Tangem"
        return "$product ••${primaryCardId.takeLast(CARD_ID_DIGITS)}"
    }

    private companion object {
        const val CARD_ID_DIGITS = 4
    }
}