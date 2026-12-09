package com.tangem.features.feed.components.market.details.portfolioblock.model

import androidx.compose.runtime.Stable
import androidx.compose.ui.text.SpanStyle
import com.tangem.blockchainsdk.compatibility.getTokenIdIfL2Network
import com.tangem.common.getTotalFiatAmount
import com.tangem.common.ui.tokens.getUnavailabilityReasonText
import com.tangem.common.ui.tokens.getUnavailabilityReasonTitle
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.navigation.Router
import com.tangem.core.ui.components.currency.icon.CurrencyIconState
import com.tangem.core.ui.format.bigdecimal.fiat
import com.tangem.core.ui.format.bigdecimal.formatStyled
import com.tangem.core.ui.message.DialogMessage
import com.tangem.core.ui.res.TangemTheme
import com.tangem.domain.account.models.AccountStatusList
import com.tangem.domain.account.status.supplier.MultiAccountStatusListSupplier
import com.tangem.domain.appcurrency.GetSelectedAppCurrencyUseCase
import com.tangem.domain.appcurrency.model.AppCurrency
import com.tangem.domain.balancehiding.GetBalanceHidingSettingsUseCase
import com.tangem.domain.markets.TokenMarketInfo
import com.tangem.domain.models.account.filterCryptoPortfolio
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.isLocked
import com.tangem.domain.models.wallet.isMultiCurrency
import com.tangem.domain.wallets.usecase.GetUserWalletUseCase
import com.tangem.domain.wallets.usecase.GetWalletsUseCase
import com.tangem.features.feed.FeedFeatureToggles
import com.tangem.features.feed.components.market.details.portfolioblock.PortfolioBlockComponent
import com.tangem.features.feed.components.market.details.portfolioblock.PortfolioBlockParentClickIntents
import com.tangem.features.feed.components.market.details.portfolioblock.ui.state.PortfolioBlockUM
import com.tangem.features.feed.impl.R
import com.tangem.features.feed.model.market.details.analytics.MarketDetailsAnalyticsEvent
import com.tangem.features.swap.SwapFeatureEntry
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.math.BigDecimal
import javax.inject.Inject

@Suppress("LongParameterList")
@OptIn(ExperimentalCoroutinesApi::class)
@Stable
@ModelScoped
internal class PortfolioBlockModel @Inject constructor(
    override val dispatchers: CoroutineDispatcherProvider,
    paramsContainer: ParamsContainer,
    private val allAccountSupplier: MultiAccountStatusListSupplier,
    private val getUserWalletUseCase: GetUserWalletUseCase,
    private val getSelectedAppCurrencyUseCase: GetSelectedAppCurrencyUseCase,
    private val getBalanceHidingSettingsUseCase: GetBalanceHidingSettingsUseCase,
    private val getWalletsUseCase: GetWalletsUseCase,
    private val swapSourceResolver: PortfolioSwapSourceResolver,
    private val swapSupportResolver: PortfolioSwapSupportResolver,
    private val router: Router,
    private val messageSender: UiMessageSender,
    private val analyticsEventHandler: AnalyticsEventHandler,
    feedFeatureToggles: FeedFeatureToggles,
    private val getMarketsAddFundsButtonVariant: GetMarketsAddFundsButtonVariantUseCase,
) : Model() {

    val state: StateFlow<PortfolioBlockUM>
        field = MutableStateFlow<PortfolioBlockUM>(PortfolioBlockUM.Hidden)

    val cryptoCurrencyIdState: StateFlow<CryptoCurrency.ID?>
        field = MutableStateFlow(null)

    private val params = paramsContainer.require<PortfolioBlockComponent.PortfolioBlockModelParams>()
    private val currencyRawId: CryptoCurrency.RawID = params.token.id
    private val parentRouter: PortfolioBlockParentClickIntents? = params.parentRouter
    private val isGetAndSwapToggleOn = feedFeatureToggles.isGetAndSwapPortfolioBlockEnabled
    private var variant: MarketsAddFundsButtonVariant? = null
    private val analyticsEventBuilder = MarketDetailsAnalyticsEvent.EventBuilder(token = params.token)

    private val tokenIcon: CurrencyIconState = CurrencyIconState.CoinIcon(
        url = params.token.imageUrl,
        fallbackResId = R.drawable.ic_custom_token_44,
        isGrayscale = false,
        shouldShowCustomBadge = false,
    )

    private val availableNetworks = MutableSharedFlow<List<TokenMarketInfo.Network>>(
        replay = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    init {
        combineData()
            .onEach { state.value = it }
            .flowOn(dispatchers.default)
            .launchIn(modelScope)
    }

    fun setTokenNetworks(networks: List<TokenMarketInfo.Network>) {
        availableNetworks.tryEmit(networks)
    }

    fun setNoNetworksAvailable() {
        availableNetworks.tryEmit(emptyList())
    }

    private fun combineData(): Flow<PortfolioBlockUM> {
        return availableNetworks.transformLatest { networks ->
            if (networks.isEmpty()) {
                emit(PortfolioBlockUM.Unsupported(tokenIcon = tokenIcon))
            } else {
                emitAll(portfolioFlow().distinctUntilChanged())
            }
        }.distinctUntilChanged()
    }

    private fun portfolioFlow(): Flow<PortfolioBlockUM> {
        val portfolioDataFlow = allAccountSupplier().flatMapLatest { accountStatusLists ->
            val walletFlows = accountStatusLists.map { accountStatusList ->
                getUserWalletUseCase.invokeFlow(accountStatusList.userWalletId)
                    .mapNotNull { it.getOrNull() }
                    .map { wallet ->
                        WalletPortfolio(
                            userWallet = wallet,
                            currencies = accountStatusList.filterByRawId(),
                        )
                    }
            }
            if (walletFlows.isEmpty()) {
                flowOf(emptyList())
            } else {
                combine(walletFlows) { it.toList() }
            }
        }.distinctUntilChanged()

        return combine(
            flow = portfolioDataFlow,
            flow2 = getSelectedAppCurrencyUseCase.invokeOrDefault(),
            flow3 = getBalanceHidingSettingsUseCase.isBalanceHidden(),
            flow4 = isEligibleForGetAndSwapFlow(),
        ) { portfolios, appCurrency, isBalanceHidden, isEligibleForGetAndSwap ->
            PortfolioSnapshot(
                portfolios = portfolios,
                appCurrency = appCurrency,
                isBalanceHidden = isBalanceHidden,
                isEligibleForGetAndSwap = isEligibleForGetAndSwap,
            )
        }.flatMapLatest { snapshot ->
            if (snapshot.isEligibleForGetAndSwap && snapshot.isBlockShown && isTreatment()) {
                getAndSwapStateFlow(snapshot)
            } else {
                flowOf(buildState(snapshot.portfolios, snapshot.appCurrency, snapshot.isBalanceHidden))
            }
        }.distinctUntilChanged()
    }

    private suspend fun isTreatment(): Boolean {
        val resolved = variant ?: getMarketsAddFundsButtonVariant().also { variant = it }
        return resolved == MarketsAddFundsButtonVariant.TREATMENT
    }

    private fun isEligibleForGetAndSwapFlow(): Flow<Boolean> {
        if (!isGetAndSwapToggleOn) return flowOf(false)

        return getWalletsUseCase()
            .map { wallets -> wallets.all { it.isMultiCurrency } }
            .distinctUntilChanged()
    }

    private fun AccountStatusList.filterByRawId(): List<CryptoCurrencyStatus> {
        return accountStatuses.filterCryptoPortfolio().flatMap { accountStatus ->
            accountStatus.tokenList.flattenCurrencies().filter { status ->
                val statusRawId = status.currency.id.rawCurrencyId ?: return@filter false
                getTokenIdIfL2Network(statusRawId.value) == currencyRawId.value
            }
        }
    }

    private fun buildState(
        portfolios: List<WalletPortfolio>,
        appCurrency: AppCurrency,
        isBalanceHidden: Boolean,
    ): PortfolioBlockUM {
        val allCurrencies = portfolios.flatMap { it.currencies }
        val hasMultiCurrencyWallet = portfolios.any { it.userWallet.isMultiCurrency }

        if (allCurrencies.isEmpty()) {
            return if (hasMultiCurrencyWallet) {
                PortfolioBlockUM.AddToken(
                    tokenIcon = tokenIcon,
                    onAddClick = { parentRouter?.openAddToPortfolioDirect() },
                )
            } else {
                PortfolioBlockUM.Unsupported(tokenIcon = tokenIcon)
            }
        }

        cryptoCurrencyIdState.update { it ?: allCurrencies.first().currency.id }

        val formattedBalance = formatTotalBalance(allCurrencies, appCurrency)

        val firstCurrency = allCurrencies.first().currency

        return PortfolioBlockUM.Content(
            totalBalance = formattedBalance,
            tokensInPortfolioCount = allCurrencies.size,
            tokenIcon = tokenIcon,
            tokenName = firstCurrency.name,
            tokenSymbol = firstCurrency.symbol,
            isBalanceHidden = isBalanceHidden,
            onRowClick = { parentRouter?.openAddToPortfolioViaUserPortfolio(currencyRawId) },
            onAddFundsClick = { parentRouter?.openAddFunds(currencyRawId) },
        )
    }

    private fun getAndSwapStateFlow(snapshot: PortfolioSnapshot): Flow<PortfolioBlockUM> {
        val portfolios = snapshot.portfolios
        val allCurrencies = portfolios.flatMap { it.currencies }

        if (allCurrencies.isEmpty()) {
            val state = if (portfolios.any { it.userWallet.isMultiCurrency }) {
                PortfolioBlockUM.GetToken(
                    tokenName = params.token.name,
                    onClick = { parentRouter?.openAddToPortfolioDirect() },
                )
            } else {
                PortfolioBlockUM.Unsupported(tokenIcon = tokenIcon)
            }
            return flowOf(state)
        }

        cryptoCurrencyIdState.update { it ?: allCurrencies.first().currency.id }

        val unlockedPortfolios = portfolios.filterNot { it.userWallet.isLocked }
        val unlockedCurrencies = unlockedPortfolios.flatMap { it.currencies }

        return when (unlockedCurrencies.resolveFunding()) {
            PortfolioFunding.UNKNOWN -> flowOf(PortfolioBlockUM.Hidden)
            PortfolioFunding.UNFUNDED -> flowOf(
                PortfolioBlockUM.GetToken(
                    tokenName = params.token.name,
                    onClick = { parentRouter?.openAddFunds(currencyRawId) },
                ),
            )
            PortfolioFunding.FUNDED -> swapSupportResolver.observe(unlockedPortfolios.toHoldings()).map { swapSupport ->
                buildFundedState(snapshot = snapshot, currencies = unlockedCurrencies, swapSupport = swapSupport)
            }
        }
    }

    private fun buildFundedState(
        snapshot: PortfolioSnapshot,
        currencies: List<CryptoCurrencyStatus>,
        swapSupport: SwapSupport,
    ): PortfolioBlockUM {
        val action = when (swapSupport) {
            SwapSupport.UNKNOWN -> return PortfolioBlockUM.Hidden
            SwapSupport.SUPPORTED -> PortfolioBlockUM.FundedAction.Swap(
                onClick = { onSwapClick(snapshot.portfolios) },
            )
            SwapSupport.UNSUPPORTED -> PortfolioBlockUM.FundedAction.AddFunds(
                onClick = { parentRouter?.openAddFunds(currencyRawId) },
            )
        }

        return PortfolioBlockUM.Funded(
            totalBalance = formatTotalBalance(currencies, snapshot.appCurrency),
            isBalanceHidden = snapshot.isBalanceHidden,
            onRowClick = { parentRouter?.openAddToPortfolioViaUserPortfolio(currencyRawId) },
            action = action,
        )
    }

    private fun onSwapClick(portfolios: List<WalletPortfolio>) {
        analyticsEventHandler.send(analyticsEventBuilder.portfolioSwapClicked())

        modelScope.launch {
            when (val source = swapSourceResolver.resolve(portfolios.toHoldings())) {
                is SwapSource.Available -> router.push(
                    SwapFeatureEntry(
                        userWalletId = source.holding.userWallet.walletId,
                        fromCryptoCurrency = source.holding.status.currency,
                        screenSource = AnalyticsParam.ScreensSources.Market.value,
                    ),
                )
                is SwapSource.Unavailable -> messageSender.send(
                    DialogMessage(
                        message = source.reason.getUnavailabilityReasonText(),
                        title = source.reason.getUnavailabilityReasonTitle(),
                    ),
                )
                null -> Unit
            }
        }
    }

    private fun formatTotalBalance(currencies: List<CryptoCurrencyStatus>, appCurrency: AppCurrency) =
        currencies.mapNotNull { it.getTotalFiatAmount() }
            .fold(BigDecimal.ZERO, BigDecimal::add)
            .formatStyled {
                fiat(
                    fiatCurrencyCode = appCurrency.code,
                    fiatCurrencySymbol = appCurrency.symbol,
                    spanStyleReference = { SpanStyle(color = TangemTheme.colors3.text.secondary) },
                )
            }
}

private data class WalletPortfolio(
    val userWallet: UserWallet,
    val currencies: List<CryptoCurrencyStatus>,
)

private data class PortfolioSnapshot(
    val portfolios: List<WalletPortfolio>,
    val appCurrency: AppCurrency,
    val isBalanceHidden: Boolean,
    val isEligibleForGetAndSwap: Boolean,
) {
    val isBlockShown: Boolean
        get() = portfolios.any { it.userWallet.isMultiCurrency } || portfolios.any { it.currencies.isNotEmpty() }
}

private fun List<WalletPortfolio>.toHoldings(): List<PortfolioHolding> = flatMap { portfolio ->
    portfolio.currencies.map { PortfolioHolding(userWallet = portfolio.userWallet, status = it) }
}