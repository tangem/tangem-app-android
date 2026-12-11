package com.tangem.feature.wallet.presentation.wallet.domain

import com.tangem.common.ui.expressStatus.ExpressStatusBottomSheetConfig
import com.tangem.common.ui.expressStatus.state.ExpressTransactionStateUM
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.domain.onramp.GetOnrampStatusUseCase
import com.tangem.domain.onramp.OnrampRemoveTransactionUseCase
import com.tangem.domain.onramp.OnrampUpdateTransactionStatusUseCase
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.feature.wallet.presentation.wallet.state.WalletStateController
import com.tangem.feature.wallet.presentation.wallet.state.model.WalletState
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext
import com.tangem.utils.logging.TangemLogger
import javax.inject.Inject

@ModelScoped
internal class OnrampStatusFactory @Inject constructor(
    private val stateHolder: WalletStateController,
    private val onrampRemoveTransactionUseCase: OnrampRemoveTransactionUseCase,
    private val getOnrampStatusUseCase: GetOnrampStatusUseCase,
    private val onrampUpdateTransactionStatusUseCase: OnrampUpdateTransactionStatusUseCase,
    private val dispatchers: CoroutineDispatcherProvider,
) {

    suspend fun removeTransactionOnBottomSheetClosed(forceDispose: Boolean) {
        val state = stateHolder.getSelectedWallet()
        val bottomSheetConfig = state.bottomSheetConfig?.content as? ExpressStatusBottomSheetConfig ?: return
        val selectedTx = bottomSheetConfig.value as? ExpressTransactionStateUM.OnrampUM ?: return

        if (selectedTx.activeStatus.isAutoDisposable || forceDispose) {
            onrampRemoveTransactionUseCase(txId = selectedTx.info.txId)
        }
    }

    suspend fun updateOnrmapTransactionStatuses(userWallet: UserWallet) = withContext(dispatchers.io) {
        val singleWalletState = stateHolder.getSelectedWallet() as? WalletState.SingleCurrency.Content
            ?: return@withContext

        singleWalletState.expressTxs.map { tx ->
            async {
                if (tx is ExpressTransactionStateUM.OnrampUM) {
                    updateOnrampTxStatus(userWallet, tx)
                }
            }
        }.awaitAll()
    }

    private suspend fun updateOnrampTxStatus(userWallet: UserWallet, onrampTx: ExpressTransactionStateUM.OnrampUM) {
        if (!onrampTx.activeStatus.isTerminal) {
            getOnrampStatusUseCase(userWallet = userWallet, onrampTx.info.txId).fold(
                ifLeft = {
                    TangemLogger.e("Couldn't update onramp status. $it")
                },
                ifRight = { statusModel ->
                    if (statusModel.status != onrampTx.activeStatus) {
                        onrampUpdateTransactionStatusUseCase(
                            txId = statusModel.txId,
                            externalTxUrl = statusModel.externalTxUrl.orEmpty(),
                            externalTxId = statusModel.externalTxId.orEmpty(),
                            status = statusModel.status,
                        )
                    }
                },
            )
        }
    }
}