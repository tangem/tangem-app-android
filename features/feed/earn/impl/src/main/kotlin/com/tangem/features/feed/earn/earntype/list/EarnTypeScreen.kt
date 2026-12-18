@file:RemoveWithToggle(
    toggleName = "TWI_2020_ALL_SERVICES_PHASE_TWO_ENABLED",
    description = "The locked-type Earn list is replaced by the Earn tab of the shtorka",
)

package com.tangem.features.feed.earn.earntype.list

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.tangem.core.ui.ds2.scaffold.TangemTopBarScaffold
import com.tangem.core.ui.ds2.topnavigation.TangemTopNavigation
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.res.TangemTheme
import com.tangem.features.feed.earn.ui.EarnFeedTabContent
import com.tangem.features.feed.earn.ui.state.EarnFeedTabUM
import com.tangem.utils.annotations.RemoveWithToggle

@Composable
internal fun EarnTypeScreen(
    title: TextReference,
    state: EarnFeedTabUM,
    listState: LazyListState,
    onCloseClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TangemTopBarScaffold(
        modifier = modifier,
        containerColor = TangemTheme.colors3.bg.primary,
        topBar = {
            TangemTopNavigation(
                title = title,
                contentAlign = TangemTopNavigation.ContentAlign.Center,
                onClose = onCloseClick,
            )
        },
    ) { contentPadding ->
        EarnFeedTabContent(
            state = state,
            listState = listState,
            contentPadding = contentPadding,
            promoBanners = null,
        )
    }
}