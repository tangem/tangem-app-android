package com.tangem.domain.moneyaccount.usecase

import com.tangem.domain.models.account.PaymentAccountStatusValue
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.tangempay.flow.PaymentAccountStatusSupplier
import com.tangem.domain.tangempay.repository.TangemPayWithdrawRepository
import com.tangem.domain.tangempay.usecase.RestoreActiveCardOrdersUseCase
import com.tangem.domain.tangempay.usecase.bankofframp.ReportMoonpayTransferSentUseCase
import com.tangem.domain.tangempay.usecase.order.RestoreOrdersUseCase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch

@Suppress("LongParameterList")
class RunTangemPayMainSyncUseCase(
    private val tangemPayWithdrawRepository: TangemPayWithdrawRepository,
    private val restoreActiveCardOrdersUseCase: RestoreActiveCardOrdersUseCase,
    private val restoreOrdersUseCase: RestoreOrdersUseCase,
    private val pollTangemPayAccountStatusesUseCase: PollTangemPayAccountStatusesUseCase,
    private val paymentAccountStatusSupplier: PaymentAccountStatusSupplier,
    private val reportMoonpayTransferSentUseCase: ReportMoonpayTransferSentUseCase,
) {

    operator fun invoke(userWallet: UserWallet): Flow<Unit> = channelFlow {
        launch {
            // TODO: Doston move this logic to proper place(e.g. WalletBalanceFetcher)
            tangemPayWithdrawRepository.pollWithdrawOrdersIfNeeds(userWallet)
        }
        launch {
            restoreActiveCardOrdersUseCase(userWallet.walletId)
        }
        launch {
            reportMoonpayTransferSentUseCase.reportSigned(userWallet.walletId)
        }
        restoreOrdersOnSync(userWallet = userWallet, coroutineScope = this)
        pollTangemPayAccountStatusesUseCase(userWallet.walletId).launchIn(this)
    }

    private fun restoreOrdersOnSync(userWallet: UserWallet, coroutineScope: CoroutineScope) {
        paymentAccountStatusSupplier.invoke(userWalletId = userWallet.walletId)
            .map { it.value !is PaymentAccountStatusValue.Error.NotSynced }
            .distinctUntilChanged()
            .filter { isSynced -> isSynced }
            .onEach { restoreOrdersUseCase(userWallet.walletId) }
            .launchIn(coroutineScope)
    }
}