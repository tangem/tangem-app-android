package com.tangem.features.earn.flow.impl.model

import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.domain.appcurrency.model.AppCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.features.earn.flow.api.EarnFinishedTxComponent
import com.tangem.features.earn.flow.impl.ui.state.EarnResultUM
import com.tangem.features.earn.product.api.product.EarnProduct
import com.tangem.features.earn.product.api.session.EarnFinishedTx
import com.tangem.features.earn.product.api.session.EarnFinishedTxLoader
import com.tangem.features.earn.product.api.session.EarnFlowExit
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import javax.inject.Inject

@Suppress("LongParameterList")
@ModelScoped
internal class EarnFinishedTxModel @Inject constructor(
    override val dispatchers: CoroutineDispatcherProvider,
    paramsContainer: ParamsContainer,
    private val loaders: Set<@JvmSuppressWildcards EarnFinishedTxLoader>,
    private val products: Set<@JvmSuppressWildcards EarnProduct>,
    private val statuses: EarnFlowStatuses,
    private val converter: EarnFlowConverter,
    private val links: EarnFlowLinks,
) : Model() {

    private val params: EarnFinishedTxComponent.Params = paramsContainer.require()

    val result: StateFlow<EarnResultUM?>
        field = MutableStateFlow(null)

    private val callbacks = EarnResultCallbacks(
        onInfoClick = {},
        onExit = ::finish,
        onExploreClick = links::open,
        onShareClick = links::share,
    )

    init {
        modelScope.launch { show() }
    }

    fun onBack() = finish(EarnFlowExit.Done)

    private suspend fun show() {
        val loaderParams = EarnFinishedTxLoader.Params(
            userWalletId = params.userWalletId,
            currency = params.currency,
            transactionId = params.transactionId,
        )
        val tx = loaders.firstNotNullOfOrNull { it.load(loaderParams) }
        val provider = tx?.let { products.firstOrNull { product -> product.id.value == it.productId.productKey } }
            ?.provider
        if (tx == null || provider == null) {
            TangemLogger.e("Earn: no product shows the finished operation ${params.transactionId}")
            finish(EarnFlowExit.Done)
            return
        }

        val explorerUrl = tx.explorerHash?.let { links.explorerUrl(txHash = it, currency = params.currency) }
        val product = EarnProduct.Params(
            userWalletId = params.userWalletId,
            currency = params.currency,
            productId = tx.productId,
        )
        combine(
            flow = statuses.currency(product),
            flow2 = statuses.appCurrency().onStart<AppCurrency?> { emit(null) },
        ) { status, appCurrency ->
            converter.result(
                result = tx.result,
                txStatus = tx.status,
                status = status,
                explorerUrl = explorerUrl,
                subtitle = tx.result.subtitle ?: tx.amountAndDate(status, appCurrency),
                provider = provider,
                callbacks = callbacks,
            )
        }.collect { result.value = it }
    }

    private fun EarnFinishedTx.amountAndDate(status: CryptoCurrencyStatus, appCurrency: AppCurrency?) =
        converter.amountAndDate(
            timestamp = timestamp?.toEpochMilliseconds(),
            amount = amount,
            status = status,
            appCurrency = appCurrency,
        )

    private fun finish(exit: EarnFlowExit) = params.callback.onFinished(exit)
}