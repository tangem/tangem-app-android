package com.tangem.features.polymarket.impl.fasttrading.banner

import arrow.core.left
import com.tangem.core.navigation.Router
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.sessionkey.PolymarketFastTradingBanner
import com.tangem.domain.polymarket.usecase.DismissPolymarketFastTradingBannerUseCase
import com.tangem.domain.polymarket.usecase.ObservePolymarketFastTradingBannerUseCase
import com.tangem.domain.polymarket.usecase.RefreshPolymarketFastTradingUseCase
import com.tangem.domain.wallets.models.errors.GetUserWalletError
import com.tangem.domain.wallets.usecase.GetUserWalletUseCase
import com.tangem.features.polymarket.api.PolymarketFeatureToggles
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

internal class FakeFastTradingBanner(isFastOrdersEnabled: Boolean = true) {

    val banner = MutableStateFlow<PolymarketFastTradingBanner?>(value = null)
    val rechecks = slot<Flow<Unit>>()
    val observe: ObservePolymarketFastTradingBannerUseCase = mockk {
        every { this@mockk.invoke(any(), capture(rechecks), any()) } returns banner
    }
    val dismiss: DismissPolymarketFastTradingBannerUseCase = mockk {
        coEvery { this@mockk.invoke(any(), any()) } just Runs
    }
    val refresh: RefreshPolymarketFastTradingUseCase = mockk {
        coEvery { this@mockk.invoke(any()) } just Runs
    }
    val getUserWallet: GetUserWalletUseCase = mockk {
        every { this@mockk.invoke(any()) } returns GetUserWalletError.UserWalletNotFound.left()
    }
    val featureToggles: PolymarketFeatureToggles = mockk {
        every { isPolymarketFastOrdersEnabled } returns isFastOrdersEnabled
    }

    fun factory(dispatchers: CoroutineDispatcherProvider) = object : PolymarketFastTradingBannerController.Factory {
        override fun create(
            scope: CoroutineScope,
            userWalletId: UserWalletId,
            router: Router,
            onUnknownSignersReview: (() -> Unit)?,
        ) = PolymarketFastTradingBannerController(
            scope = scope,
            userWalletId = userWalletId,
            router = router,
            onUnknownSignersReview = onUnknownSignersReview,
            dispatchers = dispatchers,
            observeBanner = observe,
            dismissBanner = dismiss,
            refreshFastTrading = refresh,
            featureToggles = featureToggles,
            getUserWallet = getUserWallet,
        )
    }
}