package com.tangem.features.collectibles.impl.activitylog.details.model

import androidx.annotation.StringRes
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.navigation.url.UrlOpener
import com.tangem.core.res.R
import com.tangem.core.ui.R as CoreUiR
import com.tangem.core.ui.clipboard.ClipboardManager
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.SnackbarMessage
import com.tangem.domain.balancehiding.GetBalanceHidingSettingsUseCase
import com.tangem.domain.collectibles.account.flow.CollectiblesAccountStatusSupplier
import com.tangem.domain.collectibles.models.CollectibleActivityEvent
import com.tangem.domain.collectibles.usecase.GetCollectibleActivityEventUseCase
import com.tangem.domain.txhistory.usecase.GetExplorerTransactionUrlUseCase
import com.tangem.features.collectibles.impl.common.analytics.CollectiblesAnalyticsEvent
import com.tangem.features.collectibles.impl.common.analytics.CollectiblesAnalyticsEvent.SupportSource
import com.tangem.features.collectibles.impl.common.analytics.toAnalyticsType
import com.tangem.features.collectibles.impl.activitylog.details.CollectiblesActivityDetailsComponent
import com.tangem.features.collectibles.impl.activitylog.details.model.converter.CollectiblesActivityDetailsConverter
import com.tangem.features.collectibles.impl.activitylog.details.ui.state.CollectiblesActivityDetailsUM
import com.tangem.features.collectibles.impl.support.CollectiblesSupportChatRouteFactory
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import javax.inject.Inject

@Suppress("LongParameterList")
@ModelScoped
internal class CollectiblesActivityDetailsModel @Inject constructor(
    paramsContainer: ParamsContainer,
    private val getBalanceHidingSettingsUseCase: GetBalanceHidingSettingsUseCase,
    private val getActivityEventUseCase: GetCollectibleActivityEventUseCase,
    private val router: Router,
    private val collectiblesAccountStatusSupplier: CollectiblesAccountStatusSupplier,
    private val getExplorerTransactionUrlUseCase: GetExplorerTransactionUrlUseCase,
    private val supportChatRouteFactory: CollectiblesSupportChatRouteFactory,
    private val clipboardManager: ClipboardManager,
    private val messageSender: UiMessageSender,
    private val urlOpener: UrlOpener,
    private val analyticsEventHandler: AnalyticsEventHandler,
    override val dispatchers: CoroutineDispatcherProvider,
) : Model() {

    private val params = paramsContainer.require<CollectiblesActivityDetailsComponent.Params>()

    private val converter = CollectiblesActivityDetailsConverter(
        onCopyAddress = { address -> copy(text = address, message = R.string.address_book_address_copied) },
        onCopyTxId = { txId -> copy(text = txId, message = R.string.express_transaction_id_copied) },
        onExploreClick = ::onExploreClick,
        onGetAssistanceClick = ::onGetAssistanceClick,
    )

    val uiState: StateFlow<CollectiblesActivityDetailsUM?>
        field = MutableStateFlow(null)

    init {
        loadDetails()
    }

    private fun loadDetails() {
        modelScope.launch {
            val event = getActivityEventUseCase(userWalletId = params.userWalletId, eventId = params.eventId)
            if (event == null) {
                TangemLogger.e("Collectibles: no activity event ${params.eventId}")
                params.callback.onDetailsDismissRequest()
                return@launch
            }

            getBalanceHidingSettingsUseCase.isBalanceHidden().collect { isBalanceHidden ->
                uiState.value = converter.convert(event = event, isBalanceHidden = isBalanceHidden)
            }
        }
    }

    private fun copy(text: String, @StringRes message: Int) {
        clipboardManager.setText(text = text, isSensitive = false)
        messageSender.send(
            SnackbarMessage(message = resourceReference(message), startIconId = CoreUiR.drawable.ic_check_24),
        )
    }

    private fun onExploreClick(event: CollectibleActivityEvent) {
        modelScope.launch {
            val usdcToken = collectiblesAccountStatusSupplier(params.userWalletId).firstOrNull()?.balance?.usdcToken
            if (usdcToken == null) {
                TangemLogger.e("Collectibles: no vault token to open the activity event in the explorer")
                return@launch
            }

            getExplorerTransactionUrlUseCase(txHash = event.txHash, currency = usdcToken).fold(
                ifLeft = { error -> TangemLogger.e("Collectibles: no explorer url for the activity event: $error") },
                ifRight = { url -> urlOpener.openUrl(url) },
            )
        }
    }

    private fun onGetAssistanceClick(event: CollectibleActivityEvent) {
        analyticsEventHandler.send(
            CollectiblesAnalyticsEvent.GetAssistanceScreenOpened(SupportSource.ActivityLog, event.toAnalyticsType()),
        )
        modelScope.launch {
            val route = supportChatRouteFactory.create(userWalletId = params.userWalletId, failedTxId = event.txId)

            params.callback.onDetailsDismissRequest()
            route?.let(router::push)
        }
    }
}