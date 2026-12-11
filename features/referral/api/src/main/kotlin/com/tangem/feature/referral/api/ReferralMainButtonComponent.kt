package com.tangem.feature.referral.api

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.ui.Modifier
import com.tangem.core.decompose.factory.ComponentFactory
import kotlinx.coroutines.flow.StateFlow

/** Referral entry in the main screen top bar. The host shows [Content] only while [isVisible] is true */
@Stable
interface ReferralMainButtonComponent {

    val isVisible: StateFlow<Boolean>

    /**
     * @param onExpandedChange true from the start of the expansion until the button has fully collapsed;
     * the host keeps the button in the bar meanwhile, even if the bar wants the space for something else
     */
    @Composable
    fun Content(onExpandedChange: (Boolean) -> Unit, modifier: Modifier)

    interface Factory : ComponentFactory<Unit, ReferralMainButtonComponent>
}