package com.tangem.feature.referral.mainbutton

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.model.getOrCreateModel
import com.tangem.feature.referral.api.ReferralMainButtonComponent
import com.tangem.feature.referral.mainbutton.model.ReferralMainButtonModel
import com.tangem.feature.referral.mainbutton.model.ReferralMainButtonUM
import com.tangem.feature.referral.mainbutton.ui.ReferralMainButton
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import kotlinx.coroutines.flow.StateFlow

@Suppress("UnusedPrivateProperty")
internal class DefaultReferralMainButtonComponent @AssistedInject constructor(
    @Assisted appComponentContext: AppComponentContext,
    @Assisted params: Unit,
) : ReferralMainButtonComponent, AppComponentContext by appComponentContext {

    private val model: ReferralMainButtonModel = getOrCreateModel()

    override val isVisible: StateFlow<Boolean> = model.isVisible

    @Composable
    override fun Content(onExpandedChange: (Boolean) -> Unit, modifier: Modifier) {
        val state by model.uiState.collectAsStateWithLifecycle()
        val shown = state as? ReferralMainButtonUM.Shown ?: return
        ReferralMainButton(
            state = shown,
            onExpandedChange = onExpandedChange,
            modifier = modifier,
        )
    }

    @AssistedFactory
    interface Factory : ReferralMainButtonComponent.Factory {
        override fun create(context: AppComponentContext, params: Unit): DefaultReferralMainButtonComponent
    }
}