package com.tangem.features.managetokens.choosetoken.model

import androidx.annotation.StringRes
import com.arkivanov.decompose.router.slot.SlotNavigation
import com.arkivanov.decompose.router.slot.activate
import com.arkivanov.decompose.router.slot.dismiss
import com.tangem.common.ui.notifications.NotificationId
import com.tangem.common.ui.notifications.NotificationUM
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.decompose.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.ui.components.fields.entity.SearchBarUM
import com.tangem.domain.managetokens.model.ManagedCryptoCurrency
import com.tangem.domain.markets.RawMarketToken
import com.tangem.domain.markets.TokenMarketInfo
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.features.commonfeatures.api.addtoportfolio.AddToPortfolioManager
import com.tangem.core.ui.event.consumedEvent
import com.tangem.core.ui.event.triggeredEvent
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.message.SnackbarMessage
import com.tangem.domain.notifications.SetShouldShowNotificationUseCase
import com.tangem.features.managetokens.choosetoken.entity.ChooseManageTokensBottomSheetConfig
import com.tangem.features.managetokens.choosetoken.entity.ChooseManagedTokenUM
import com.tangem.features.managetokens.component.ChooseManagedTokensComponent
import com.tangem.features.managetokens.component.ChooseManagedTokensComponent.Source
import com.tangem.features.managetokens.component.ManageTokensMode
import com.tangem.features.managetokens.component.ManageTokensSource
import com.tangem.features.managetokens.component.analytics.CommonManageTokensAnalyticEvents
import com.tangem.features.managetokens.entity.item.CurrencyItemUM
import com.tangem.features.managetokens.entity.item.CurrencyItemUM.Basic
import com.tangem.features.managetokens.entity.managetokens.ManageTokensTopBarUM
import com.tangem.features.managetokens.entity.managetokens.ManageTokensUM
import com.tangem.features.managetokens.impl.R
import com.tangem.features.managetokens.utils.list.ManageTokensListManager
import com.tangem.features.managetokens.utils.list.ManageTokensUseCasesFacade
import com.tangem.features.managetokens.utils.list.getLoadingItems
import com.tangem.features.swap.SwapFeatureEntry
import com.tangem.pagination.BatchFetchResult
import com.tangem.pagination.PaginationStatus
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import com.tangem.utils.logging.TangemLogger
import javax.inject.Inject

@Suppress("LongParameterList")
@ModelScoped
internal class ChooseManagedTokensModel @Inject constructor(
    private val router: Router,
    override val dispatchers: CoroutineDispatcherProvider,
    private val uiMessageSender: UiMessageSender,
    private val setShouldShowNotificationUseCase: SetShouldShowNotificationUseCase,
    private val analyticsEventHandler: AnalyticsEventHandler,
    paramsContainer: ParamsContainer,
    manageTokensUseCasesFacadeFactory: ManageTokensUseCasesFacade.Factory,
    manageTokensListManagerFactory: ManageTokensListManager.Factory,
    addToPortfolioManagerFactory: AddToPortfolioManager.Factory,
) : Model() {

    private val params: ChooseManagedTokensComponent.Params = paramsContainer.require()

    val addToPortfolioManager: AddToPortfolioManager = addToPortfolioManagerFactory.create(
        scope = modelScope,
        settings = AddToPortfolioManager.Settings.ChooseToken,
        analyticsParams = AddToPortfolioManager.AnalyticsParams(
            source = AnalyticsParam.ScreensSources.Send.value,
        ),
    )

    private val manageTokensMode = ManageTokensMode.Account(params.userWalletId)

    private val useCasesFacade: ManageTokensUseCasesFacade = manageTokensUseCasesFacadeFactory
        .create(mode = manageTokensMode)

    val bottomSheetNavigation: SlotNavigation<ChooseManageTokensBottomSheetConfig> = SlotNavigation()
    val uiState: StateFlow<ChooseManagedTokenUM>
        field = MutableStateFlow<ChooseManagedTokenUM>(createReadContentModel())

    private val manageTokensListManager = manageTokensListManagerFactory.create(
        scope = modelScope,
        source = ManageTokensSource.SEND_VIA_SWAP,
        mode = ManageTokensMode.None,
        useCasesFacade = useCasesFacade,
        onCurrencySelect = { token ->
            bottomSheetNavigation.activate(
                ChooseManageTokensBottomSheetConfig.SwapTokensBottomSheetConfig(
                    userWalletId = params.userWalletId,
                    initialCurrency = params.initialCurrency,
                    selectedCurrency = params.selectedCurrency,
                    token = token,
                    isSearchedToken = uiState.value.readContent.search.isActive,
                ),
            )
        },
    )

    init {
        manageTokensListManager.uiItems
            .onEach { items -> updateItems(items) }
            .launchIn(modelScope)

        manageTokensListManager.paginationStatus
            .onEach { status -> updatePaginationStatus(status) }
            .launchIn(modelScope)

        observeSearchQueryChanges()

        addToPortfolioManager.onSuccessAdded.receiveAsFlow()
            .onEach { result -> navigateToSwap(toCryptoCurrency = result.addedCurrency.currency) }
            .launchIn(modelScope)
        addToPortfolioManager.onDismiss.receiveAsFlow()
            .onEach { bottomSheetNavigation.dismiss() }
            .launchIn(modelScope)

        modelScope.launch {
            manageTokensListManager.launchPagination(isCollapsed = false)
        }
    }

    /**
     * Invoked from the Send-with-Swap "Swap token" notice when the token is only swappable in the regular
     * Swap flow. If the token isn't added to the wallet yet, shows the add-to-portfolio bottom sheet first;
     * otherwise opens the Swap screen directly with [targetCurrency] pre-selected as TO.
     */
    fun onSwapTokenClick(token: ManagedCryptoCurrency.Token, targetCurrency: CryptoCurrency) {
        if (token.isAdded) {
            navigateToSwap(toCryptoCurrency = targetCurrency)
        } else {
            addToPortfolioManager.setTokenNetworks(token.toMarketNetworks())
            addToPortfolioManager.setTokenParams(token.toRawMarketToken())
            bottomSheetNavigation.activate(ChooseManageTokensBottomSheetConfig.AddToPortfolioBottomSheetConfig)
        }
    }

    private fun navigateToSwap(toCryptoCurrency: CryptoCurrency) {
        bottomSheetNavigation.dismiss()
        router.push(
            SwapFeatureEntry(
                userWalletId = params.userWalletId,
                fromCryptoCurrency = params.initialCurrency,
                toCryptoCurrency = toCryptoCurrency,
                screenSource = AnalyticsParam.ScreensSources.Send.value,
                fromCurrencyPosition = SwapFeatureEntry.CurrencyPosition.FROM,
            ),
        )
    }

    private fun ManagedCryptoCurrency.Token.toRawMarketToken(): RawMarketToken = RawMarketToken(
        id = CryptoCurrency.RawID(id.value),
        name = name,
        symbol = symbol,
    )

    private fun ManagedCryptoCurrency.Token.toMarketNetworks(): List<TokenMarketInfo.Network> {
        return availableNetworks.map { sourceNetwork ->
            TokenMarketInfo.Network(
                networkId = sourceNetwork.network.rawId,
                isExchangeable = false,
                contractAddress = (sourceNetwork as? ManagedCryptoCurrency.SourceNetwork.Default)?.contractAddress,
                decimalCount = sourceNetwork.decimals,
            )
        }
    }

    private fun createReadContentModel(): ChooseManagedTokenUM {
        return ChooseManagedTokenUM(
            notificationUM = getNotification(),
            readContent = ManageTokensUM.ReadContent(
                popBack = { params.callback?.onBack() ?: router.pop() },
                isInitialBatchLoading = true,
                isNextBatchLoading = false,
                items = getLoadingItems(),
                topBar = ManageTokensTopBarUM.ReadContent(
                    title = resourceReference(R.string.common_choose_token),
                    onBackButtonClick = { params.callback?.onBack() ?: router.pop() },
                ),
                search = SearchBarUM(
                    placeholderText = resourceReference(R.string.common_search),
                    query = "",
                    onQueryChange = ::searchCurrencies,
                    isActive = false,
                    onActiveChange = ::toggleSearchBar,
                ),
                loadMore = ::loadMoreItems,
            ),
        )
    }

    private fun getNotification(): NotificationUM? {
        return if (params.source == Source.SendViaSwap && params.shouldShowSendViaSwapNotification) {
            ChooseManagedTokensNotificationUM.SendViaSwap(onCloseClick = ::removeNotification)
        } else {
            null
        }
    }

    private fun removeNotification() {
        modelScope.launch {
            setShouldShowNotificationUseCase(NotificationId.SendViaSwapTokenSelectorNotification.key, false)
            uiState.update { it.copy(notificationUM = null) }
        }
    }

    @OptIn(FlowPreview::class)
    private fun observeSearchQueryChanges() {
        uiState
            .distinctUntilChanged { old, new ->
                if (!new.readContent.search.isActive && old.readContent.search.isActive) {
                    analyticsEventHandler.send(
                        CommonManageTokensAnalyticEvents.TokenSearched(
                            categoryName = params.analyticsCategoryName,
                            token = null,
                            blockchain = null,
                            isTokenChosen = false,
                        ),
                    )
                }

                // It's also used to skip search activation to avoid searching an empty query
                old.readContent.search.query == new.readContent.search.query && new.readContent.search.isActive
            }
            .transform { state ->
                val query = state.readContent.search.query

                if (state.readContent.search.isActive) {
                    emit(query)
                }
            }
            .sample(periodMillis = 1_000)
            .onEach { query -> manageTokensListManager.search(query = query) }
            .launchIn(modelScope)
    }

    private fun updateItems(items: ImmutableList<CurrencyItemUM>) {
        uiState.update { state ->
            state.copy(
                readContent = state.readContent.copy(
                    items = items.filterNot { currency ->
                        val availableNetworks = (currency as? Basic)?.networks as? Basic.NetworksUM.Expanded

                        // Check whether currency is initial token
                        val isToken = currency.id.value == params.initialCurrency.id.rawCurrencyId?.value

                        // Ensure that initial token network is filtered out and network list is empty
                        val paramsRawId = params.initialCurrency.network.id.rawId
                        val isEmptyNetworks = availableNetworks?.networks?.filterNot { network ->
                            network.id == paramsRawId.value
                        }.isNullOrEmpty()

                        // Filter out currency from display
                        isToken && isEmptyNetworks
                    }.toPersistentList(),
                ),
            )
        }
    }

    private fun consumeScrollToTopEvent() {
        uiState.update { state ->
            state.copy(
                readContent = state.readContent.copy(scrollToTop = consumedEvent()),
            )
        }
    }

    private fun updatePaginationStatus(status: PaginationStatus<*>) {
        uiState.update { state ->
            val readContent = state.readContent
            when (status) {
                is PaginationStatus.None,
                is PaginationStatus.InitialLoading,
                -> {
                    if (readContent.search.isActive) {
                        state.copy(
                            readContent = readContent.copy(items = getLoadingItems()),
                        )
                    } else {
                        state.copy(
                            readContent = readContent.copy(
                                items = getLoadingItems(),
                                isInitialBatchLoading = true,
                            ),
                        )
                    }
                }
                is PaginationStatus.NextBatchLoading -> state.copy(
                    readContent = readContent.copy(isNextBatchLoading = true),
                )
                is PaginationStatus.InitialLoadingError -> {
                    val message = SnackbarMessage(
                        message = status.throwable.localizedMessage
                            ?.let(::stringReference)
                            ?: resourceReference(R.string.common_error),
                    )
                    uiMessageSender.send(message)

                    state.copy(
                        readContent = readContent.copy(
                            isInitialBatchLoading = false,
                            isNextBatchLoading = false,
                        ),
                    )
                }
                is PaginationStatus.Paginating -> {
                    (status.lastResult as? BatchFetchResult.Error)?.let { fetchError ->
                        TangemLogger.e("Error", fetchError.throwable)
                    }

                    state.copy(
                        readContent = readContent.copy(
                            isInitialBatchLoading = false,
                            isNextBatchLoading = false,
                            scrollToTop = if (readContent.isInitialBatchLoading && readContent.items.isNotEmpty()) {
                                triggeredEvent(
                                    data = Unit,
                                    onConsume = ::consumeScrollToTopEvent,
                                )
                            } else {
                                readContent.scrollToTop
                            },
                        ),
                    )
                }
                is PaginationStatus.EndOfPagination -> {
                    state.copy(
                        readContent = readContent.copy(
                            isInitialBatchLoading = false,
                            isNextBatchLoading = false,
                        ),
                    )
                }
            }
        }
    }

    private fun searchCurrencies(query: String) {
        uiState.update { state ->
            state.copy(
                readContent = state.readContent.copy(
                    search = state.readContent.search.copy(
                        query = query,
                        isActive = true,
                    ),
                ),
            )
        }
    }

    private fun toggleSearchBar(isActive: Boolean) {
        if (isActive) {
            analyticsEventHandler.send(
                CommonManageTokensAnalyticEvents.TokenSearchClicked(params.analyticsCategoryName),
            )
        }
        uiState.update { state ->
            @StringRes val placeholderTextRes = if (isActive) {
                R.string.manage_tokens_search_placeholder
            } else {
                R.string.common_search
            }

            state.copy(
                readContent = state.readContent.copy(
                    search = state.readContent.search.copy(
                        placeholderText = resourceReference(placeholderTextRes),
                        isActive = isActive,
                    ),
                ),
            )
        }
    }

    private fun loadMoreItems(): Boolean {
        val state = uiState.value
        if (state.readContent.isInitialBatchLoading || state.readContent.isNextBatchLoading) return false

        modelScope.launch {
            manageTokensListManager.loadMore(query = state.readContent.search.query)
        }

        return true
    }
}