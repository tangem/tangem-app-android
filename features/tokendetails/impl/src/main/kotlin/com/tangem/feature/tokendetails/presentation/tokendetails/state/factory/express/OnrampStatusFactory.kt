package com.tangem.feature.tokendetails.presentation.tokendetails.state.factory.express

import com.tangem.utils.logging.TangemLogger
import com.tangem.common.ui.expressStatus.ExpressStatusBottomSheetConfig
import com.tangem.common.ui.expressStatus.state.ExpressTransactionStateUM
import com.tangem.common.ui.expressStatus.state.ExpressTransactionsBlockState
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.domain.appcurrency.model.AppCurrency
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.onramp.GetOnrampStatusUseCase
import com.tangem.domain.onramp.GetOnrampTransactionsUseCase
import com.tangem.domain.onramp.OnrampRemoveTransactionUseCase
import com.tangem.domain.onramp.OnrampUpdateTransactionStatusUseCase
import com.tangem.domain.onramp.model.OnrampStatus
import com.tangem.feature.tokendetails.presentation.tokendetails.model.ExpressTransactionsClickIntents
import com.tangem.feature.tokendetails.presentation.tokendetails.state.factory.TokenDetailsOnrampTransactionStateConverter
import com.tangem.utils.Provider
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

@Suppress("LongParameterList")
internal class OnrampStatusFactory @AssistedInject constructor(
    private val getOnrampTransactionsUseCase: GetOnrampTransactionsUseCase,
    private val getOnrampStatusUseCase: GetOnrampStatusUseCase,
    private val onrampRemoveTransactionUseCase: OnrampRemoveTransactionUseCase,
    private val onrampUpdateTransactionStatusUseCase: OnrampUpdateTransactionStatusUseCase,
    private val analyticsEventHandler: AnalyticsEventHandler,
    @Assisted private val currentStateProvider: Provider<ExpressTransactionsBlockState>,
    @Assisted private val cryptoCurrencyStatusProvider: Provider<CryptoCurrencyStatus?>,
    @Assisted private val appCurrencyProvider: Provider<AppCurrency>,
    @Assisted private val clickIntents: ExpressTransactionsClickIntents,
    @Assisted private val cryptoCurrency: CryptoCurrency,
    @Assisted private val userWallet: UserWallet,
) {

    private val onrampTransactionStateConverter by lazy(LazyThreadSafetyMode.NONE) {
        TokenDetailsOnrampTransactionStateConverter(
            clickIntents = clickIntents,
            cryptoCurrency = cryptoCurrency,
            cryptoCurrencyStatusProvider = cryptoCurrencyStatusProvider,
            appCurrencyProvider = appCurrencyProvider,
            analyticsEventHandler = analyticsEventHandler,
        )
    }

    operator fun invoke(): Flow<List<ExpressTransactionStateUM.OnrampUM>> {
        return getOnrampTransactionsUseCase(
            userWalletId = userWallet.walletId,
            cryptoCurrencyId = cryptoCurrency.id,
        ).map { maybeTransaction ->
            maybeTransaction.fold(
                ifRight = { onrampTxs ->
                    val transactions = onrampTransactionStateConverter.convertList(onrampTxs)
                    transactions.clearHiddenTerminal()
                    transactions
                },
                ifLeft = { persistentListOf() },
            )
        }
    }

    suspend fun removeTransactionOnBottomSheetClosed(isForceDispose: Boolean) {
        val state = currentStateProvider()
        val bottomSheetConfig = state.bottomSheetSlot?.config?.content as? ExpressStatusBottomSheetConfig ?: return
        val selectedTx = bottomSheetConfig.value as? ExpressTransactionStateUM.OnrampUM ?: return

        if (selectedTx.activeStatus.isAutoDisposable || isForceDispose) {
            onrampRemoveTransactionUseCase(txId = selectedTx.info.txId)
        }
    }

    suspend fun updateOnrmapTxStatus(onrampTx: ExpressTransactionStateUM.OnrampUM): ExpressTransactionStateUM.OnrampUM {
        return if (onrampTx.activeStatus.isTerminal) {
            onrampTx
        } else {
            getOnrampStatusUseCase(userWallet = userWallet, onrampTx.info.txId).fold(
                ifLeft = { error ->
                    TangemLogger.e("Couldn't update onramp status. $error")
                    onrampTx
                },
                ifRight = { statusModel ->
                    updateStoredStatusIfChanged(onrampTx, statusModel)
                    onrampTx.copy(
                        activeStatus = statusModel.status,
                        info = onrampTx.info.copy(
                            txExternalId = statusModel.externalTxId,
                            txExternalUrl = statusModel.externalTxUrl,
                        ),
                    )
                },
            )
        }
    }

    private suspend fun List<ExpressTransactionStateUM.OnrampUM>.clearHiddenTerminal() {
        this.filter { it.activeStatus.isHidden && it.activeStatus.isTerminal }
            .forEach { onrampRemoveTransactionUseCase(txId = it.info.txId) }
    }

    private suspend fun updateStoredStatusIfChanged(
        onrampTx: ExpressTransactionStateUM.OnrampUM,
        statusModel: OnrampStatus,
    ) {
        if (statusModel.status != onrampTx.activeStatus) {
            onrampUpdateTransactionStatusUseCase(
                txId = statusModel.txId,
                externalTxUrl = statusModel.externalTxUrl.orEmpty(),
                externalTxId = statusModel.externalTxId.orEmpty(),
                status = statusModel.status,
            )
        }
    }

    @AssistedFactory
    interface Factory {
        fun create(
            currentStateProvider: Provider<ExpressTransactionsBlockState>,
            cryptoCurrencyStatusProvider: Provider<CryptoCurrencyStatus?>,
            appCurrencyProvider: Provider<AppCurrency>,
            clickIntents: ExpressTransactionsClickIntents,
            cryptoCurrency: CryptoCurrency,
            userWallet: UserWallet,
        ): OnrampStatusFactory
    }
}