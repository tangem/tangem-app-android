package com.tangem.features.feed.earn.earntype.intro

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.domain.models.earn.PreselectedEarnType

internal class EarnTypeIntroComponent(
    context: AppComponentContext,
    type: PreselectedEarnType,
    private val onContinue: () -> Unit,
    private val onClose: () -> Unit,
) : ComposableContentComponent, AppComponentContext by context {

    private val state = earnTypeIntroUM(type)

    @Composable
    override fun Content(modifier: Modifier) {
        EarnTypeIntroScreen(
            state = state,
            onContinueClick = onContinue,
            onCloseClick = onClose,
            modifier = modifier,
        )
    }
}