package com.tangem.features.txhistory.model

import arrow.core.getOrElse
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.decompose.navigation.Router
import com.tangem.domain.express.models.ExchangeTransaction
import com.tangem.domain.feedback.GetWalletMetaInfoUseCase
import com.tangem.domain.feedback.models.SupportChatSwapInfo
import com.tangem.domain.feedback.models.WalletMetaInfo
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.txhistory.model.ExpressTx
import com.tangem.feature.usedesk.api.UsedeskFeatureEntry
import com.tangem.features.txhistory.converter.SwapSupportInfoConverter
import com.tangem.utils.converter.Converter
import com.tangem.utils.logging.TangemLogger

internal class SwapSupportChatOpener(
    private val getWalletMetaInfoUseCase: GetWalletMetaInfoUseCase,
    private val router: Router,
    private val infoConverter: Converter<ExchangeTransaction, SupportChatSwapInfo> = SwapSupportInfoConverter(),
) {

    suspend fun open(userWalletId: UserWalletId, swap: ExpressTx.Swap) {
        val metaInfo = getWalletMetaInfoUseCase(userWalletId).getOrElse { error ->
            TangemLogger.e("Failed to load the wallet info for the support chat, opening it without", error)
            WalletMetaInfo(userWalletId = userWalletId)
        }
        router.push(
            UsedeskFeatureEntry(
                walletMetaInfo = metaInfo,
                source = AnalyticsParam.ScreensSources.Swap,
                swap = infoConverter.convert(swap.tx),
            ),
        )
    }
}