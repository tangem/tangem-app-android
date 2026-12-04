package com.tangem.features.collectibles.impl.nftdetails.physicaldelivery

import androidx.compose.runtime.Composable
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.ui.decompose.ComposableBottomSheetComponent

internal class CollectiblesPhysicalDeliveryComingSoonSheetComponent(
    appComponentContext: AppComponentContext,
    private val onPartnerClick: () -> Unit,
    private val onDismiss: () -> Unit,
) : ComposableBottomSheetComponent, AppComponentContext by appComponentContext {

    override fun dismiss() {
        onDismiss()
    }

    @Composable
    override fun BottomSheet() {
        CollectiblesPhysicalDeliveryComingSoonSheet(onPartnerClick = onPartnerClick, onDismiss = onDismiss)
    }
}