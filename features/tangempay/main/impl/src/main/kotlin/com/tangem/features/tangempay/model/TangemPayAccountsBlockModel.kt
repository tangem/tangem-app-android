package com.tangem.features.tangempay.model

import androidx.compose.runtime.Stable
import com.arkivanov.decompose.router.slot.SlotNavigation
import com.arkivanov.decompose.router.slot.activate
import com.arkivanov.decompose.router.slot.dismiss
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.EventMessageAction
import com.tangem.core.ui.message.ToastMessage
import com.tangem.domain.account.status.supplier.SingleAccountStatusListSupplier
import com.tangem.domain.account.status.utils.MainExpandedAccountsHolder
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.feedback.SendFeedbackEmailUseCase
import com.tangem.domain.feedback.models.FeedbackEmailType
import com.tangem.domain.feedback.models.NoMailAppError
import com.tangem.domain.feedback.models.WalletMetaInfo
import com.tangem.domain.feedback.pay.PaySupportRouting
import com.tangem.domain.feedback.pay.PaySupportSource
import com.tangem.domain.models.account.AccountId
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.kyc.KycCase
import com.tangem.domain.models.kyc.KycOrigin
import com.tangem.domain.models.kyc.KycSource
import com.tangem.domain.models.tangempay.TangemPayCustomerResidency
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.TangemPayAnalyticsEvents
import com.tangem.domain.tangempay.flow.PaymentAccountStatusFetcher
import com.tangem.domain.tangempay.repository.OnboardingRepository
import com.tangem.features.moneyaccount.main.component.MoneyAccountRowComponent
import com.tangem.features.tangempay.component.TangemPayAccountsBlockComponent
import com.tangem.features.tangempay.component.TangemPayKycStatusComponent
import com.tangem.features.tangempay.components.PaySupportAddressComponent
import com.tangem.features.tangempay.components.TangemPayDetailsFeatureEntry
import com.tangem.features.tangempay.components.TangemPayOnboardingFeatureEntry
import com.tangem.features.tangempay.eligibility.TangemPayEligibilityFeatureEntry
import com.tangem.features.tangempay.entity.TangemPayMainUM
import com.tangem.features.tangempay.model.converter.TangemPayGroupConverter
import com.tangem.features.tangempay.model.converter.TangemPayMainBlockConverter
import com.tangem.features.tangempay.model.converter.TangemPayMainBlockIntents
import com.tangem.features.tangempay.model.converter.toMainCurrencies
import com.tangem.features.tangempay.ui.state.TangemPayAccountsBlockUM
import com.tangem.features.tangempay.ui.state.TangemPayGroupUM
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.scan
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@Suppress("LongParameterList", "TooManyFunctions")
@Stable
@ModelScoped
internal class TangemPayAccountsBlockModel @Inject constructor(
    paramsContainer: ParamsContainer,
    override val dispatchers: CoroutineDispatcherProvider,
    private val singleAccountStatusListSupplier: SingleAccountStatusListSupplier,
    private val expandedAccountsHolder: MainExpandedAccountsHolder,
    private val userWalletsListRepository: UserWalletsListRepository,
    private val onboardingRepository: OnboardingRepository,
    private val paymentAccountStatusFetcher: PaymentAccountStatusFetcher,
    private val sendFeedbackEmailUseCase: SendFeedbackEmailUseCase,
    private val paySupportRouting: PaySupportRouting,
    private val uiMessageSender: UiMessageSender,
    private val analyticsEventHandler: AnalyticsEventHandler,
    private val router: Router,
) : Model(),
    TangemPayMainBlockIntents,
    MoneyAccountRowComponent.ModelCallback,
    TangemPayKycStatusComponent.ModelCallback {

    private val params = paramsContainer.require<TangemPayAccountsBlockComponent.Params>()
    private val states = mutableMapOf<UserWalletId, StateFlow<TangemPayAccountsBlockUM>>()

    val paySupportSlotNavigation = SlotNavigation<PaySupportAddressComponent.Params>()
    val kycStatusSlotNavigation = SlotNavigation<TangemPayKycStatusComponent.Params>()

    @OptIn(ExperimentalCoroutinesApi::class)
    fun state(userWalletId: UserWalletId): StateFlow<TangemPayAccountsBlockUM> = states.getOrPut(userWalletId) {
        isWalletExisting(userWalletId)
            .flatMapLatest { isExisting -> if (isExisting) blockState(userWalletId) else emptyFlow() }
            .stateIn(scope = modelScope, started = SharingStarted.Lazily, initialValue = EMPTY_STATE)
    }

    override fun openDetails(status: AccountStatus.Payment) {
        params.callback.onPaymentAccountOpened(userWalletId = status.account.userWalletId)
        router.push(TangemPayDetailsFeatureEntry(status = status))
    }

    override fun onKycProgressClicked(userWalletId: UserWalletId) {
        showKycStatus(userWalletId, TangemPayKycStatusComponent.Status.InProgress)
    }

    override fun onKycRequiredClicked(
        userWalletId: UserWalletId,
        customerId: String?,
        customerResidency: TangemPayCustomerResidency?,
    ) {
        if (customerResidency == null) {
            openEligibility(userWalletId)
        } else {
            showRegionUnavailableBottomSheet(userWalletId, customerId, customerResidency)
        }
    }

    override fun onVerifiedClicked(userWalletId: UserWalletId) {
        router.push(TangemPayOnboardingFeatureEntry.TangemPayVerified(userWalletId = userWalletId))
    }

    override fun onKycRejectedClicked(userWalletId: UserWalletId, customerId: String) {
        showKycStatus(userWalletId, TangemPayKycStatusComponent.Status.Rejected(customerId))
        params.callback.onBottomSheetShown()
    }

    override fun onContinueKycClick(userWalletId: UserWalletId, kycOrigin: KycOrigin) {
        router.push(
            TangemPayOnboardingFeatureEntry.TangemPayOnboarding(
                mode = TangemPayOnboardingFeatureEntry.TangemPayOnboarding.Mode.ContinueOnboarding(
                    userWalletId = userWalletId,
                    kycOrigin = kycOrigin,
                ),
            ),
        )
    }

    override fun onKycStatusClosed() {
        kycStatusSlotNavigation.dismiss()
    }

    override fun onGroupClick(accountId: AccountId, isExpanded: Boolean) {
        if (isExpanded) {
            expandedAccountsHolder.collapseAccount(accountId)
        } else {
            expandedAccountsHolder.expandAccount(accountId)
            params.callback.onGroupExpanded()
        }
    }

    private fun showKycStatus(userWalletId: UserWalletId, status: TangemPayKycStatusComponent.Status) {
        kycStatusSlotNavigation.activate(
            TangemPayKycStatusComponent.Params(userWalletId = userWalletId, status = status, callback = this),
        )
    }

    private fun openPaySupportAddress(error: NoMailAppError, sourceId: String) {
        paySupportSlotNavigation.activate(
            PaySupportAddressComponent.Params(
                address = error.address,
                sourceId = sourceId,
                logsPath = error.attachment?.path,
            ),
        )
    }

    override fun onMoneyAccountOpened(userWalletId: UserWalletId) {
        params.callback.onMoneyAccountOpened(userWalletId = userWalletId)
    }

    override fun onBottomSheetShown() {
        params.callback.onBottomSheetShown()
    }

    private fun isWalletExisting(userWalletId: UserWalletId): Flow<Boolean> {
        return userWalletsListRepository.userWallets
            .filterNotNull()
            .map { userWallets -> userWallets.any { it.walletId == userWalletId } }
            .distinctUntilChanged()
    }

    private fun blockState(userWalletId: UserWalletId): Flow<TangemPayAccountsBlockUM> {
        return combine(
            flow = singleAccountStatusListSupplier(userWalletId)
                .map { accountList -> accountList.accountStatuses.toPayAccounts() }
                .distinctUntilChanged(),
            flow2 = expandedAccountsHolder.expandedAccounts(userWalletId),
            transform = ::Pair,
        )
            .scan(EMPTY_STATE) { prevState, (payAccounts, expandedAccounts) ->
                val payment = payAccounts.payment
                    ?.let(TangemPayMainBlockConverter(tangemPayClickIntents = this)::convert)
                    ?: prevState.payment
                TangemPayAccountsBlockUM(
                    group = groupState(
                        paymentStatus = payAccounts.payment,
                        moneyStatuses = payAccounts.money,
                        payment = payment,
                        expandedAccounts = expandedAccounts,
                    ),
                    payment = payment,
                    moneyAccountCurrencies = payAccounts.money.toMainCurrencies(),
                )
            }
    }

    private fun List<AccountStatus>.toPayAccounts(): PayAccounts = PayAccounts(
        payment = filterIsInstance<AccountStatus.Payment>().firstOrNull(),
        money = filterIsInstance<AccountStatus.Money>(),
    )

    private fun groupState(
        paymentStatus: AccountStatus.Payment?,
        moneyStatuses: List<AccountStatus.Money>,
        payment: TangemPayMainUM,
        expandedAccounts: Set<AccountId>,
    ): TangemPayGroupUM {
        return TangemPayGroupConverter(expandedAccounts = expandedAccounts, intents = this).convert(
            paymentStatus = paymentStatus,
            moneyStatuses = moneyStatuses,
            tangemPayMainUM = payment,
        )
    }

    private fun openEligibility(userWalletId: UserWalletId) {
        router.push(TangemPayEligibilityFeatureEntry(userWalletId = userWalletId))
    }

    private fun showRegionUnavailableBottomSheet(
        userWalletId: UserWalletId,
        customerId: String?,
        customerResidency: TangemPayCustomerResidency,
    ) {
        val bottomSheet = regionUnavailableBottomSheet(
            onContactSupportClick = {
                contactSupportForRegionUnavailable(userWalletId, customerId, customerResidency)
            },
            secondaryAction = EventMessageAction(
                title = resourceReference(R.string.tangempay_region_unavailable_secondary_button),
                onClick = { openEligibility(userWalletId) },
            ),
            onHideAccountClick = { disableTangemPay(userWalletId, REGION_UNAVAILABLE_ROW_ORIGIN) },
        )

        uiMessageSender.send(bottomSheet)
    }

    private fun contactSupportForRegionUnavailable(
        userWalletId: UserWalletId,
        customerId: String?,
        customerResidency: TangemPayCustomerResidency,
    ) {
        val context = paySupportRouting.context(
            source = PaySupportSource.REGION_UNAVAILABLE_POPUP,
            customerId = customerId,
            residency = customerResidency,
        )
        analyticsEventHandler.send(context.toRequestSupportEvent())
        modelScope.launch {
            sendFeedbackEmailUseCase(
                type = kycRequiredFeedbackEmailType(userWalletId, customerId),
                paySupportContext = context,
            ).onLeft { error -> openPaySupportAddress(error = error, sourceId = context.source.id) }
        }
    }

    private fun disableTangemPay(userWalletId: UserWalletId, origin: KycOrigin) {
        analyticsEventHandler.send(
            TangemPayAnalyticsEvents.KycCancelled(source = origin.source, kycCase = origin.kycCase),
        )
        modelScope.launch {
            onboardingRepository.disableTangemPay(userWalletId)
                .onRight {
                    paymentAccountStatusFetcher.invoke(PaymentAccountStatusFetcher.Params(userWalletId))
                }
                .onLeft { uiMessageSender.send(ToastMessage(resourceReference(R.string.common_something_went_wrong))) }
        }
    }

    private fun kycRequiredFeedbackEmailType(userWalletId: UserWalletId, customerId: String?): FeedbackEmailType {
        val walletMetaInfo = WalletMetaInfo(userWalletId = userWalletId)
        return if (customerId != null) {
            FeedbackEmailType.TangemPay.DirectUserRequest(walletMetaInfo = walletMetaInfo, customerId = customerId)
        } else {
            FeedbackEmailType.DirectUserRequest(walletMetaInfo = walletMetaInfo)
        }
    }

    private data class PayAccounts(
        val payment: AccountStatus.Payment?,
        val money: List<AccountStatus.Money>,
    )

    private companion object {
        val EMPTY_STATE = TangemPayAccountsBlockUM(
            group = TangemPayGroupUM.Hidden,
            payment = TangemPayMainUM.Empty,
            moneyAccountCurrencies = emptyList(),
        )
        val REGION_UNAVAILABLE_ROW_ORIGIN = KycOrigin(source = KycSource.ROW, kycCase = KycCase.REGION_UNAVAILABLE)
    }
}