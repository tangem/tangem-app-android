package com.tangem.features.walletconnect.connections.model

import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.DialogMessage
import com.tangem.domain.mcp.McpRequestService
import com.tangem.domain.mcp.models.McpIntentHistoryItem
import com.tangem.domain.mcp.models.McpRequest
import com.tangem.domain.mcp.models.analytics.McpIntentHistoryAnalyticsEvent
import com.tangem.domain.mcp.usecase.GetMcpIntentHistoryUseCase
import com.tangem.features.mcp.api.analytics.McpAnalyticsErrorCode
import com.tangem.features.walletconnect.connections.components.McpIntentsHistoryComponent
import com.tangem.features.walletconnect.connections.entity.McpIntentsHistoryUM
import com.tangem.features.walletconnect.impl.R
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.coroutines.JobHolder
import com.tangem.utils.coroutines.saveIn
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@ModelScoped
internal class McpIntentsHistoryModel @Inject constructor(
    override val dispatchers: CoroutineDispatcherProvider,
    private val getMcpIntentHistoryUseCase: GetMcpIntentHistoryUseCase,
    private val mcpRequestService: McpRequestService,
    private val messageSender: UiMessageSender,
    private val analytics: AnalyticsEventHandler,
    paramsContainer: ParamsContainer,
) : Model() {

    private val params = paramsContainer.require<McpIntentsHistoryComponent.Params>()
    private val groupFactory = McpIntentsHistoryGroupFactory()
    private val loadJobHolder = JobHolder()

    private var loadedItems = emptyList<McpIntentHistoryItem>()

    /** The next one-based backend page, `null` once the last one is read. */
    private var nextPage: Int? = FIRST_PAGE
    private var loadedPages = 0

    val uiState: StateFlow<McpIntentsHistoryUM>
        field = MutableStateFlow(
            McpIntentsHistoryUM(
                agentName = params.agentName,
                content = McpIntentsHistoryUM.Content.Loading,
                onDismiss = params.callback::onIntentsHistoryDismiss,
            ),
        )

    init {
        loadNextPage()
    }

    private fun loadNextPage() {
        val page = nextPage ?: return
        if (loadJobHolder.isActive) return

        if (loadedPages > 0) showContent(nextPage = McpIntentsHistoryUM.NextPage.Loading)

        modelScope.launch {
            getMcpIntentHistoryUseCase(walletId = params.walletId, sessionId = params.sessionId, page = page).fold(
                ifLeft = { error ->
                    val errorCode = McpAnalyticsErrorCode.of(error)
                    analytics.send(McpIntentHistoryAnalyticsEvent.HistoryLoadFailed(errorCode = errorCode))
                    showError()
                    if (loadedPages > 0) {
                        showContent(nextPage = McpIntentsHistoryUM.NextPage.Error(onRetry = ::loadNextPage))
                    }
                },
                ifRight = { page ->
                    if (loadedPages == 0) {
                        analytics.send(
                            McpIntentHistoryAnalyticsEvent.HistoryScreenOpened(
                                agentName = params.analyticsAgentName,
                                total = page.total,
                            ),
                        )
                    }
                    loadedItems = (loadedItems + page.items).distinctBy(McpIntentHistoryItem::intentId)
                    nextPage = page.nextPage
                    loadedPages++
                    showContent(nextPage = readyNextPage())
                },
            )
        }.saveIn(loadJobHolder)
    }

    private fun readyNextPage(): McpIntentsHistoryUM.NextPage {
        val page = nextPage ?: return McpIntentsHistoryUM.NextPage.End

        return McpIntentsHistoryUM.NextPage.Ready(page = page, onLoadMore = ::loadNextPage)
    }

    private fun showContent(nextPage: McpIntentsHistoryUM.NextPage) {
        if (loadedItems.isEmpty() && this.nextPage == null) {
            uiState.value = uiState.value.copy(content = McpIntentsHistoryUM.Content.Empty)
            return
        }

        val groups = groupFactory.create(
            items = loadedItems,
            agentConnectedAtMillis = params.connectedAtMillis.takeIf { this.nextPage == null },
            onIntentClick = ::onIntentClick,
        )

        uiState.value = uiState.value.copy(
            content = McpIntentsHistoryUM.Content.Data(groups = groups.toImmutableList(), nextPage = nextPage),
        )
    }

    private fun onIntentClick(item: McpIntentHistoryItem) {
        analytics.send(McpIntentHistoryAnalyticsEvent.IntentSelected(source = item.source, status = item.status))
        mcpRequestService.request(
            McpRequest.Intent(
                id = item.intentId,
                source = item.source,
                walletId = params.walletId,
                isFromHistory = true,
            ),
        )
    }

    private fun showError() {
        val isNothingToShow = loadedPages == 0

        messageSender.send(
            DialogMessage(
                title = resourceReference(R.string.common_something_went_wrong),
                message = resourceReference(R.string.common_try_again_later),
                onDismissRequest = { if (isNothingToShow) params.callback.onIntentsHistoryDismiss() },
            ),
        )
    }

    private companion object {
        const val FIRST_PAGE = 1
    }
}