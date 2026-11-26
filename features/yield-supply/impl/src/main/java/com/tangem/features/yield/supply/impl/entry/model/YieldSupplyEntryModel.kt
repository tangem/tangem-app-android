package com.tangem.features.yield.supply.impl.entry.model

import arrow.core.getOrElse
import com.tangem.features.tokendetails.TokenDetailsFeatureEntry
import com.tangem.features.yield.supply.api.YieldSupplyFeatureEntry.AccountKind
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.decompose.navigation.Router
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.yield.supply.yieldSupply
import com.tangem.domain.moneyaccount.MoneyAccountFeatureToggles
import com.tangem.domain.tokens.model.details.NavigationAction
import com.tangem.domain.yield.supply.promo.usecase.IsYieldBoostPromoEnabledForTokenUseCase
import com.tangem.domain.yield.supply.usecase.YieldSupplyEnterStatusUseCase
import com.tangem.domain.yield.supply.usecase.YieldSupplyGetTokenStatusUseCase
import com.tangem.features.yield.supply.api.YieldSupplyEntryComponent
import com.tangem.features.yield.supply.api.entry.YieldSupplyEntryRoute
import com.tangem.features.yield.supply.impl.common.YieldSupplyCurrencyStatusResolver
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.tangem.utils.logging.TangemLogger
import javax.inject.Inject

@ModelScoped
@Suppress("LongParameterList")
internal class YieldSupplyEntryModel @Inject constructor(
    paramsContainer: ParamsContainer,
    override val dispatchers: CoroutineDispatcherProvider,
    private val router: Router,
    private val yieldSupplyEnterStatusUseCase: YieldSupplyEnterStatusUseCase,
    private val currencyStatusResolver: YieldSupplyCurrencyStatusResolver,
    private val isYieldBoostPromoEnabledForTokenUseCase: IsYieldBoostPromoEnabledForTokenUseCase,
    private val yieldSupplyGetTokenStatusUseCase: YieldSupplyGetTokenStatusUseCase,
    private val moneyAccountFeatureToggles: MoneyAccountFeatureToggles,
) : Model() {

    private val params = paramsContainer.require<YieldSupplyEntryComponent.Params>()

    val initialRoute: YieldSupplyEntryRoute = YieldSupplyEntryRoute.Empty

    init {
        navigateToInitialRoute()
    }

    private fun navigateToInitialRoute() {
        val userWalletId = params.userWalletId
        val cryptoCurrency = params.cryptoCurrency
        modelScope.launch(dispatchers.default) {
            // A Money flow can outlive the toggle that let Money details open it, if the toggle turns off meanwhile
            if (params.account == AccountKind.Money && !moneyAccountFeatureToggles.isYieldModeEnabled) {
                TangemLogger.i("Yield Mode for the Money account is off, closing ${cryptoCurrency.id}")
                withContext(dispatchers.mainImmediate) { router.pop() }
                return@launch
            }

            currencyStatusResolver.getSync(
                userWalletId = userWalletId,
                currency = cryptoCurrency,
                account = params.account,
            )
                .onNone {
                    TangemLogger.e("Failed to get CryptoCurrencyStatus: ${cryptoCurrency.id}")
                    withContext(dispatchers.mainImmediate) {
                        router.pop()
                    }
                }
                .onSome { cryptoCurrencyStatus ->
                    withContext(dispatchers.mainImmediate) {
                        val route = getInitialRoute(cryptoCurrencyStatus)
                        if (route != null) {
                            router.replaceCurrent(route)
                        }
                    }
                }
        }
    }

    private suspend fun getInitialRoute(cryptoCurrencyStatus: CryptoCurrencyStatus): YieldSupplyEntryRoute? {
        val userWalletId = params.userWalletId
        val cryptoCurrency = params.cryptoCurrency
        val token = cryptoCurrency as? CryptoCurrency.Token
        if (token == null) {
            router.pop()
            return null
        }

        val tokenEnterStatus = yieldSupplyEnterStatusUseCase(
            userWalletId = userWalletId,
            cryptoCurrencyStatus = cryptoCurrencyStatus,
        ).getOrNull()
        val isActiveYield = cryptoCurrencyStatus.value.yieldSupply?.isActive == true

        if (tokenEnterStatus != null) {
            // Outside the portfolio (Money) the account screen already shows the pending state; no token screen exists
            if (params.account.isHeldOutsidePortfolio) {
                router.pop()
                return null
            }
            router.replaceCurrent(
                TokenDetailsFeatureEntry(
                    userWalletId = userWalletId,
                    currency = token,
                    navigationAction = NavigationAction.YieldSupply(
                        isActive = isActiveYield,
                    ),
                ),
            )
            return null
        }

        return if (isActiveYield) {
            YieldSupplyEntryRoute.Active(cryptoCurrency = token)
        } else {
            val isPromoEnabled = isYieldBoostPromoEnabledForTokenUseCase(userWalletId, token).getOrElse { false }
            YieldSupplyEntryRoute.Promo(
                cryptoCurrency = token,
                apy = if (isPromoEnabled) baseApy(token) else params.apy,
                isPromoEnabled = isPromoEnabled,
            )
        }
    }

    /**
     * The boost promo multiplies the APY it is handed, so it must be handed the plain market rate: an incentivised
     * APY would be boosted on top of the incentive.
     */
    private suspend fun baseApy(token: CryptoCurrency.Token): String {
        val market = yieldSupplyGetTokenStatusUseCase(token)
            .onLeft { TangemLogger.e("Failed to get the base APY of ${token.id}", it) }
            .getOrNull()

        return market?.apy?.toString() ?: params.apy
    }
}