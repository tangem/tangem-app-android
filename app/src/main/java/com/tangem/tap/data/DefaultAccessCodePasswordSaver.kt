package com.tangem.tap.data

import com.tangem.common.core.ProductType
import com.tangem.core.decompose.utils.ForegroundActivityProvider
import com.tangem.sdk.api.AccessCodePasswordSaver
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.withContext
import javax.inject.Inject

internal class DefaultAccessCodePasswordSaver @Inject constructor(
    private val cardSdkProvider: DefaultCardSdkProvider,
    private val foregroundActivityProvider: ForegroundActivityProvider,
    private val dispatchers: CoroutineDispatcherProvider,
) : AccessCodePasswordSaver {

    override suspend fun offerToSave(cardId: String, isRing: Boolean, accessCode: String) {
        withContext(dispatchers.main) {
            val activity = foregroundActivityProvider.foregroundActivity
            if (activity == null) {
                TangemLogger.e("Cannot offer to save the access code: no foreground activity")
                return@withContext
            }
            cardSdkProvider.accessCodePasswordSaver.offerToSave(
                activity = activity,
                cardId = cardId,
                productType = if (isRing) ProductType.RING else ProductType.CARD,
                accessCode = accessCode,
                cardIdDisplayFormat = cardSdkProvider.sdk.config.cardIdDisplayFormat,
            )
        }
    }
}