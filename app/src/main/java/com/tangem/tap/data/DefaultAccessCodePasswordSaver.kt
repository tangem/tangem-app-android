package com.tangem.tap.data

import com.tangem.common.core.ProductType
import com.tangem.core.decompose.utils.ForegroundActivityProvider
import com.tangem.sdk.api.AccessCodePasswordSaver
import com.tangem.sdk.api.AccessCodeSaveResult
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.withContext
import javax.inject.Inject
import com.tangem.sdk.passwordmanager.AccessCodeSaveResult as CardSdkAccessCodeSaveResult

internal class DefaultAccessCodePasswordSaver @Inject constructor(
    private val cardSdkProvider: DefaultCardSdkProvider,
    private val foregroundActivityProvider: ForegroundActivityProvider,
    private val dispatchers: CoroutineDispatcherProvider,
) : AccessCodePasswordSaver {

    override suspend fun offerToSave(cardId: String, isRing: Boolean, accessCode: String): AccessCodeSaveResult {
        return withContext(dispatchers.main) {
            val activity = foregroundActivityProvider.foregroundActivity
            if (activity == null) {
                TangemLogger.e("Cannot offer to save the access code: no foreground activity")
                AccessCodeSaveResult.NotShown
            } else {
                cardSdkProvider.accessCodePasswordSaver.offerToSave(
                    activity = activity,
                    cardId = cardId,
                    productType = if (isRing) ProductType.RING else ProductType.CARD,
                    accessCode = accessCode,
                    cardIdDisplayFormat = cardSdkProvider.sdk.config.cardIdDisplayFormat,
                ).toSaveResult()
            }
        }
    }

    private fun CardSdkAccessCodeSaveResult.toSaveResult(): AccessCodeSaveResult = when (this) {
        CardSdkAccessCodeSaveResult.Saved -> AccessCodeSaveResult.Saved
        CardSdkAccessCodeSaveResult.Dismissed -> AccessCodeSaveResult.Dismissed
        CardSdkAccessCodeSaveResult.NotShown -> AccessCodeSaveResult.NotShown
    }
}