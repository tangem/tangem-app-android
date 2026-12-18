package com.tangem.feature.tester.presentation.deeplinks.viewmodels

import android.content.Context
import android.widget.Toast
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tangem.core.navigation.deeplink.DeepLinkHandler
import com.tangem.core.navigation.deeplink.DeeplinkLauncher
import com.tangem.core.res.R as CoreResR
import com.tangem.core.ui.clipboard.ClipboardManager
import com.tangem.core.ui.ds2.search.TangemSearch
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.feature.tester.presentation.deeplinks.DeepLinkPresets
import com.tangem.feature.tester.presentation.deeplinks.state.TesterDeepLinksUM
import com.tangem.feature.tester.presentation.deeplinks.state.TesterDeepLinksUM.DeepLinkGroupUM
import com.tangem.feature.tester.presentation.deeplinks.state.TesterDeepLinksUM.DeepLinkItemUM
import com.tangem.feature.tester.presentation.navigation.InnerTesterRouter
import com.tangem.features.tester.api.TestPushEmitter
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Provider

/**
 * Lists every registered deep link and fires it the way a real one arrives: "Open" goes through [DeeplinkLauncher]
 * (an external intent to MainActivity), "Push" through [TestPushEmitter] (a notification whose tap opens the link).
 */
@HiltViewModel
internal class TesterDeepLinksViewModel @Inject constructor(
    private val deepLinkHandlers: Map<String, @JvmSuppressWildcards Provider<DeepLinkHandler>>,
    private val deeplinkLauncher: DeeplinkLauncher,
    private val testPushEmitter: TestPushEmitter,
    private val userWalletsListRepository: UserWalletsListRepository,
    private val clipboardManager: ClipboardManager,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    val uiState: StateFlow<TesterDeepLinksUM>
        field = MutableStateFlow(
            TesterDeepLinksUM(
                searchBar = TangemSearch.State(
                    placeholderText = resourceReference(CoreResR.string.common_search),
                    query = "",
                    onQueryChange = ::onQueryChange,
                    isActive = false,
                    onActiveChange = ::onActiveChange,
                    onClearClick = { onQueryChange(query = "") },
                ),
                onLinkChange = ::onLinkChange,
                onOpenClick = ::onOpenClick,
                onPushClick = ::onPushClick,
                onCopyClick = ::onCopyClick,
            ),
        )

    private var allItems: List<DeepLinkItemUM> = emptyList()

    init {
        viewModelScope.launch {
            val selectedWalletId = userWalletsListRepository.selectedUserWalletSync()?.walletId?.stringValue
            val items = deepLinkHandlers.toSortedMap().map { (key, handler) ->
                createItem(key = key, handler = handler.get(), selectedWalletId = selectedWalletId)
            }
            allItems = items
            uiState.update { it.copy(groups = groupByScheme(items)) }
        }
    }

    fun setupNavigation(router: InnerTesterRouter) {
        uiState.update { it.copy(onBackClick = router::back) }
    }

    private fun onLinkChange(link: TextFieldValue) {
        uiState.update { state ->
            // A link typed over another key no longer belongs to the picked item, so its flags stop applying
            val selected = state.selected?.takeIf { link.text.trim().startsWith(it.key) }
            state.copy(link = link, selected = selected)
        }
    }

    private fun onQueryChange(query: String) {
        val matching = allItems.filter { it.key.contains(query.trim(), ignoreCase = true) }
        uiState.update { it.copy(searchBar = it.searchBar.copy(query = query), groups = groupByScheme(matching)) }
    }

    private fun onActiveChange(isActive: Boolean) {
        uiState.update { it.copy(searchBar = it.searchBar.copy(isActive = isActive)) }
    }

    private fun groupByScheme(items: List<DeepLinkItemUM>): ImmutableList<DeepLinkGroupUM> = items
        .groupBy { item -> item.key.schemeTitle() }
        .toList()
        .sortedBy { (title, _) -> SCHEME_ORDER.indexOf(title).takeIf { it >= 0 } ?: SCHEME_ORDER.size }
        .map { (title, groupItems) -> DeepLinkGroupUM(title = title, items = groupItems.toImmutableList()) }
        .toImmutableList()

    private fun String.schemeTitle(): String {
        val scheme = substringBefore(':')
        return if (startsWith("$scheme://")) "$scheme://" else "$scheme:"
    }

    private fun onItemClick(key: String) {
        uiState.update { state ->
            val item = allItems.firstOrNull { item -> item.key == key } ?: return@update state
            state.copy(
                link = TextFieldValue(text = item.sampleLink, selection = TextRange(item.sampleLink.length)),
                selected = item,
            )
        }
    }

    private fun onOpenClick() {
        open(uiState.value.link.text)
    }

    private fun onPushClick() {
        push(uiState.value.link.text)
    }

    private fun onCopyClick() {
        val state = uiState.value
        val link = state.link.text.trim().ifEmpty { return }
        clipboardManager.setText(text = link, isSensitive = false, label = "Deep link")
        Toast.makeText(context, "Deep link copied", Toast.LENGTH_SHORT).show()
    }

    private fun createItem(key: String, handler: DeepLinkHandler, selectedWalletId: String?): DeepLinkItemUM {
        val preset = DeepLinkPresets.find(key)
        return DeepLinkItemUM(
            key = key,
            sampleLink = DeepLinkPresets.buildLink(key, selectedWalletId),
            hasPreset = preset != null,
            isEnabled = handler.isEnabled,
            canOpen = preset?.isPushOnly != true,
            canPush = handler.isOpenableFromPush,
            onClick = { onItemClick(key) },
        )
    }

    private fun open(rawLink: String) {
        val link = rawLink.trim().ifEmpty { return }
        deeplinkLauncher.launch(link, shouldReportFailure = false)
    }

    private fun push(rawLink: String) {
        val link = rawLink.trim().ifEmpty { return }
        testPushEmitter.emit(mapOf(DEEPLINK_KEY to link, TITLE_KEY to "Deep link test", BODY_KEY to link))
        Toast.makeText(context, "Push sent — tap the notification", Toast.LENGTH_SHORT).show()
    }

    private companion object {
        val SCHEME_ORDER = listOf("tangem://", "https://", "wc:")

        // Push payload keys read by PayloadToDeeplinkConverter and the notification builder
        const val DEEPLINK_KEY = "deeplink"
        const val TITLE_KEY = "title"
        const val BODY_KEY = "body"
    }
}