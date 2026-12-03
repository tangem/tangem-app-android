package com.tangem.features.moneyaccount.details.addfunds.options

import androidx.compose.runtime.Stable
import arrow.core.Either
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.domain.moneyaccount.analytics.MoneyAccountAnalyticsEvents
import com.tangem.domain.moneyaccount.MoneyAccountFeatureToggles
import com.tangem.domain.moneyaccount.usecase.GetBankDetailsUseCase
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.domain.models.tangempay.TangemPayProduct
import com.tangem.domain.tangempay.model.BankCredentials
import com.tangem.domain.tangempay.model.BankDetails
import com.tangem.features.moneyaccount.details.addfunds.options.MoneyAccountAddFundsOptionsUMConverter.Input
import com.tangem.utils.annotations.RemoveWithToggle
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@Stable
@ModelScoped
internal class MoneyAccountAddFundsOptionsModel @Inject constructor(
    paramsContainer: ParamsContainer,
    override val dispatchers: CoroutineDispatcherProvider,
    private val analytics: AnalyticsEventHandler,
    @RemoveWithToggle(toggleName = "AND_19752_BANK_DETAILS_SCREEN_LOADING_ENABLED")
    private val getBankDetailsUseCase: GetBankDetailsUseCase,
    private val moneyAccountFeatureToggles: MoneyAccountFeatureToggles,
) : Model() {

    private val params = paramsContainer.require<MoneyAccountAddFundsOptionsComponent.Params>()

    private val converter = MoneyAccountAddFundsOptionsUMConverter(
        depositAddress = params.depositAddress,
        product = params.product,
        onSwapClick = ::onSwapClick,
        onReceiveClick = ::onReceiveClick,
        onBankTransferClick = ::onBankTransferClick,
    )

    private val isEurAccount = params.product == TangemPayProduct.BANKING_ACCOUNT_EUR

    private val isBankDetailsLoadedOnScreen =
        isEurAccount || moneyAccountFeatureToggles.isBankDetailsScreenLoadingEnabled

    private val isSpeiOffered = !isEurAccount && moneyAccountFeatureToggles.isMxnEnabled

    private var input = Input(hasSpei = isBankDetailsLoadedOnScreen && isSpeiOffered)

    @RemoveWithToggle(toggleName = "AND_19752_BANK_DETAILS_SCREEN_LOADING_ENABLED")
    private val prefetchedBankCredentials: Deferred<Either<TangemPayApiError, List<BankCredentials>>>? =
        if (isSpeiOffered && !isBankDetailsLoadedOnScreen) {
            modelScope.async { loadBankCredentials() }
        } else {
            null
        }

    val uiState: StateFlow<MoneyAccountAddFundsOptionsUM>
        field = MutableStateFlow(converter.convert(input))

    init {
        analytics.send(MoneyAccountAnalyticsEvents.AddFundsScreenOpened())
        prefetchedBankCredentials?.let(::showRailsWhenLoaded)
    }

    fun onDismiss() {
        params.listener.onDismissAddFunds()
    }

    private fun onSwapClick() {
        sendMethodSelected(MoneyAccountAnalyticsEvents.AddFundsMethod.WALLET)
        params.listener.onSwapClick()
    }

    private fun onReceiveClick(depositAddress: String) {
        sendMethodSelected(MoneyAccountAnalyticsEvents.AddFundsMethod.EXTERNAL_WALLET)
        params.listener.onReceiveClick(depositAddress)
    }

    private fun onBankTransferClick() {
        if (isBankDetailsLoadedOnScreen) {
            sendMethodSelected(
                method = MoneyAccountAnalyticsEvents.AddFundsMethod.BANK_TRANSFER,
                currency = MoneyAccountAnalyticsEvents.DepositCurrency.EUR.takeIf { isEurAccount },
            )
            params.listener.onBankDetailsClick(params.product)
        } else {
            loadBankDetailsBeforeOpening()
        }
    }

    @RemoveWithToggle(toggleName = "AND_19752_BANK_DETAILS_SCREEN_LOADING_ENABLED")
    private fun loadBankDetailsBeforeOpening() {
        if (input.isBankTransferLoading) return
        val prefetch = prefetchedBankCredentials
        if (prefetch == null) sendMethodSelected(MoneyAccountAnalyticsEvents.AddFundsMethod.BANK_TRANSFER)
        updateInput { current -> current.copy(isBankTransferLoading = true) }
        modelScope.launch {
            val credentials = prefetch?.await()?.takeIf { it.isRight() } ?: loadBankCredentials()
            if (prefetch != null) {
                sendMethodSelected(
                    method = MoneyAccountAnalyticsEvents.AddFundsMethod.BANK_TRANSFER,
                    currency = credentials.getOrNull()?.let(MoneyAccountAnalyticsEvents.DepositCurrency::singleOf),
                )
            }
            credentials
                .onRight(params.listener::onBankDetailsLoaded)
                .onLeft {
                    updateInput { current -> current.copy(isBankTransferLoading = false) }
                    params.listener.onBankingDetailsLoadFailed()
                }
        }
    }

    @RemoveWithToggle(toggleName = "AND_19752_BANK_DETAILS_SCREEN_LOADING_ENABLED")
    private fun showRailsWhenLoaded(request: Deferred<Either<TangemPayApiError, List<BankCredentials>>>) {
        modelScope.launch {
            request.await().onRight { credentials ->
                updateInput { current -> current.copy(hasSpei = credentials.any(BankCredentials::isSpei)) }
            }
        }
    }

    @RemoveWithToggle(toggleName = "AND_19752_BANK_DETAILS_SCREEN_LOADING_ENABLED")
    private suspend fun loadBankCredentials(): Either<TangemPayApiError, List<BankCredentials>> {
        return getBankDetailsUseCase(userWalletId = params.userWalletId, product = TangemPayProduct.BANKING_ACCOUNT)
            .map(BankDetails::credentials)
    }

    private fun sendMethodSelected(
        method: MoneyAccountAnalyticsEvents.AddFundsMethod,
        currency: MoneyAccountAnalyticsEvents.DepositCurrency? = null,
    ) {
        analytics.send(MoneyAccountAnalyticsEvents.AddFundsMethodSelected(method = method, currency = currency))
    }

    private fun updateInput(transform: (Input) -> Input) {
        input = transform(input)
        uiState.value = converter.convert(input)
    }
}