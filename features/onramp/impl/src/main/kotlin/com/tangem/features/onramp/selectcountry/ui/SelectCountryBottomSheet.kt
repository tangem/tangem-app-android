package com.tangem.features.onramp.selectcountry.ui

import androidx.compose.runtime.Composable
import com.tangem.core.ui.components.bottomsheets.sheet.TangemBottomSheet
import com.tangem.core.ui.components.bottomsheets.TangemBottomSheetConfig
import com.tangem.core.ui.components.bottomsheets.TangemBottomSheetConfigContent

@Composable
internal fun SelectCountryBottomSheet(
    config: TangemBottomSheetConfig,
    addBottomInsets: Boolean = true,
    content: @Composable () -> Unit,
) {
    TangemBottomSheet<TangemBottomSheetConfigContent.Empty>(
        config = config,
        addBottomInsets = addBottomInsets,
        content = { content() },
    )
}