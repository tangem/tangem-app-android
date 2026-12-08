package com.tangem.features.send.mcp.model

import arrow.core.getOrElse
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.mcp.models.McpAgent
import com.tangem.domain.mcp.models.analytics.McpIntentAnalyticsEvent
import com.tangem.domain.mcp.models.analytics.McpIntentAnalyticsEvent.IntentType
import com.tangem.domain.mcp.models.analytics.McpIntentAnalyticsEvent.Reason
import com.tangem.domain.mcp.models.analytics.McpIntentHistoryAnalyticsEvent
import com.tangem.domain.mcp.repository.McpRepository
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.transaction.error.SendIntentError
import com.tangem.domain.transaction.models.SendIntent
import com.tangem.domain.transaction.usecase.GetSendIntentUseCase
import com.tangem.features.send.api.SendFeatureEntry
import com.tangem.features.send.api.mcp.SendIntentComponent
import com.tangem.features.send.mcp.SendIntentSendRouteConverter
import com.tangem.features.send.mcp.SendIntentSource
import com.tangem.features.send.mcp.SendIntentSourceResolver
import com.tangem.features.tokendetails.TokenDetailsFeatureEntry
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

private const val AGENT_LOOKUP_TIMEOUT_MILLIS = 3_000L

/**
 * Reads the send intent for the requested wallet, offers it to the owner and hands it over to the Send screen that
 * carries it out. An intent the wallet cannot act on is said so by the sheet.
 */
@Suppress("LongParameterList")
@ModelScoped
internal class SendIntentModel @Inject constructor(
    override val dispatchers: CoroutineDispatcherProvider,
    private val router: Router,
    private val getSendIntentUseCase: GetSendIntentUseCase,
    private val userWalletsListRepository: UserWalletsListRepository,
    private val sourceResolver: SendIntentSourceResolver,
    private val mcpRepository: McpRepository,
    private val offerConverter: SendIntentOfferConverter,
    private val processedConverter: SendIntentProcessedConverter,
    private val cantReachConverter: SendIntentCantReachConverter,
    private val sendRouteConverter: SendIntentSendRouteConverter,
    private val analyticsEventHandler: AnalyticsEventHandler,
    paramsContainer: ParamsContainer,
) : Model() {

    private val params = paramsContainer.require<SendIntentComponent.Params>()

    private var loadJob: Job? = null
    private var loadedRoute: SendFeatureEntry.Send? = null
    private var isFinished = false

    val sheet: StateFlow<SendIntentUM?>
        field = MutableStateFlow(null)

    init {
        TangemLogger.i("Send intent received: id=${params.intentId}")
        loadJob = modelScope.launch { loadIntent() }
    }

    fun onClose() {
        if (!finish()) return
        router.pop()
    }

    override fun onDestroy() {
        finish()
        super.onDestroy()
    }

    private fun finish(): Boolean {
        if (isFinished) return false
        isFinished = true
        loadedRoute = null
        loadJob?.cancel()
        loadJob = null
        return true
    }

    private suspend fun loadIntent() {
        val walletId = params.walletId ?: userWalletsListRepository.selectedUserWalletSync()?.walletId
            ?: return closeWithoutSheet(reason = "no wallet is selected")

        val intent = getSendIntentUseCase(intentId = params.intentId)
            .getOrElse { error -> return showReadFailure(error) }
        if (intent.isHandled) return showProcessed(walletId = walletId, intent = intent)

        val source = sourceResolver.resolve(userWalletId = walletId, intent = intent)
        if (source !is SendIntentSource.Found) {
            return showCantReach(
                reason = "the wallet does not send from it: $source",
                failure = SendIntentLoadFailure(
                    reason = when (source) {
                        SendIntentSource.TokenMissing -> Reason.TokenMissing
                        SendIntentSource.OtherSender -> Reason.WrongWallet
                        else -> Reason.Unknown
                    },
                ),
            )
        }

        val route = sendRouteConverter.convert(
            SendIntentSendRouteConverter.Input(intent = intent, userWalletId = walletId, currency = source.currency),
        ).getOrElse { error ->
            return showCantReach(
                reason = "the amount of the intent is invalid",
                failure = SendIntentLoadFailure(Reason.InvalidAmount),
                error = error,
            )
        }

        val agent = getAgent(intent)
        val offer = offerConverter.convert(
            SendIntentOfferConverter.Input(
                intent = intent,
                currency = source.currency,
                agent = agent,
                onProceed = ::onProceed,
            ),
        ) ?: return showCantReach(
            reason = "the amount of the intent is malformed",
            failure = SendIntentLoadFailure(Reason.InvalidAmount),
        )

        currentCoroutineContext().ensureActive()
        loadedRoute = route
        sheet.value = offer
        analyticsEventHandler.send(
            McpIntentAnalyticsEvent.IntentScreenOpened(
                intentId = params.intentId,
                type = IntentType.Send,
                agent = agent,
                blockchain = source.currency.network.name,
                token = source.currency.symbol,
            ),
        )
    }

    private fun showReadFailure(error: Throwable) {
        when (error) {
            is SendIntentError.AlreadyCompleted -> showProcessed(
                intent = null,
                currency = null,
                failure = SendIntentLoadFailure.ofReadError(error),
            )
            else -> showCantReach(
                reason = "the intent cannot be read",
                failure = SendIntentLoadFailure.ofReadError(error),
                error = error,
                canRetry = error is SendIntentError.Unreachable,
            )
        }
    }

    private suspend fun showProcessed(walletId: UserWalletId, intent: SendIntent) {
        val source = sourceResolver.resolve(userWalletId = walletId, intent = intent) as? SendIntentSource.Found

        showProcessed(
            intent = intent,
            currency = source?.currency,
            failure = SendIntentLoadFailure(Reason.AlreadyProcessed),
            walletId = walletId,
        )
    }

    private fun showProcessed(
        intent: SendIntent?,
        currency: CryptoCurrency?,
        failure: SendIntentLoadFailure,
        walletId: UserWalletId? = null,
    ) {
        if (isFinished) return
        TangemLogger.i("Send intent ${params.intentId} has already been carried out")
        sheet.value = processedConverter.convert(
            SendIntentProcessedConverter.Input(
                intent = intent,
                currency = currency,
                onClose = ::onClose,
                onToTransactions = if (walletId != null && currency != null) {
                    { onToTransactions(walletId = walletId, currency = currency) }
                } else {
                    null
                },
            ),
        )
        sendLoadFailed(failure)
    }

    private fun onToTransactions(walletId: UserWalletId, currency: CryptoCurrency) {
        if (!finish()) return
        if (params.isFromHistory) {
            analyticsEventHandler.send(McpIntentHistoryAnalyticsEvent.ButtonToTransactions(type = IntentType.Send))
        }
        val route = TokenDetailsFeatureEntry(userWalletId = walletId, currency = currency)

        // The sheet lives in its own slot: the root stack is changed as it is, then the sheet is dismissed. A token
        // screen in the stack is matched by wallet and currency, as it may carry a navigation action
        router.navigate(
            transformer = { stack ->
                val index = stack.indexOfLast { it is TokenDetailsFeatureEntry && it.isScreenOf(walletId, currency) }
                if (index == -1) stack + route else stack.take(index + 1)
            },
            onComplete = { isSuccess ->
                // A custom completion replaces the router's own, which reports the failure to the user. The finished
                // sheet is closed either way: its buttons no longer act
                if (!isSuccess) {
                    router.defaultCompletionHandler(
                        isSuccess = false,
                        errorMessage = "Unable to open the token of send intent ${params.intentId}",
                    )
                }
                router.pop()
            },
        )
    }

    private fun TokenDetailsFeatureEntry.isScreenOf(walletId: UserWalletId, currency: CryptoCurrency): Boolean =
        userWalletId == walletId && this.currency.id == currency.id

    /** Not knowing the agent must not hold the offer back, so a slow or failed lookup gives the unknown agent. */
    private suspend fun getAgent(intent: SendIntent): McpAgent {
        val clientId = intent.clientId.orEmpty()

        return withTimeoutOrNull(AGENT_LOOKUP_TIMEOUT_MILLIS) { mcpRepository.getAgent(clientId) }
            ?: McpAgent.unknown(clientId)
    }

    private fun showCantReach(
        reason: String,
        failure: SendIntentLoadFailure,
        error: Throwable? = null,
        canRetry: Boolean = false,
    ) {
        if (isFinished) return
        TangemLogger.e("Send intent ${params.intentId} is not offered: $reason", error)
        sheet.value = cantReachConverter.convert(
            SendIntentCantReachConverter.Input(onRetry = if (canRetry) ::onRetry else null, onClose = ::onClose),
        )
        sendLoadFailed(failure)
    }

    private fun sendLoadFailed(failure: SendIntentLoadFailure) {
        analyticsEventHandler.send(
            McpIntentAnalyticsEvent.IntentLoadFailed(
                intentId = params.intentId,
                type = IntentType.Send,
                reason = failure.reason,
                errorCode = failure.errorCode,
            ),
        )
    }

    private fun closeWithoutSheet(reason: String) {
        if (!finish()) return
        TangemLogger.i("Send intent ${params.intentId} is not offered: $reason")
        router.pop()
    }

    /** The sheet stays on screen until the new answer replaces it: removing it would dismiss the model. */
    private fun onRetry() {
        if (isFinished || loadJob?.isActive == true) return
        loadJob = modelScope.launch { loadIntent() }
    }

    private fun onProceed() {
        val route = loadedRoute ?: return
        var isCoveredByOtherScreen = false

        router.navigate(
            transformer = { stack ->
                val isOnTop = stack.lastOrNull() == route
                isCoveredByOtherScreen = !isOnTop && route in stack
                // An existing Send may be broadcasting even when the Card SDK UI is no longer visible, so it is
                // neither replaced nor popped back to
                if (isOnTop || isCoveredByOtherScreen) stack else stack + route
            },
            onComplete = { isSuccess ->
                when {
                    !isSuccess -> showCantReach(
                        reason = "the send could not be opened",
                        failure = SendIntentLoadFailure(Reason.SendNotOpened),
                    )
                    isCoveredByOtherScreen -> showCantReach(
                        reason = "the send is already open behind another screen",
                        failure = SendIntentLoadFailure(Reason.SendNotOpened),
                    )
                    else -> onSendOpened()
                }
            },
        )
    }

    private fun onSendOpened() {
        if (!finish()) return
        analyticsEventHandler.send(
            McpIntentAnalyticsEvent.ButtonContinue(intentId = params.intentId, type = IntentType.Send),
        )
        router.pop()
    }
}