package com.tangem.features.tangempay.card.details

import androidx.annotation.StringRes
import androidx.compose.runtime.Stable
import arrow.core.Either
import com.arkivanov.decompose.router.slot.SlotNavigation
import com.arkivanov.decompose.router.slot.activate
import com.arkivanov.decompose.router.slot.dismiss
import com.tangem.features.swap.SwapFeatureEntry
import com.tangem.features.swap.SwapFeatureEntry.AccountFlow
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.analytics.models.Basic
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.decompose.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.ui.ds.image.TangemIconUM
import com.tangem.core.ui.ds2.menu.TangemMenu
import com.tangem.core.ui.ds2.menu.tangemMenuUi
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.format.bigdecimal.fiat
import com.tangem.core.ui.format.bigdecimal.format
import com.tangem.core.ui.format.bigdecimal.getJavaCurrencyByCode
import com.tangem.core.ui.format.bigdecimal.optionalDecimals
import com.tangem.core.ui.message.SnackbarMessage
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_arrow_refresh_20
import com.tangem.core.ui.res.generated.icons.ic_gear_24
import com.tangem.core.ui.res.generated.icons.ic_snowflake_20
import com.tangem.core.ui.res.generated.icons.ic_trash_bin_20
import com.tangem.core.ui.test.TangemPayTestTags
import com.tangem.domain.feedback.SendFeedbackEmailUseCase
import com.tangem.domain.feedback.models.FeedbackEmailType
import com.tangem.domain.feedback.models.NoMailAppError
import com.tangem.domain.feedback.models.WalletMetaInfo
import com.tangem.domain.feedback.pay.PaySupportRouting
import com.tangem.domain.feedback.pay.PaySupportSource
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.TokenReceiveConfig
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.account.PaymentAccountStatusValue
import com.tangem.domain.models.account.TangemPayTariffPlanState
import com.tangem.domain.models.account.findCardWithId
import com.tangem.domain.models.tangempay.TangemPayCard
import com.tangem.domain.models.tangempay.TangemPayCardFrozenState
import com.tangem.domain.models.tangempay.TangemPayCardLimitPeriod
import com.tangem.domain.models.tangempay.TangemPayCardState
import com.tangem.domain.models.tangempay.TangemPayCardType
import com.tangem.domain.models.tangempay.isAwaitingActivation
import com.tangem.domain.models.tangempay.isFrozen
import com.tangem.domain.tangempay.TangemPayCurrencyFactory
import com.tangem.domain.tangempay.flow.PaymentAccountStatusFetcher
import com.tangem.domain.tangempay.flow.PaymentAccountStatusSupplier
import com.tangem.domain.tangempay.model.TangemPayTopUpData
import com.tangem.domain.tangempay.repository.OnboardingRepository
import com.tangem.domain.tangempay.repository.TangemPayCardDetailsRepository
import com.tangem.domain.tangempay.model.CashbackSummary
import com.tangem.domain.tangempay.usecase.ChangeCardFrozenStateUseCase
import com.tangem.domain.tangempay.usecase.GetBankCredentialsUseCase
import com.tangem.domain.tangempay.usecase.ObserveCashbackSummaryUseCase
import com.tangem.domain.tangempay.TangemPayAnalyticsEvents
import com.tangem.domain.tangempay.TangemPayAnalyticsEvents.CloseCardClicked.Source as CloseCardSource
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.features.tangempay.TangemPayFeatureToggles
import com.tangem.features.tangempay.account.TangemPayAccountDetailsInnerRoute
import com.tangem.features.tangempay.addfunds.AddFundsListener
import com.tangem.features.tangempay.card.closure.CloseCardConfirmListener
import com.tangem.features.tangempay.card.closure.CloseCardListener
import com.tangem.features.tangempay.card.closure.TangemPayCardCloseCoordinator
import com.tangem.features.tangempay.card.gpay.AddToGoogleWalletButtonState
import com.tangem.features.tangempay.card.gpay.AddToWalletBlockState
import com.tangem.features.tangempay.card.gpay.TangemPayAddToGoogleWalletController
import com.tangem.features.tangempay.card.gpay.TangemPayAddToGoogleWalletController.Entry as GoogleWalletEntry
import com.tangem.features.tangempay.card.pin.ViewPinListener
import com.tangem.features.tangempay.card.reissue.ReissueCardListener
import com.tangem.features.tangempay.common.PayMenuItems
import com.tangem.features.tangempay.common.TangemPayDetailsErrorType
import com.tangem.features.tangempay.common.TangemPayDropDownItemUM
import com.tangem.features.tangempay.common.TangemPayMessagesFactory
import com.tangem.features.tangempay.common.availableForWithdrawalOrZero
import com.tangem.features.tangempay.common.balanceOrNull
import com.tangem.features.tangempay.common.firstDepositAddress
import com.tangem.features.tangempay.common.ifLoadedOrNull
import com.tangem.features.tangempay.common.networksOrNull
import com.tangem.features.tangempay.common.tariffPlanState
import com.tangem.features.tangempay.common.userWalletId
import com.tangem.features.tangempay.details.impl.R
import com.tangem.features.tangempay.multichain.choosenetwork.ChooseNetworkListener
import com.tangem.features.tangempay.multichain.shouldUseChooseNetwork
import com.tangem.features.tangempay.orderCard.api.TangemPayOrderCardIntent
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.coroutines.JobHolder
import com.tangem.utils.coroutines.saveIn
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import com.tangem.core.ui.R as CoreUiR
import com.tangem.domain.tangempay.model.BankCredentials

@Suppress("LongParameterList", "LargeClass", "TooManyFunctions")
@Stable
@ModelScoped
internal class TangemPayCardPageModel @Inject constructor(
    paramsContainer: ParamsContainer,
    tangemPayCurrencyFactory: TangemPayCurrencyFactory,
    paymentAccountStatusSupplier: PaymentAccountStatusSupplier,
    private val paymentAccountStatusFetcher: PaymentAccountStatusFetcher,
    override val dispatchers: CoroutineDispatcherProvider,
    private val router: Router,
    private val analytics: AnalyticsEventHandler,
    private val sendFeedbackEmailUseCase: SendFeedbackEmailUseCase,
    private val cardDetailsRepository: TangemPayCardDetailsRepository,
    private val uiMessageSender: UiMessageSender,
    private val changeCardFrozenStateUseCase: ChangeCardFrozenStateUseCase,
    private val cardDetailsEventListener: CardDetailsEventListener,
    private val cardDetailsControllerFactory: TangemPayCardDetailsController.Factory,
    private val cardAuthenticator: TangemPayCardAuthenticator,
    private val onboardingRepository: OnboardingRepository,
    private val getBankCredentialsUseCase: GetBankCredentialsUseCase,
    private val tangemPayFeatureToggles: TangemPayFeatureToggles,
    private val closeCoordinator: TangemPayCardCloseCoordinator,
    private val paySupportRouting: PaySupportRouting,
    observeCashbackSummaryUseCase: ObserveCashbackSummaryUseCase,
    googleWalletControllerFactory: TangemPayAddToGoogleWalletController.Factory,
) : Model(),
    ViewPinListener,
    ReissueCardListener,
    AddFundsListener,
    CloseCardListener,
    CloseCardConfirmListener,
    ChooseNetworkListener {

    private val params: TangemPayCardPageComponent.Params = paramsContainer.require()

    private val addFundsJobHolder = JobHolder()
    private val reloadLimitsJobHolder = JobHolder()
    private val viewPinAuthJobHolder = JobHolder()
    private val frozenStateJobHolder = JobHolder()
    private val deliveryEmailJobHolder = JobHolder()

    private val currentStatus = MutableStateFlow(params.initialStatus)
    private val userWalletId = currentStatus.value.userWalletId

    private val deliveryEmail = MutableStateFlow(onboardingRepository.getSavedCustomerInfo(userWalletId)?.email)

    private val frozenStateChangingCardIds = MutableStateFlow<Set<String>>(emptySet())

    private var isDeliveryDetailsShown = false

    private var isCloseUnavailableShownSent = false

    private var closingCardIds: Set<String> = emptySet()

    private var isPendingActivationOpen = params.shouldOpenActivation &&
        params.initialStatus.ifLoadedOrNull { it.findCardWithId(params.cardId) } == null

    val selectedCardId: StateFlow<String>
        field = MutableStateFlow(params.cardId)

    private val cardControllers = linkedMapOf<String, TangemPayCardDetailsController>()

    private val isDetailsShown = MutableStateFlow(false)

    val cardControllersState: StateFlow<ImmutableList<TangemPayCardDetailsController>>
        field = MutableStateFlow(persistentListOf())

    private val cryptoCurrency = tangemPayCurrencyFactory.create(userWalletId)

    private val shouldShowGooglePayBanner = MutableStateFlow(false)

    private val googleWalletController = googleWalletControllerFactory.create(
        scope = modelScope,
        userWalletId = userWalletId,
    )

    val uiState: StateFlow<TangemPayCardPageUM>
        field = MutableStateFlow(
            TangemPayCardPageUM(
                onBackClick = router::pop,
                dailyLimitState = TangemPayDailyLimitBlockState.Loading,
                settings = persistentListOf(),
                menuItems = buildTopMenuItems(
                    isLastCard = params.initialStatus.ifLoadedOrNull { it.cards.isLastCard() } ?: false,
                    isAwaitingActivation = params.initialStatus
                        .ifLoadedOrNull { it.findCardWithId(params.cardId) }
                        ?.state
                        ?.isAwaitingActivation == true,
                ),
            ),
        )

    val bottomSheetNavigation: SlotNavigation<TangemPayCardNavigation> = SlotNavigation()

    init {
        analytics.send(TangemPayAnalyticsEvents.CardManagementScreenOpened())

        modelScope.launch {
            shouldShowGooglePayBanner.update {
                cardDetailsRepository.isAddToWalletDone(userWalletId).getOrNull() == false
            }
        }

        modelScope.launch { subscribeOnDetailsState() }

        if (tangemPayFeatureToggles.isCardActionsEnabled) {
            closeCoordinator.closedCards
                .filter { it.userWalletId == userWalletId }
                .onEach { onCardClosed(it.cardId) }
                .launchIn(modelScope)

            closeCoordinator.noMailAppCards
                .filter { it.userWalletId == userWalletId }
                .onEach { openPaySupportAddress(error = it.error, sourceId = PaySupportSource.CLOSE_CARD_ERROR.id) }
                .launchIn(modelScope)

            combine(
                flow = currentStatus,
                flow2 = observeCashbackSummaryUseCase(userWalletId).onStart { emit(null) },
            ) { status, cashbackSummary -> buildPayMenu(status = status, cashbackSummary = cashbackSummary) }
                .onEach { payMenu -> uiState.update { it.copy(payMenu = payMenu) } }
                .launchIn(modelScope)
        }

        combine(googleWalletController.entry, shouldShowGooglePayBanner) { entry, shouldShowBanner ->
            updateAddToWalletBlocks(entry = entry, shouldShowBanner = shouldShowBanner)
        }.launchIn(modelScope)

        paymentAccountStatusSupplier.invoke(userWalletId)
            .onEach { state ->
                currentStatus.update { state }
                syncCardControllers(state)
            }
            .launchIn(modelScope)

        combine(
            flow = currentStatus,
            flow2 = selectedCardId,
            flow3 = deliveryEmail,
            flow4 = isDetailsShown,
            flow5 = frozenStateChangingCardIds,
        ) { status, selectedId, email, isDetailsShown, frozenStateChangingCardIds ->
            updateSelectedCardUi(
                state = status,
                selectedId = selectedId,
                email = email,
                isDetailsShown = isDetailsShown,
                frozenStateChangingCardIds = frozenStateChangingCardIds,
            )
            openPendingActivation(status)
        }.launchIn(modelScope)
    }

    override fun onDestroy() {
        cardDetailsEventListener.send(CardDetailsEvent.HideAll)
        super.onDestroy()
    }

    fun onStart() {
        googleWalletController.onStart()
    }

    fun onStop() {
        cardDetailsEventListener.send(CardDetailsEvent.HideAll)
        googleWalletController.onStop()
    }

    private fun buildDailyLimitState(state: AccountStatus.Payment): TangemPayDailyLimitBlockState {
        val status = state.value
        val card = if (status is PaymentAccountStatusValue.Loaded && status.source == StatusSource.ACTUAL) {
            status.findCardWithId(selectedCardId.value)
        } else {
            null
        }
        val limit = card?.limit?.actualCardLimit?.takeIf { it.period == TangemPayCardLimitPeriod.DAY }
        val fiatCurrencyCode = (status as? PaymentAccountStatusValue.Loaded)?.balance?.fiatBalance?.currency
        return if (fiatCurrencyCode != null && limit != null) {
            TangemPayDailyLimitBlockState.Content(
                limit = limit.amount.format {
                    val symbol = getJavaCurrencyByCode(fiatCurrencyCode).symbol
                    fiat(fiatCurrencyCode, symbol).optionalDecimals()
                },
                onChangeClick = ::onClickLimitChange,
            )
        } else {
            TangemPayDailyLimitBlockState.Error(onReloadClick = ::onClickReloadLimits)
        }
    }

    /** Reports the card the user swiped to so per-card UI and reveal target it. */
    fun onCardPageSelected(index: Int) {
        cardControllersState.value.getOrNull(index)?.let { selectedCardId.value = it.cardId }
    }

    private fun childCardScope(): CoroutineScope =
        CoroutineScope(modelScope.coroutineContext + SupervisorJob(modelScope.coroutineContext[Job]))

    private fun syncCardControllers(state: AccountStatus.Payment) {
        val status = state.value
        if (status !is PaymentAccountStatusValue.Loaded || status.source != StatusSource.ACTUAL) return

        val cards = status.cards
        val newIds = cards.mapTo(mutableSetOf()) { it.id }

        if (isSelectedCardClosed(newIds)) {
            router.popTo(TangemPayAccountDetailsInnerRoute.AccountDetails)
            return
        }
        closingCardIds = cards.filter { it.state == TangemPayCardState.Closing }.mapTo(mutableSetOf()) { it.id }

        cardControllers.keys.filterNot { it in newIds }.toList().forEach { removedId ->
            cardControllers.remove(removedId)?.let { controller ->
                controller.dispose()
                cardDetailsEventListener.send(CardDetailsEvent.Hide(removedId))
            }
        }

        val ordered = LinkedHashMap<String, TangemPayCardDetailsController>(cards.size)
        cards.forEach { card ->
            ordered[card.id] = cardControllers[card.id] ?: cardDetailsControllerFactory.create(
                scope = childCardScope(),
                card = card,
                userWalletId = userWalletId,
                config = TangemPayCardDetailsController.Config(
                    isEditingNameEnabled = true,
                    shouldShowCardDetailsButtonOnCard = false,
                ),
                cardDetailsEventListener = cardDetailsEventListener,
                onEditNameClick = { router.push(TangemPayCardDetailsInnerRoute.EditCardDisplayName(card)) },
            )
        }
        cardControllers.clear()
        cardControllers.putAll(ordered)
        cardControllersState.update { ordered.values.toPersistentList() }

        if (selectedCardId.value !in newIds) {
            ordered.keys.firstOrNull()?.let { selectedCardId.value = it }
        }
    }

    private fun isSelectedCardClosed(cardIds: Set<String>): Boolean {
        val selectedId = selectedCardId.value
        if (!tangemPayFeatureToggles.isCardActionsEnabled || selectedId in cardIds) return false
        return selectedId in closingCardIds || closeCoordinator.isClosingOrClosed(selectedId)
    }

    private fun updateSelectedCardUi(
        state: AccountStatus.Payment,
        selectedId: String,
        email: String?,
        isDetailsShown: Boolean,
        frozenStateChangingCardIds: Set<String>,
    ) {
        val status = state.value
        if (status is PaymentAccountStatusValue.Loaded && status.source == StatusSource.ACTUAL) {
            val card = status.findCardWithId(selectedId)
            googleWalletController.selectCard(card)
            if (card == null) return
            val frozenState = if (card.id in frozenStateChangingCardIds) {
                TangemPayCardFrozenState.Pending
            } else {
                card.frozenState
            }
            googleWalletController.updateFrozenState(frozenState)
            if (card.state == TangemPayCardState.Delivering && !tangemPayFeatureToggles.isPlasticOnItsWayEnabled) {
                loadDeliveryEmail()
            }
            uiState.update { uiState ->
                uiState.copy(
                    dailyLimitState = buildDailyLimitState(state),
                    settings = status.buildSettings(frozenState, isDetailsShown),
                    actionsMenu = status.buildActionsMenu(card = card, frozenState = frozenState),
                    menuItems = buildTopMenuItems(
                        isLastCard = status.cards.isLastCard(),
                        isAwaitingActivation = card.state.isAwaitingActivation,
                    ),
                    cardState = card.state,
                    delivery = buildDeliveryState(card = card, email = email),
                    isProgressStatusUnderCard = tangemPayFeatureToggles.isPlasticOnItsWayEnabled,
                )
            }
            sendDeliveryDetailsAnalytics(card = card)
        } else {
            googleWalletController.selectCard(null)
            uiState.update { it.copy(dailyLimitState = buildDailyLimitState(state)) }
        }

        if (!tangemPayFeatureToggles.isOrderFrameworkEnabled) subscribeToCardFrozenState(selectedId)
    }

    private fun buildDeliveryState(card: TangemPayCard, email: String?): TangemPayCardDeliveryUM? {
        if (card.state != TangemPayCardState.Delivering) return null
        if (!tangemPayFeatureToggles.isPlasticOnItsWayEnabled) {
            return TangemPayCardDeliveryUM.Legacy(
                email = email.orEmpty(),
                onContactSupportClick = ::onContactSupportClicked,
                onActivateCardClick = ::onClickActivateCard,
            )
        }
        val onContactSupportClick = ::onContactSupportClicked.takeUnless {
            tangemPayFeatureToggles.isCardActionsEnabled
        }
        return if (card.isPlaceholder) {
            TangemPayCardDeliveryUM.Issuing(onContactSupportClick = onContactSupportClick)
        } else {
            TangemPayCardDeliveryUM.OnItsWay(
                onContactSupportClick = onContactSupportClick,
                onGotCardClick = ::onClickActivateCard,
            )
        }
    }

    private fun sendDeliveryDetailsAnalytics(card: TangemPayCard) {
        val isIssuingPlaceholder = tangemPayFeatureToggles.isPlasticOnItsWayEnabled && card.isPlaceholder
        val isShown = card.state == TangemPayCardState.Delivering && !isIssuingPlaceholder

        if (isShown == isDeliveryDetailsShown) return
        isDeliveryDetailsShown = isShown

        if (isShown) analytics.send(TangemPayAnalyticsEvents.Plastic.CardInTransitDetailsShowed())
    }

    private fun onClickActivateCard() {
        analytics.send(TangemPayAnalyticsEvents.Plastic.ActivateCardManagementButtonClicked())
        val card = selectedCard() ?: return
        router.push(TangemPayCardDetailsInnerRoute.ActivateCard(card = card))
    }

    private fun openPendingActivation(status: AccountStatus.Payment) {
        if (!isPendingActivationOpen) return
        val card = (status.value as? PaymentAccountStatusValue.Loaded)?.findCardWithId(params.cardId) ?: return
        isPendingActivationOpen = false
        router.push(TangemPayCardDetailsInnerRoute.ActivateCard(card = card))
    }

    private fun loadDeliveryEmail() {
        if (deliveryEmail.value != null || deliveryEmailJobHolder.isActive) return
        modelScope.launch {
            onboardingRepository.getCustomerInfo(userWalletId)
                .onRight { info -> deliveryEmail.value = info.email.orEmpty() }
        }.saveIn(deliveryEmailJobHolder)
    }

    private fun selectedCard(): TangemPayCard? {
        val status = currentStatus.value.value
        return (status as? PaymentAccountStatusValue.Loaded)?.findCardWithId(selectedCardId.value)
    }

    private suspend fun subscribeOnDetailsState() {
        combine(cardDetailsEventListener.event, selectedCardId) { event, selectedId ->
            event is CardDetailsEvent.Show && event.cardId == selectedId
        }.collect { isShown -> isDetailsShown.value = isShown }
    }

    private fun subscribeToCardFrozenState(cardId: String) {
        cardDetailsRepository.cardFrozenState(cardId)
            .onEach { cardFrozenState ->
                googleWalletController.updateFrozenState(cardFrozenState)
                uiState.update { state ->
                    val status = currentStatus.value.value as? PaymentAccountStatusValue.Loaded
                    val settings = status?.buildSettings(
                        frozenState = cardFrozenState,
                        isDetailsShown = isDetailsShown.value,
                    )
                    val actionsMenu = status?.findCardWithId(selectedCardId.value)?.let { card ->
                        status.buildActionsMenu(card = card, frozenState = cardFrozenState)
                    }
                    state.copy(settings = settings ?: persistentListOf(), actionsMenu = actionsMenu)
                }
            }
            .launchIn(modelScope)
            .saveIn(frozenStateJobHolder)
    }

    private fun updateAddToWalletBlocks(entry: GoogleWalletEntry, shouldShowBanner: Boolean) {
        uiState.update { state ->
            state.copy(
                addToWalletBlockState = AddToWalletBlockState(
                    onClick = ::onClickAddToWallet,
                    onClickClose = ::onClickCloseBanner,
                ).takeIf { entry == GoogleWalletEntry.ManualGuide && shouldShowBanner },
                addToGoogleWalletButtonState = (entry as? GoogleWalletEntry.Button)?.let { button ->
                    AddToGoogleWalletButtonState(
                        onClick = googleWalletController::onAddClick,
                        isLoading = button.isLoading,
                    )
                },
                isAddedToGoogleWallet = entry == GoogleWalletEntry.Added,
            )
        }
    }

    private fun PaymentAccountStatusValue.Loaded.buildSettings(
        frozenState: TangemPayCardFrozenState,
        isDetailsShown: Boolean,
    ): ImmutableList<TangemPayCardPageSetting> {
        val card = findCardWithId(selectedCardId.value) ?: return persistentListOf()
        if (tangemPayFeatureToggles.isCardActionsEnabled) {
            return buildCardActionsSettings(card = card, frozenState = frozenState, isDetailsShown = isDetailsShown)
        }
        return persistentListOf(
            TangemPayCardPageSetting(
                id = TangemPayCardPageSetting.Id.Details,
                title = TextReference.Res(R.string.tangempay_card_details_title),
                onClick = ::onClickViewDetails,
                iconRes = CoreUiR.drawable.ic_tangem_pay_card_details_24,
                testTag = TangemPayTestTags.SHOW_DETAILS_ROW,
                isEnabled = frozenState == TangemPayCardFrozenState.Unfrozen && !isDetailsShown,
            ),
            TangemPayCardPageSetting(
                id = TangemPayCardPageSetting.Id.Freeze,
                title = TextReference.Res(
                    if (card.isFrozen) {
                        R.string.tangem_pay_freeze_card_unfreeze
                    } else {
                        R.string.tangem_pay_freeze_card_freeze
                    },
                ),
                onClick = { onClickFreezeOrUnfreezeCard(card) },
                iconRes = CoreUiR.drawable.ic_freeze_24,
                testTag = TangemPayTestTags.FREEZE_CARD_ROW,
                isLoading = frozenState == TangemPayCardFrozenState.Pending,
                isEnabled = frozenState != TangemPayCardFrozenState.Pending,
            ),
            TangemPayCardPageSetting(
                id = TangemPayCardPageSetting.Id.ChangePin,
                title = TextReference.Res(R.string.tangempay_card_details_change_pin),
                onClick = { onClickChangePIN(card.hasPinCode) },
                iconRes = CoreUiR.drawable.ic_card_pin_24,
                testTag = TangemPayTestTags.CHANGE_PIN_ROW,
                isEnabled = frozenState == TangemPayCardFrozenState.Unfrozen,
            ),
        )
    }

    private fun buildCardActionsSettings(
        card: TangemPayCard,
        frozenState: TangemPayCardFrozenState,
        isDetailsShown: Boolean,
    ): ImmutableList<TangemPayCardPageSetting> = persistentListOf(
        TangemPayCardPageSetting(
            id = TangemPayCardPageSetting.Id.Details,
            title = TextReference.Res(R.string.tangempay_card_details_title),
            onClick = ::onClickViewDetails,
            iconRes = CoreUiR.drawable.ic_tangem_pay_card_details_24,
            testTag = TangemPayTestTags.SHOW_DETAILS_ROW,
            isEnabled = frozenState == TangemPayCardFrozenState.Unfrozen && !isDetailsShown,
        ),
        TangemPayCardPageSetting(
            id = TangemPayCardPageSetting.Id.ChangePin,
            title = TextReference.Res(R.string.tangempay_card_details_change_pin),
            onClick = { onClickChangePIN(card.hasPinCode) },
            iconRes = CoreUiR.drawable.ic_card_pin_24,
            testTag = TangemPayTestTags.CHANGE_PIN_ROW,
            isEnabled = frozenState == TangemPayCardFrozenState.Unfrozen,
        ),
        TangemPayCardPageSetting(
            id = TangemPayCardPageSetting.Id.Actions,
            title = TextReference.Res(R.string.tangempay_card_actions_more),
            onClick = ::onActionsMenuOpened,
            iconRes = CoreUiR.drawable.ic_gear_24,
            iconVector = Icons.ic_gear_24,
            isLoading = frozenState == TangemPayCardFrozenState.Pending,
        ),
    )

    private fun PaymentAccountStatusValue.Loaded.buildActionsMenu(
        card: TangemPayCard,
        frozenState: TangemPayCardFrozenState,
    ): TangemMenu.UiState? {
        if (!tangemPayFeatureToggles.isCardActionsEnabled) return null
        val isCloseBlocked = cards.isCloseBlockedAsLastCard()
        return tangemMenuUi {
            item(
                label = resourceReference(
                    if (card.isFrozen) {
                        R.string.tangem_pay_freeze_card_unfreeze
                    } else {
                        R.string.tangem_pay_freeze_card_freeze
                    },
                ),
                iconStart = Icons.ic_snowflake_20,
                isEnabled = frozenState != TangemPayCardFrozenState.Pending,
                onClick = { onClickFreezeOrUnfreezeCard(card) },
            )
            if (!card.state.isAwaitingActivation) {
                item(
                    label = resourceReference(R.string.tangempay_card_replace),
                    iconStart = Icons.ic_arrow_refresh_20,
                    onClick = ::onClickReissueCard,
                )
                divider()
                item(
                    label = resourceReference(R.string.tangempay_card_close),
                    description = resourceReference(R.string.tangempay_card_close_last_card_disabled)
                        .takeIf { isCloseBlocked },
                    iconStart = Icons.ic_trash_bin_20,
                    variant = TangemMenu.ItemVariant.Error,
                    isEnabled = !isCloseBlocked,
                    onClick = ::onClickCloseCard,
                )
            }
        }
    }

    private fun List<TangemPayCard>.isCloseBlockedAsLastCard(): Boolean =
        isLastCard() && !tangemPayFeatureToggles.isCloseOnlyCardEnabled

    private fun onActionsMenuOpened() {
        if (isCloseUnavailableShownSent) return
        val status = currentStatus.value.value as? PaymentAccountStatusValue.Loaded ?: return
        val card = status.findCardWithId(selectedCardId.value) ?: return
        if (card.state.isAwaitingActivation || !status.cards.isCloseBlockedAsLastCard()) return
        isCloseUnavailableShownSent = true
        analytics.send(TangemPayAnalyticsEvents.CloseCardUnavailableShown())
    }

    private fun buildPayMenu(status: AccountStatus.Payment, cashbackSummary: CashbackSummary?): TangemMenu.UiState =
        TangemMenu.UiState(
            entries = listOfNotNull(
                status.tariffPlanState?.let { plan -> PayMenuItems.changePlan(plan) { onClickCurrentPlan(plan) } },
                PayMenuItems.cashback(
                    label = resourceReference(R.string.tangempay_cashback_title),
                    onClick = ::onClickCashback,
                ).takeIf { cashbackSummary is CashbackSummary.Enabled },
                PayMenuItems.support(::onPayMenuSupportClicked),
            ).toPersistentList(),
        )

    private fun onClickCurrentPlan(tariffPlan: TangemPayTariffPlanState) {
        analytics.send(TangemPayAnalyticsEvents.Tiers.CurrentPlanClicked())
        router.push(TangemPayAccountDetailsInnerRoute.CurrentPlan(tariffPlan))
    }

    private fun onClickCashback() {
        analytics.send(TangemPayAnalyticsEvents.Cashback.ButtonInSettingsClicked())
        router.push(TangemPayAccountDetailsInnerRoute.Cashback)
    }

    private fun buildTopMenuItems(
        isLastCard: Boolean,
        isAwaitingActivation: Boolean,
    ): ImmutableList<TangemPayDropDownItemUM> = if (tangemPayFeatureToggles.isCardActionsEnabled) {
        persistentListOf()
    } else {
        buildMenuItems(isLastCard = isLastCard, isAwaitingActivation = isAwaitingActivation)
    }

    private fun buildMenuItems(
        isLastCard: Boolean,
        isAwaitingActivation: Boolean,
    ): ImmutableList<TangemPayDropDownItemUM> {
        if (isAwaitingActivation) return persistentListOf()
        return persistentListOf(
            TangemPayDropDownItemUM(
                title = TextReference.Res(R.string.tangempay_card_details_reissue_card),
                onClick = ::onClickReissueCard,
                icon = TangemIconUM.Icon(
                    imageVector = Icons.ic_arrow_refresh_20,
                    tintReference = {
                        TangemTheme.colors3.icon.primary
                    },
                ),
            ),
            TangemPayDropDownItemUM(
                title = TextReference.Res(R.string.tangem_pay_close_card_popup_primary_button_title),
                onClick = ::onClickCloseCard,
                icon = TangemIconUM.Icon(
                    iconRes = CoreUiR.drawable.ic_trash_24,
                    tintReference = {
                        if (isLastCard) {
                            TangemTheme.colors3.icon.tertiary
                        } else {
                            TangemTheme.colors3.icon.primary
                        }
                    },
                ),
                subtitle = if (isLastCard) {
                    TextReference.Res(R.string.tangem_pay_close_card_disabled_last_card)
                } else {
                    null
                },
                isEnabled = !isLastCard,
            ),
        )
    }

    private fun onClickViewDetails() {
        cardControllers[selectedCardId.value]?.requestReveal()
    }

    private fun onClickReloadLimits() {
        if (reloadLimitsJobHolder.isActive) return
        uiState.update { it.copy(dailyLimitState = TangemPayDailyLimitBlockState.Loading) }
        modelScope.launch {
            paymentAccountStatusFetcher(userWalletId)
            uiState.update { it.copy(dailyLimitState = buildDailyLimitState(currentStatus.value)) }
        }.saveIn(reloadLimitsJobHolder)
    }

    private fun onClickLimitChange() {
        val card = selectedCard() ?: return
        analytics.send(TangemPayAnalyticsEvents.LimitChangeClicked())
        router.push(TangemPayCardDetailsInnerRoute.LimitSetup(card))
    }

    private fun onClickChangePIN(isPinSet: Boolean) {
        val card = selectedCard() ?: return
        if (isPinSet) {
            viewPinCodeWithBiometry(card)
        } else {
            router.push(TangemPayCardDetailsInnerRoute.ChangePIN(card))
        }
    }

    private fun viewPinCodeWithBiometry(card: TangemPayCard) {
        if (viewPinAuthJobHolder.isActive) return
        modelScope.launch {
            val isAuthenticated = cardAuthenticator.authenticate(
                title = resourceReference(R.string.tangempay_card_details_view_pin_code_title),
            )
            if (isAuthenticated) showPinCode(cardId = card.id)
        }.saveIn(viewPinAuthJobHolder)
    }

    private fun showPinCode(cardId: String) {
        bottomSheetNavigation.activate(
            TangemPayCardNavigation.ViewPinCode(
                userWalletId = userWalletId,
                cardId = cardId,
            ),
        )
    }

    private fun onClickFreezeOrUnfreezeCard(card: TangemPayCard) {
        if (card.id in frozenStateChangingCardIds.value) return
        if (selectedCard()?.frozenState == TangemPayCardFrozenState.Pending) return

        val message = if (card.isFrozen) {
            TangemPayMessagesFactory.createUnfreezeCardMessage(onUnfreezeClicked = { unfreezeCard(card) })
        } else {
            TangemPayMessagesFactory.createFreezeCardMessage(onFreezeClicked = { freezeCard(card) })
        }
        uiMessageSender.send(message)
    }

    private fun onClickReissueCard() {
        analytics.send(TangemPayAnalyticsEvents.ReplaceCardClicked())
        val card = selectedCard() ?: return
        val navigation = if (card.cardType == TangemPayCardType.PHYSICAL) {
            TangemPayCardNavigation.ReissuePlasticCard(
                userWalletId = userWalletId,
                sourceProductInstanceId = card.productInstanceId,
                sourceCardId = card.id,
            )
        } else {
            TangemPayCardNavigation.ReissueCard(card = card)
        }
        bottomSheetNavigation.activate(navigation)
    }

    fun onReplacePlasticCardConfirmed(
        sourceProductInstanceId: String,
        sourceCardId: String,
        deliveryEtaMaxBusinessDays: Int,
    ) {
        bottomSheetNavigation.dismiss()
        router.push(
            TangemPayAccountDetailsInnerRoute.OrderCard(
                intent = TangemPayOrderCardIntent.ReissuePlastic(
                    sourceProductInstanceId = sourceProductInstanceId,
                    sourceCardId = sourceCardId,
                    deliveryEtaMaxBusinessDays = deliveryEtaMaxBusinessDays,
                ),
            ),
        )
    }

    override fun onDismissReissueCard() {
        bottomSheetNavigation.dismiss()
    }

    override fun onDismissCloseCard() {
        bottomSheetNavigation.dismiss()
    }

    private fun onClickCloseCard() {
        if (tangemPayFeatureToggles.isCardActionsEnabled) {
            openCloseCardConfirm()
            return
        }
        analytics.send(TangemPayAnalyticsEvents.CloseCardClicked())
        val card = selectedCard() ?: return
        bottomSheetNavigation.activate(
            TangemPayCardNavigation.CloseCard(userWalletId = userWalletId, card = card),
        )
    }

    private fun openCloseCardConfirm() {
        analytics.send(TangemPayAnalyticsEvents.CloseCardClicked(CloseCardSource.ActionsMenu))
        val card = selectedCard() ?: return
        bottomSheetNavigation.activate(
            TangemPayCardNavigation.CloseCardConfirm(
                userWalletId = userWalletId,
                card = card,
                customerId = currentStatus.value.ifLoadedOrNull { it.customerId },
                cardName = card.displayName?.value?.takeIf { it.isNotBlank() },
                canFreeze = !card.isFrozen,
                isOnlyCard = tangemPayFeatureToggles.isCloseOnlyCardEnabled &&
                    currentStatus.value.ifLoadedOrNull { it.cards.isLastCard() } == true,
            ),
        )
    }

    override fun onCloseCardConfirmDismissed() {
        bottomSheetNavigation.dismiss()
    }

    override fun onFreezeInsteadOfClose() {
        bottomSheetNavigation.dismiss()
        val card = selectedCard() ?: return
        if (card.frozenState == TangemPayCardFrozenState.Pending) return
        freezeCard(card)
    }

    private fun onCardClosed(cardId: String) {
        if (selectedCardId.value == cardId) {
            router.popTo(TangemPayAccountDetailsInnerRoute.AccountDetails)
        }
    }

    override fun onClickAddFunds() {
        bottomSheetNavigation.dismiss()
        modelScope.launch {
            val status = currentStatus.value
            val balance = status.balanceOrNull()
            val depositAddress = status.networksOrNull().orEmpty().firstDepositAddress()
            if (balance == null || depositAddress == null) {
                val message = TangemPayMessagesFactory.createErrorMessage(TangemPayDetailsErrorType.Receive)
                uiMessageSender.send(message)
            } else {
                bottomSheetNavigation.activate(
                    TangemPayCardNavigation.AddFunds(
                        walletId = userWalletId,
                        fiatBalance = balance.fiatBalance.availableBalance,
                        cryptoBalance = status.value.availableForWithdrawalOrZero,
                        depositAddress = depositAddress,
                        cryptoCurrency = cryptoCurrency,
                        virtualAccountOnramp = status.ifLoadedOrNull { it.virtualAccount },
                    ),
                )
            }
        }.saveIn(addFundsJobHolder)
    }

    override fun onClickReceive(data: TangemPayTopUpData) {
        bottomSheetNavigation.dismiss()
        val networks = currentStatus.value.networksOrNull().orEmpty()
        if (shouldUseChooseNetwork(networks)) {
            bottomSheetNavigation.activate(TangemPayCardNavigation.ChooseNetwork(walletId = data.walletId))
        } else {
            val config = TokenReceiveConfig(
                shouldShowWarning = true,
                cryptoCurrency = data.currency,
                userWalletId = data.walletId,
                shouldShowMemoDisclaimer = false,
                receiveAddress = data.receiveAddress,
            )
            bottomSheetNavigation.activate(TangemPayCardNavigation.Receive(config))
        }
    }

    override fun onClickSwap(data: TangemPayTopUpData) {
        bottomSheetNavigation.dismiss()
        router.push(
            SwapFeatureEntry(
                fromCryptoCurrency = data.currency,
                userWalletId = data.walletId,
                fromCurrencyPosition = SwapFeatureEntry.CurrencyPosition.TO,
                screenSource = AnalyticsParam.ScreensSources.TangemPay.value,
                accountFlow = AccountFlow.TopUp,
            ),
        )
    }

    override fun onBankingDetailsLoadFailed(productInstanceId: String) {
        showVaBankingDetailsError(productInstanceId)
    }

    fun showVaBankingDetailsError(productInstanceId: String) {
        analytics.send(TangemPayAnalyticsEvents.VaDetailsErrorShowed())
        bottomSheetNavigation.dismiss()
        bottomSheetNavigation.activate(
            TangemPayCardNavigation.VaBankingDetailsError(productInstanceId = productInstanceId),
        )
    }

    suspend fun retryBankCredentials(productInstanceId: String): Either<TangemPayApiError, Unit> =
        getBankCredentialsUseCase(userWalletId = userWalletId, productInstanceId = productInstanceId)
            .map(::onVaBankingDetailsResolved)

    private fun onVaBankingDetailsResolved(bankCredentials: BankCredentials) {
        // Bank credentials just loaded on retry — show the requisites straight away ([REDACTED_TASK_KEY]),
        // instead of the intro deposit sheet that would need another "Show details" tap.
        onShowVirtualAccountRequisites(bankCredentials)
    }

    fun onContactSupportClicked() {
        sendSupportEmail(source = PaySupportSource.CARD_SCREEN_FOOTER)
    }

    private fun onPayMenuSupportClicked() {
        sendSupportEmail(source = PaySupportSource.CARD_SCREEN_MENU)
    }

    fun onBankingDetailsSupportClicked() {
        sendSupportEmail(source = PaySupportSource.VIRTUAL_ACCOUNT_ERROR)
    }

    private fun sendSupportEmail(source: PaySupportSource) {
        val paySupportContext = paySupportRouting.context(
            source = source,
            status = currentStatus.value.value,
            card = selectedCard(),
        )
        analytics.send(
            paySupportContext?.toRequestSupportEvent()
                ?: Basic.ButtonSupport(source = AnalyticsParam.ScreensSources.TangemPay),
        )
        val customerId = currentStatus.value.ifLoadedOrNull { it.customerId } ?: return
        modelScope.launch {
            sendFeedbackEmailUseCase.invoke(
                type = FeedbackEmailType.TangemPay.FeatureIsBeta(
                    walletMetaInfo = WalletMetaInfo(userWalletId = userWalletId),
                    customerId = customerId,
                ),
                paySupportContext = paySupportContext,
            ).onLeft { error -> openPaySupportAddress(error = error, sourceId = source.id) }
        }
    }

    private fun openPaySupportAddress(error: NoMailAppError, sourceId: String) {
        bottomSheetNavigation.activate(
            TangemPayCardNavigation.PaySupportAddress(
                address = error.address,
                sourceId = sourceId,
                logsPath = error.attachment?.path,
            ),
        )
    }

    fun onShowVirtualAccountRequisites(bankCredentials: BankCredentials) {
        bottomSheetNavigation.dismiss()
        router.push(TangemPayAccountDetailsInnerRoute.BankTransferOnrampDetails(bankCredentials))
    }

    override fun onDismissAddFunds() {
        bottomSheetNavigation.dismiss()
    }

    override fun onSelectAvailable(networkRawId: String) {
        bottomSheetNavigation.dismiss()
        bottomSheetNavigation.activate(
            TangemPayCardNavigation.PaymentReceive(walletId = userWalletId, networkRawId = networkRawId),
        )
    }

    override fun onSelectDisabled() {
        bottomSheetNavigation.dismiss()
        bottomSheetNavigation.activate(TangemPayCardNavigation.OtherNetworks)
    }

    /**
     * Both sheets share the single bottom-sheet slot, so opening "Other networks" replaced the
     * "Choose network" sheet it was opened from instead of stacking on top of it. Closing it therefore has to
     * bring that sheet back explicitly — otherwise the user is dropped all the way out to the card screen.
     */
    fun onOtherNetworksDismiss() {
        bottomSheetNavigation.dismiss()
        bottomSheetNavigation.activate(TangemPayCardNavigation.ChooseNetwork(walletId = userWalletId))
    }

    override fun onDismiss() {
        bottomSheetNavigation.dismiss()
    }

    private fun freezeCard(card: TangemPayCard) {
        changeFrozenState(
            card = card,
            isFreezing = true,
            failedMessage = R.string.tangem_pay_freeze_card_failed,
            successMessage = R.string.tangem_pay_freeze_card_success,
        )
    }

    private fun unfreezeCard(card: TangemPayCard) {
        changeFrozenState(
            card = card,
            isFreezing = false,
            failedMessage = R.string.tangem_pay_unfreeze_card_failed,
            successMessage = R.string.tangem_pay_unfreeze_card_success,
        )
    }

    private fun changeFrozenState(
        card: TangemPayCard,
        isFreezing: Boolean,
        @StringRes failedMessage: Int,
        @StringRes successMessage: Int,
    ) {
        val cardId = card.id
        if (cardId in frozenStateChangingCardIds.value) return
        frozenStateChangingCardIds.update { it + cardId }
        modelScope.launch {
            try {
                changeCardFrozenStateUseCase(
                    userWalletId = userWalletId,
                    card = card,
                    isFreezing = isFreezing,
                ).onLeft {
                    uiMessageSender.send(SnackbarMessage(resourceReference(failedMessage)))
                }.onRight {
                    uiMessageSender.send(SnackbarMessage(resourceReference(successMessage)))
                }
            } finally {
                frozenStateChangingCardIds.update { it - cardId }
            }
        }
    }

    private fun onClickAddToWallet() {
        val card = selectedCard() ?: return
        analytics.send(TangemPayAnalyticsEvents.AddToWalletClicked())
        router.push(TangemPayCardDetailsInnerRoute.AddToWallet(card))
    }

    private fun onClickCloseBanner() {
        modelScope.launch {
            cardDetailsRepository.setAddToWalletAsDone(userWalletId)
            shouldShowGooglePayBanner.update { false }
        }
    }

    override fun onClickChangePin() {
        bottomSheetNavigation.dismiss()
        val card = selectedCard() ?: return
        router.push(TangemPayCardDetailsInnerRoute.ChangePIN(card))
    }

    override fun onDismissViewPin() {
        bottomSheetNavigation.dismiss()
    }
}

private fun List<TangemPayCard>.isLastCard(): Boolean = count { it.state == TangemPayCardState.Active } <= 1