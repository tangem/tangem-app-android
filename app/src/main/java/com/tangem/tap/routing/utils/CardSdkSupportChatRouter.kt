package com.tangem.tap.routing.utils

import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsParam.ScreensSources
import com.tangem.core.analytics.models.Basic
import com.tangem.core.navigation.Router
import com.tangem.domain.feedback.GetWalletMetaInfoUseCase
import com.tangem.domain.feedback.models.WalletMetaInfo
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.wallets.usecase.GetWalletsUseCase
import com.tangem.feature.usedesk.api.UsedeskFeatureEntry
import com.tangem.sdk.CardSdkSupportRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class CardSdkSupportChatRouter @Inject constructor(
    private val getWalletsUseCase: GetWalletsUseCase,
    private val getWalletMetaInfoUseCase: GetWalletMetaInfoUseCase,
    private val analyticsEventHandler: AnalyticsEventHandler,
) {

    private val requests = MutableSharedFlow<CardSdkSupportRequest>(extraBufferCapacity = 1)

    fun request(request: CardSdkSupportRequest) {
        requests.tryEmit(request)
    }

    fun observe(scope: CoroutineScope, router: Router) {
        requests
            .onEach { request -> openChat(request, router) }
            .launchIn(scope)
    }

    private suspend fun openChat(request: CardSdkSupportRequest, router: Router) {
        val source = request.toScreenSource()
        analyticsEventHandler.send(Basic.ButtonSupport(source))
        router.push(UsedeskFeatureEntry(walletMetaInfo = findWalletMetaInfo(request), source = source))
    }

    private suspend fun findWalletMetaInfo(request: CardSdkSupportRequest): WalletMetaInfo {
        val wallet = request.cardIdOrNull()?.let { findColdWallet(it) } ?: return WalletMetaInfo(userWalletId = null)
        return getWalletMetaInfoUseCase(wallet.walletId).getOrNull() ?: WalletMetaInfo(userWalletId = null)
    }

    private suspend fun findColdWallet(cardId: String): UserWallet.Cold? {
        return getWalletsUseCase().first()
            .filterIsInstance<UserWallet.Cold>()
            .firstOrNull { wallet -> wallet.cardId == cardId || cardId in wallet.cardsInWallet }
    }

    private fun CardSdkSupportRequest.toScreenSource(): ScreensSources = when (this) {
        CardSdkSupportRequest.AlreadyActivated -> ScreensSources.ExistingWallet
        is CardSdkSupportRequest.EnterUserCode -> ScreensSources.AccessCode
        is CardSdkSupportRequest.ResetUserCode -> ScreensSources.AccessCodeRecovery
    }

    private fun CardSdkSupportRequest.cardIdOrNull(): String? = when (this) {
        CardSdkSupportRequest.AlreadyActivated -> null
        is CardSdkSupportRequest.EnterUserCode -> cardId
        is CardSdkSupportRequest.ResetUserCode -> cardId
    }
}