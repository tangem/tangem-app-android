package com.tangem.feature.tester.presentation.deeplinks.state

import androidx.compose.ui.text.input.TextFieldValue
import com.tangem.core.ui.ds2.search.TangemSearch
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

/**
 * State of the tester screen that fires every registered deep link.
 *
 * @property link     the link the top block fires; prefilled when an item is picked, editable by hand
 * @property selected the picked item, its flags decide which top buttons are enabled; `null` for a hand-typed link
 * @property groups   the `@DeepLinkKey` bindings matching the search, grouped by scheme; empty groups are dropped
 */
internal data class TesterDeepLinksUM(
    val searchBar: TangemSearch.State,
    val onBackClick: () -> Unit = {},
    val link: TextFieldValue = TextFieldValue(),
    val onLinkChange: (TextFieldValue) -> Unit = {},
    val selected: DeepLinkItemUM? = null,
    val onOpenClick: () -> Unit = {},
    val onPushClick: () -> Unit = {},
    val onCopyClick: () -> Unit = {},
    val groups: ImmutableList<DeepLinkGroupUM> = persistentListOf(),
) {

    data class DeepLinkGroupUM(val title: String, val items: ImmutableList<DeepLinkItemUM>)

    /**
     * @property key        registry key the handler is bound under
     * @property sampleLink link put into the top block when the item is picked
     * @property hasPreset  `false` when the tester has no sample params for [key] — [sampleLink] is the bare key
     * @property isEnabled  `false` when the handler is switched off (its feature toggle) — the registry skips it
     * @property canOpen    `false` for push-only links, which the app drops when they come from outside
     * @property canPush    `false` when the handler refuses links that come from a push
     */
    data class DeepLinkItemUM(
        val key: String,
        val sampleLink: String,
        val hasPreset: Boolean,
        val isEnabled: Boolean,
        val canOpen: Boolean,
        val canPush: Boolean,
        val onClick: () -> Unit,
    )
}