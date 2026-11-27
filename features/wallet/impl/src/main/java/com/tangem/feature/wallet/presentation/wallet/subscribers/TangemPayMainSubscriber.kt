package com.tangem.feature.wallet.presentation.wallet.subscribers

import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.moneyaccount.flow.MoneyAccountStatusSupplier
import com.tangem.domain.moneyaccount.usecase.RunTangemPayMainSyncUseCase
import com.tangem.domain.tangempay.flow.PaymentAccountStatusSupplier
import com.tangem.feature.wallet.presentation.wallet.analytics.utils.WalletTangemPayAnalyticsEventSender
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.*

internal class TangemPayMainSubscriber @AssistedInject constructor(
    @Assisted private val userWallet: UserWallet,
    private val runTangemPayMainSyncUseCase: RunTangemPayMainSyncUseCase,
    private val paymentAccountStatusSupplier: PaymentAccountStatusSupplier,
    private val moneyAccountStatusSupplier: MoneyAccountStatusSupplier,
    private val analytics: WalletTangemPayAnalyticsEventSender,
) : WalletSubscriber() {

    override fun create(coroutineScope: CoroutineScope): Flow<*> = channelFlow<Any> {
        runTangemPayMainSyncUseCase(userWallet).launchIn(this)
        subscribeToMoneyAccountStatus(this)
        subscribeToPaymentAccountStatus(this)
    }

    private fun subscribeToPaymentAccountStatus(coroutineScope: CoroutineScope) {
        paymentAccountStatusSupplier.invoke(userWalletId = userWallet.walletId)
            .distinctUntilChanged()
            .onEach(analytics::send)
            .launchIn(coroutineScope)
    }

    private fun subscribeToMoneyAccountStatus(coroutineScope: CoroutineScope) {
        moneyAccountStatusSupplier.invoke(userWalletId = userWallet.walletId)
            .distinctUntilChanged()
            .onEach(analytics::send)
            .launchIn(coroutineScope)
    }

    @AssistedFactory
    interface Factory {
        fun create(userWallet: UserWallet): TangemPayMainSubscriber
    }
}