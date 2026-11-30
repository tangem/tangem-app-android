package com.tangem.features.onboarding.v2.multiwallet.impl.common

import androidx.credentials.CreatePasswordRequest
import androidx.credentials.CredentialManager
import androidx.credentials.exceptions.CreateCredentialCancellationException
import com.tangem.core.decompose.utils.ForegroundActivityProvider
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext

/**
 * Offers to save the access code of a freshly backed up wallet to the device password manager (Google Password
 * Manager or a third-party provider) through the system Credential Manager sheet.
 *
 * The code is the same on every card of the set, so it is saved once, under the primary card: `Tangem ••0000`.
 * Saving is optional: a declined sheet, a device without a provider or a provider failure is logged and ignored.
 * The code never reaches the logs.
 */
internal class AccessCodePasswordSaver(
    private val credentialManager: CredentialManager,
    private val foregroundActivityProvider: ForegroundActivityProvider,
    private val dispatchers: CoroutineDispatcherProvider,
) {

    @Suppress("TooGenericExceptionCaught")
    suspend fun offerToSave(primaryCardId: String, accessCode: String) {
        withContext(dispatchers.main) {
            // read right before the call: the provider sheet needs an activity that is still alive
            val activity = foregroundActivityProvider.foregroundActivity
            if (activity == null) {
                TangemLogger.e("Cannot offer to save the access code: no foreground activity")
                return@withContext
            }

            try {
                credentialManager.createCredential(
                    context = activity,
                    request = CreatePasswordRequest(id = username(primaryCardId), password = accessCode),
                )
            } catch (e: CreateCredentialCancellationException) {
                TangemLogger.i("The user declined saving the access code")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // no provider, saving turned off, a provider without Google services throwing its own type
                TangemLogger.e("Saving the access code to the password manager failed", e)
            }
        }
    }

    private fun username(primaryCardId: String): String = "Tangem ••${primaryCardId.takeLast(CARD_ID_DIGITS)}"

    private companion object {
        const val CARD_ID_DIGITS = 4
    }
}