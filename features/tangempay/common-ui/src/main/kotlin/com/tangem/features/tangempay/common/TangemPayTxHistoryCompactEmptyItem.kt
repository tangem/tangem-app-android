package com.tangem.features.tangempay.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.tangem.core.ui.ds2.avatar.TangemAvatar
import com.tangem.core.ui.extensions.stringResourceSafe
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.test.EmptyTransactionBlockTestTags
import com.tangem.features.tangempay.commonui.R
import com.tangem.core.res.R as CoreResR

private const val COMPACT_EMPTY_ITEM_KEY = "compactEmptyHistory"

fun LazyListScope.tangemPayTxHistoryCompactEmptyItem() {
    item(key = COMPACT_EMPTY_ITEM_KEY, contentType = COMPACT_EMPTY_ITEM_KEY) {
        TangemPayCompactTransactionEmptyBlock(
            modifier = Modifier
                .padding(start = 16.dp, top = 64.dp, end = 16.dp)
                .fillMaxWidth(),
        )
    }
}

@Composable
private fun TangemPayCompactTransactionEmptyBlock(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.testTag(EmptyTransactionBlockTestTags.BLOCK),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        TangemAvatar(
            state = TangemAvatar.UiState.Icon(iconRes = R.drawable.ic_tangem_pay_empty_history_20),
            size = TangemAvatar.Size.X40,
            modifier = Modifier.testTag(EmptyTransactionBlockTestTags.ICON),
        )
        Text(
            modifier = Modifier.testTag(EmptyTransactionBlockTestTags.TEXT),
            text = stringResourceSafe(CoreResR.string.tangempay_transaction_history_empty),
            style = TangemTheme.typography3.subheading.medium,
            color = TangemTheme.colors3.text.primary,
            textAlign = TextAlign.Center,
        )
    }
}