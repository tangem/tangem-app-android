package com.tangem.features.tangempay.addfunds.bankTransferOnramp.details

import androidx.compose.runtime.Stable
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.core.navigation.share.ShareManager
import com.tangem.core.navigation.url.UrlOpener
import com.tangem.core.ui.clipboard.ClipboardManager
import com.tangem.core.ui.ds2.tabnavigation.TangemTabItemUM
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.domain.models.tangempay.TangemPayProduct
import com.tangem.domain.moneyaccount.MoneyAccountFeatureToggles
import com.tangem.domain.moneyaccount.usecase.GetBankDetailsUseCase
import com.tangem.domain.tangempay.model.BankCredentials
import com.tangem.domain.tangempay.model.BankDetails
import com.tangem.domain.tangempay.usecase.GetOnrampFeesUseCase
import com.tangem.features.tangempay.addfunds.bankTransferOnramp.details.TangemPayBankTransferOnrampDetailsScreenUM.ProcessingTimeUM
import com.tangem.features.tangempay.addfunds.bankTransferOnramp.details.TangemPayBankTransferOnrampDetailsScreenUM.Status
import com.tangem.features.tangempay.addfunds.bankTransferOnramp.fees.TangemPayOnrampFeesLoader
import com.tangem.features.tangempay.addfunds.bankTransferOnramp.fees.TangemPayOnrampFeesUM
import com.tangem.features.tangempay.addfunds.bankTransferOnramp.fees.TangemPayOnrampFeesUMConverter
import com.tangem.features.tangempay.addfunds.bankTransferOnramp.fees.TangemPayRouteFeeUMConverter
import com.tangem.features.tangempay.components.TangemPayBankTransferOnrampDetailsComponent
import com.tangem.features.tangempay.details.impl.R
import com.tangem.utils.annotations.RemoveWithToggle
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@Suppress("LongParameterList")
@Stable
@ModelScoped
internal class TangemPayBankTransferOnrampDetailsModel @Inject constructor(
    paramsContainer: ParamsContainer,
    analyticsEventHandler: AnalyticsEventHandler,
    override val dispatchers: CoroutineDispatcherProvider,
    private val router: Router,
    private val getBankDetailsUseCase: GetBankDetailsUseCase,
    @RemoveWithToggle(toggleName = "AND_19752_BANK_DETAILS_SCREEN_LOADING_ENABLED")
    private val getOnrampFeesUseCase: GetOnrampFeesUseCase,
    private val clipboardManager: ClipboardManager,
    private val shareManager: ShareManager,
    private val urlOpener: UrlOpener,
    private val moneyAccountFeatureToggles: MoneyAccountFeatureToggles,
) : Model() {

    private val params = paramsContainer.require<TangemPayBankTransferOnrampDetailsComponent.Params>()
    private val analytics = params.product.toBankDetailsAnalytics(analyticsEventHandler, moneyAccountFeatureToggles)

    private val requisitesConverter = TangemPayBankTransferOnrampRequisitesUMConverter(onCopyClick = ::onCopyClick)
    private val dailyDepositLimitConverter = TangemPayDailyDepositLimitUMConverter()

    private val hasOnrampFees = params.product == TangemPayProduct.PAYMENT_ACCOUNT
    private var bankCredentials: List<BankCredentials> = emptyList()
    private var selectedIndex = 0
    private val shownIndices = mutableSetOf<Int>()
    private var isLoadFailureReported = false

    private val selectedCredentials: BankCredentials get() = bankCredentials[selectedIndex]

    val uiState: StateFlow<TangemPayBankTransferOnrampDetailsScreenUM>
        field = MutableStateFlow(
            TangemPayBankTransferOnrampDetailsScreenUM(
                status = Status.Loading,
                tabs = persistentListOf(),
                requisites = persistentListOf(),
                requisitesNotes = persistentListOf(),
                fees = TangemPayOnrampFeesUM.Loading,
                isSwiftWarningShown = false,
                limitsTitle = resourceReference(R.string.tangempay_bank_transfer_details_limitations),
                minimumDeposit = null,
                dailyDepositLimit = null,
                limitNotice = null,
                processingTime = null,
                isMoonpayDisclaimerShown = params.product == TangemPayProduct.BANKING_ACCOUNT_EUR,
                onDisclaimerLinkClick = ::onDisclaimerLinkClick,
                onShareClick = ::onShareClick,
                onCloseClick = ::onCloseClick,
            ),
        )

    init {
        val preloadedCredentials = params.preloadedCredentials
        if (preloadedCredentials != null) showPreloadedCredentials(preloadedCredentials) else loadBankDetails()
    }

    fun onCloseClick() {
        router.pop()
    }

    @RemoveWithToggle(toggleName = "AND_19752_BANK_DETAILS_SCREEN_LOADING_ENABLED")
    private fun showPreloadedCredentials(credentials: List<BankCredentials>) {
        showCredentials(credentials)
        if (hasOnrampFees) loadOnrampFees()
    }

    @RemoveWithToggle(toggleName = "AND_19752_BANK_DETAILS_SCREEN_LOADING_ENABLED")
    private fun loadOnrampFees() {
        val feesLoader = TangemPayOnrampFeesLoader(
            getOnrampFeesUseCase = getOnrampFeesUseCase,
            userWalletId = params.userWalletId,
            product = params.product,
            scope = modelScope,
        )
        feesLoader.fees
            .onEach { fees -> uiState.update { state -> state.copy(fees = fees) } }
            .launchIn(modelScope)
        feesLoader.load()
    }

    private fun loadBankDetails() {
        modelScope.launch {
            getBankDetailsUseCase(userWalletId = params.userWalletId, product = params.product).fold(
                ifLeft = { onBankDetailsLoadFailed() },
                ifRight = ::showBankDetails,
            )
        }
    }

    private fun showBankDetails(details: BankDetails) {
        details.onrampFees?.let { fees ->
            uiState.update { state -> state.copy(fees = TangemPayOnrampFeesUMConverter.convert(fees)) }
        }
        analytics.onDetailsLoaded(details.credentials)
        showCredentials(details.credentials)
    }

    private fun showCredentials(credentials: List<BankCredentials>) {
        bankCredentials = credentials
        uiState.update { state -> state.copy(status = Status.Loaded).withSelectedRoute(index = selectedIndex) }
        reportSelectedShown()
    }

    private fun onBankDetailsLoadFailed() {
        if (!isLoadFailureReported) analytics.onLoadFailed()
        isLoadFailureReported = true
        uiState.update { state -> state.copy(status = Status.Error(onRetryClick = ::onRetryClick)) }
    }

    private fun onRetryClick() {
        if (uiState.value.status !is Status.Error) return
        analytics.onRetryClicked()
        uiState.update { state -> state.copy(status = Status.Loading) }
        loadBankDetails()
    }

    private fun onTabClick(index: Int) {
        if (index == selectedIndex) return
        selectedIndex = index
        uiState.update { state -> state.withSelectedRoute(index) }
        reportSelectedShown()
    }

    private fun reportSelectedShown() {
        if (shownIndices.add(selectedIndex)) analytics.onDetailsShown(selectedCredentials)
    }

    private fun TangemPayBankTransferOnrampDetailsScreenUM.withSelectedRoute(
        index: Int,
    ): TangemPayBankTransferOnrampDetailsScreenUM {
        val credentials = bankCredentials[index]
        val isMxnEnabled = moneyAccountFeatureToggles.isMxnEnabled
        val selected = copy(
            tabs = createTabs(selectedIndex = index),
            requisites = requisitesConverter.convert(credentials),
            requisitesNotes = TangemPayRequisitesNotesUMConverter.convert(credentials),
            isSwiftWarningShown = !credentials.isSpei && !credentials.isSepa,
            limitsTitle = resourceReference(
                if (credentials.isSepa) {
                    R.string.tangempay_bank_transfer_details_limits
                } else {
                    R.string.tangempay_bank_transfer_details_limitations
                },
            ),
            minimumDeposit = TangemPayMinimumDepositUMConverter.convert(credentials)
                ?.takeIf { isMxnEnabled || credentials.isSepa },
            limitNotice = resourceReference(R.string.tangempay_bank_transfer_details_eur_limit_notice)
                .takeIf { credentials.isSepa },
            processingTime = credentials.toProcessingTime(),
        )
        if (hasOnrampFees) {
            return selected.copy(dailyDepositLimit = dailyDepositLimitConverter.convert(credentials))
        }
        return selected.copy(
            fees = TangemPayRouteFeeUMConverter.convert(credentials),
            dailyDepositLimit = dailyDepositLimitConverter.convert(credentials)
                ?.takeUnless { isMxnEnabled || credentials.isSepa },
        )
    }

    private fun BankCredentials.toProcessingTime(): ProcessingTimeUM? {
        val railName = rail?.takeIf { isSepa } ?: return null
        return ProcessingTimeUM(
            rail = stringReference(railName),
            value = resourceReference(R.string.tangempay_bank_transfer_details_processing_time_sepa),
        )
    }

    private fun createTabs(selectedIndex: Int): ImmutableList<TangemTabItemUM> {
        if (bankCredentials.size < 2) return persistentListOf()
        return bankCredentials.mapIndexed { index, credentials ->
            TangemTabItemUM.Content(
                id = index.toString(),
                label = stringReference(credentials.depositCurrencyCode),
                isSelected = index == selectedIndex,
                onClick = { onTabClick(index) },
            )
        }.toImmutableList()
    }

    private fun onCopyClick(field: RequisiteField, value: String) {
        analytics.onFieldCopied(field = field, credentials = selectedCredentials)
        clipboardManager.setText(text = value, isSensitive = true)
    }

    private fun onShareClick() {
        analytics.onShareClicked(selectedCredentials)
        val requisites = uiState.value.requisites
        shareManager.shareText(requisites.joinToString(separator = "\n") { "${it.key}: ${it.copyValue}" })
    }

    private fun onDisclaimerLinkClick(url: String) {
        urlOpener.openUrl(url)
    }
}