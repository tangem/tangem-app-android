package com.tangem.features.collectibles.impl.support

import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.domain.feedback.GetWalletMetaInfoUseCase
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.feature.usedesk.api.UsedeskFeatureEntry
import com.tangem.utils.logging.TangemLogger
import javax.inject.Inject

/** Builds the Get assistance route: the support chat tagged as Packs, with the Packs block in the attached logs. */
internal class CollectiblesSupportChatRouteFactory @Inject constructor(
    private val getWalletMetaInfoUseCase: GetWalletMetaInfoUseCase,
) {

    /** @param failedTxId the purchase the user asks about, so the logs list it alone; `null` lists all unfinished */
    suspend fun create(userWalletId: UserWalletId, failedTxId: String? = null): UsedeskFeatureEntry? {
        return getWalletMetaInfoUseCase(userWalletId)
            .onLeft { TangemLogger.e("Unable to open the Packs support chat", it) }
            .getOrNull()
            ?.let { metaInfo ->
                UsedeskFeatureEntry(
                    walletMetaInfo = metaInfo,
                    source = AnalyticsParam.ScreensSources.Collectibles,
                    subject = failedTxId,
                )
            }
    }
}