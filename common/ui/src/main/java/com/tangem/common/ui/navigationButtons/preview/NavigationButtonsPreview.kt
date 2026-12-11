package com.tangem.common.ui.navigationButtons.preview

import com.tangem.common.ui.navigationButtons.NavigationButton
import com.tangem.common.ui.navigationButtons.NavigationButtonsState
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.R as CoreUiR

internal object NavigationButtonsPreview {

    private val extraButtons = NavigationButton(
        textReference = resourceReference(R.string.common_explore),
        iconRes = CoreUiR.drawable.ic_tangem_24,
        isSecondary = true,
        isIconVisible = true,
        shouldShowProgress = false,
        isEnabled = true,
        onClick = {},
    ) to NavigationButton(
        textReference = resourceReference(R.string.common_share),
        iconRes = CoreUiR.drawable.ic_tangem_24,
        isSecondary = true,
        isIconVisible = true,
        shouldShowProgress = false,
        isEnabled = true,
        onClick = {},
    )

    private val finished = NavigationButton(
        textReference = resourceReference(R.string.common_close),
        isSecondary = false,
        isIconVisible = false,
        shouldShowProgress = false,
        isEnabled = true,
        onClick = {},
    )

    val allButtons = NavigationButtonsState.Data(
        primaryButton = finished,
        extraButtons = extraButtons,
        txUrl = "https://tangem.com",
        onTextClick = {},
    )
}