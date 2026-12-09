package com.tangem.features.tangempay.withdraw.bank.model

import androidx.compose.runtime.Stable
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.domain.tangempay.model.bankofframp.BankAccount
import com.tangem.domain.tangempay.model.bankofframp.BankAccountDetails
import com.tangem.domain.tangempay.model.bankofframp.BankAccountType
import com.tangem.domain.tangempay.model.bankofframp.BankOfframpOrderRequest
import com.tangem.domain.tangempay.model.bankofframp.BankOfframpOrderResult
import com.tangem.domain.tangempay.model.bankofframp.BankOfframpQuote
import com.tangem.domain.tangempay.model.bankofframp.BankOfframpTransfer
import com.tangem.domain.tangempay.model.bankofframp.MoonpayWithdrawDraft
import com.tangem.domain.tangempay.model.bankofframp.OfframpDestination
import com.tangem.domain.tangempay.usecase.GetTangemPayCountriesUseCase
import com.tangem.domain.tangempay.usecase.GetTangemPayRegionsUseCase
import com.tangem.domain.tangempay.usecase.bankofframp.GetBankAccountsUseCase
import com.tangem.features.tangempay.withdraw.bank.BankWithdrawEntry
import com.tangem.features.tangempay.withdraw.bank.BankWithdrawSourceAccount
import com.tangem.features.tangempay.withdraw.bank.TangemPayBankWithdrawComponent
import com.tangem.features.tangempay.withdraw.bank.form.model.BankWithdrawFormField
import com.tangem.features.tangempay.withdraw.bank.form.model.BankWithdrawFormFields
import com.tangem.features.tangempay.withdraw.bank.form.model.BankWithdrawFormResult
import com.tangem.features.tangempay.withdraw.bank.navigation.TangemPayBankWithdrawInnerRoute
import com.tangem.features.tangempay.withdraw.bank.preview.TangemPayBankWithdrawPreviewComponent
import com.tangem.features.tangempay.withdraw.bank.preview.completion.MoonpayWithdrawOrders
import com.tangem.features.tangempay.withdraw.bank.preview.completion.NewRecipientListener
import com.tangem.features.tangempay.withdraw.bank.preview.model.toOrderRequest
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.coroutines.JobHolder
import com.tangem.utils.coroutines.saveIn
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.math.BigDecimal
import javax.inject.Inject

@Suppress("LongParameterList")
@Stable
@ModelScoped
internal class TangemPayBankWithdrawModel @Inject constructor(
    paramsContainer: ParamsContainer,
    override val dispatchers: CoroutineDispatcherProvider,
    private val getBankAccountsUseCase: GetBankAccountsUseCase,
    private val getTangemPayCountriesUseCase: GetTangemPayCountriesUseCase,
    private val getTangemPayRegionsUseCase: GetTangemPayRegionsUseCase,
    withdrawAnalyticsFactory: BankWithdrawAnalytics.Factory,
    private val moonpayWithdrawOrders: MoonpayWithdrawOrders,
) : Model(), TangemPayBankWithdrawPreviewComponent.ModelCallback {

    private val params = paramsContainer.require<TangemPayBankWithdrawComponent.Params>()

    private val withdrawAnalytics = withdrawAnalyticsFactory.create(sourceAccount = params.sourceAccount)

    val draft: StateFlow<BankWithdrawDraft>
        field = MutableStateFlow(BankWithdrawDraft(entry = params.entry, destination = eurAccountDestination()))

    /** Every saved account the withdrawal can pay: the recipient forms suggest from it as a number is typed. */
    val savedAccounts: StateFlow<List<BankAccount>>
        field = MutableStateFlow(emptyList<BankAccount>())

    val isSavedAccountsLoaded: StateFlow<Boolean>
        field = MutableStateFlow(false)

    val resumeState: StateFlow<ResumeState>
        field = MutableStateFlow(if (resumedOrderId() == null) ResumeState.READY else ResumeState.LOADING)

    private val resumeJobHolder = JobHolder()

    val isSuccessShown: StateFlow<Boolean>
        field = MutableStateFlow(false)

    private val savedNewRecipients = mutableSetOf<BankAccountDetails>()

    private val quotedAmounts = mutableSetOf<BigDecimal>()

    private val confirmedOrders = mutableSetOf<BankOfframpOrderRequest>()

    private var isRecipientFormReported = false

    val newRecipientListener: NewRecipientListener = object : NewRecipientListener {
        override fun onSaved(recipient: BankAccountDetails) {
            val rail = recipient.rail ?: return
            if (savedNewRecipients.add(recipient)) withdrawAnalytics.onRecipientSaved(rail = rail, draft = draft.value)
        }

        override fun onRejected(recipient: BankAccountDetails, errorCode: Int?) {
            val rail = recipient.rail ?: return
            withdrawAnalytics.onRecipientSaveFailed(rail = rail, errorCode = errorCode)
        }
    }

    init {
        loadSavedAccounts()
        prefetchResidency()
        restoreResumedOrder()
    }

    fun onRecipientSelected(account: BankAccount) {
        draft.update { it.withSavedRecipient(account) }
    }

    /**
     * A suggested account replaces the recipient being typed. The typed forms leave the stack with it, and their
     * values and picked names go too: the preview would otherwise show them next to the saved account's details.
     */
    fun onSavedRecipientSelected(account: BankAccount) {
        withdrawAnalytics.onSavedRecipientPicked(rail = account.details.rail)
        draft.update { it.withSavedRecipient(account).copy(newRecipient = NewRecipientDraft.forEntry(it.entry)) }
    }

    fun onTransferTypeSelected(isThirdParty: Boolean) {
        draft.update { it.copy(newRecipient = it.newRecipient.copy(isThirdParty = isThirdParty)) }
    }

    fun onAccountTypeSelected(accountType: BankAccountType) {
        draft.update { it.copy(newRecipient = it.newRecipient.copy(accountType = accountType)) }
    }

    fun onDetailsFilled(result: BankWithdrawFormResult) {
        draft.update { current ->
            current.copy(
                newRecipient = current.newRecipient.copy(
                    fields = current.newRecipient.fields + result.values,
                    displayNames = current.newRecipient.displayNames + result.displayNames,
                ),
            )
        }
    }

    fun onAmountConfirmed(result: BankWithdrawAmountResult) {
        resumeJobHolder.cancel()
        resumeState.value = ResumeState.READY
        draft.update { current ->
            current.copy(
                amount = result.amount,
                source = result.source,
                destination = result.destination,
                networkFee = result.networkFee,
            )
        }
    }

    fun onOrderCreated(result: BankOfframpOrderResult) {
        draft.update { it.copy(order = result) }
    }

    fun onTransferSent(transfer: BankOfframpTransfer) {
        draft.update { it.copy(transfer = transfer) }
    }

    fun onDestinationChanged(destination: OfframpDestination) {
        draft.update { it.copy(destination = destination) }
    }

    fun onNetworkFeeChanged(networkFee: BigDecimal) {
        draft.update { it.copy(networkFee = networkFee) }
    }

    fun onRecipientFormOpened() {
        if (isRecipientFormReported || draft.value.destination == null) return
        isRecipientFormReported = true
        withdrawAnalytics.onRecipientFormOpened(draft.value)
    }

    fun onQuoteShown(quote: BankOfframpQuote) {
        val destination = draft.value.destination ?: return
        if (!quotedAmounts.add(quote.sourceAmount.stripTrailingZeros())) return
        withdrawAnalytics.onQuoteShown(rail = destination.rail, amount = quote.sourceAmount)
    }

    override fun onSendAttempted(draft: BankWithdrawDraft) {
        val order = draft.toOrderRequest()
        if (order != null && confirmedOrders.add(order)) withdrawAnalytics.onTransferConfirmed(draft)
        withdrawAnalytics.onSendAttempted(draft)
    }

    fun onOrderSigned() {
        withdrawAnalytics.onSendSucceeded(rail = draft.value.destination?.rail)
        params.onWithdrawSent()
    }

    fun onSuccessShown() {
        isSuccessShown.value = true
    }

    private fun eurAccountDestination(): OfframpDestination? {
        if (!params.sourceAccount.isEurAccount) return null
        val options = params.options.value
        return options.destinations.singleOrNull()
    }

    private fun resumedOrderId(): String? = when (val entry = params.entry) {
        is BankWithdrawEntry.Saved -> entry.resumedOrderId
        is BankWithdrawEntry.RejectedRecipient -> entry.orderId
        BankWithdrawEntry.NewPersonal,
        BankWithdrawEntry.NewBusiness,
        BankWithdrawEntry.SeeAll,
        -> null
    }

    private fun restoreResumedOrder() {
        val orderId = resumedOrderId() ?: return
        modelScope.launch {
            val kept = moonpayWithdrawOrders.findDraft(userWalletId = params.userWalletId, orderId = orderId)
            if (kept != null) {
                val recipient = kept.recipient?.let { restoredRecipient(it) }
                draft.update { it.restoredFrom(kept = kept, recipient = recipient) }
                isSavedAccountsLoaded.first { isLoaded -> isLoaded }
            }
            resumeState.value = if (kept != null && draft.value.isCoveredByBalance()) {
                ResumeState.READY
            } else {
                TangemLogger.withTag(TAG).i("Resumed order $orderId opens on the amount step")
                ResumeState.FAILED
            }
        }.saveIn(resumeJobHolder)
    }

    private fun BankWithdrawDraft.restoredFrom(
        kept: MoonpayWithdrawDraft,
        recipient: NewRecipientDraft?,
    ): BankWithdrawDraft = copy(
        newRecipient = recipient ?: newRecipient,
        amount = kept.amount,
        source = params.options.value.sources.firstOrNull(BankWithdrawSource::isAvailable),
        networkFee = kept.networkFee,
    )

    private suspend fun restoredRecipient(details: BankAccountDetails): NewRecipientDraft {
        val fields = details.toFormValues()
        val countryCode = fields[BankWithdrawFormField.Country]
        val countryName = getTangemPayCountriesUseCase().getOrNull()
            ?.firstOrNull { country -> country.code.equals(countryCode, ignoreCase = true) }
            ?.name
        return NewRecipientDraft(
            fields = fields,
            displayNames = fields.mapValues { (field, _) ->
                countryName.takeIf { field == BankWithdrawFormField.Country }.orEmpty()
            },
        )
    }

    private fun BankWithdrawDraft.isCoveredByBalance(): Boolean {
        val total = scheduledCharge()?.total(networkFee) ?: return false
        val balance = source?.fiatBalance ?: return false
        return recipientDetails() != null && total <= balance
    }

    /** The wizard's address steps open two pickers; warming them here keeps the first tap instant. */
    private fun prefetchResidency() {
        if (TangemPayBankWithdrawInnerRoute.RecipientDetails !in BankWithdrawFlow.steps(params.entry)) return
        modelScope.launch {
            getTangemPayCountriesUseCase()
            getTangemPayRegionsUseCase(BankWithdrawFormFields.US_COUNTRY_CODE)
        }
    }

    /** One request per wizard: the suggestions and the recipient of a [BankWithdrawEntry.Saved] entry share it. */
    private fun loadSavedAccounts() {
        modelScope.launch {
            getBankAccountsUseCase(
                userWalletId = params.userWalletId,
                includeSpeiRecipients = params.sourceAccount is BankWithdrawSourceAccount.Money,
                rail = params.sourceAccount.recipientsRail,
            ).fold(
                ifLeft = { error -> TangemLogger.withTag(TAG).e("Failed to load saved bank accounts: $error") },
                ifRight = { accounts ->
                    val payable = accounts.filter(params.options.value::canPay)
                    savedAccounts.value = payable
                    selectEntryRecipient(payable)
                },
            )
            isSavedAccountsLoaded.value = true
        }
    }

    private fun selectEntryRecipient(accounts: List<BankAccount>) {
        val entry = params.entry as? BankWithdrawEntry.Saved ?: return
        val account = accounts.firstOrNull { it.id == entry.bankAccountId } ?: return
        withdrawAnalytics.onSavedRecipientPicked(rail = account.details.rail)
        onRecipientSelected(account)
    }

    private fun BankWithdrawDraft.withSavedRecipient(account: BankAccount): BankWithdrawDraft {
        val allowed = params.options.value.destinationsFor(account.details.rail)
        if (allowed.isEmpty()) return this
        return copy(
            recipient = account,
            destination = destination?.let { current ->
                allowed.firstOrNull { it.rail == account.details.rail }
                    ?: current.takeIf { it in allowed }
                    ?: allowed.first()
            },
        )
    }
}

private const val TAG = "TangemPayBankWithdrawModel"