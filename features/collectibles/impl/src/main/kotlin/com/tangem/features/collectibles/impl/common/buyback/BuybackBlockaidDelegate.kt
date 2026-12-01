package com.tangem.features.collectibles.impl.common.buyback

import com.arkivanov.decompose.router.slot.SlotNavigation
import com.arkivanov.decompose.router.slot.activate
import com.arkivanov.decompose.router.slot.dismiss
import com.tangem.common.ui.blockaid.BlockaidSheetUM
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.features.collectibles.impl.common.analytics.CollectiblesAnalyticsEvent
import javax.inject.Inject

/** Holds a flagged buyback while the user answers the Blockaid warning. The owning model calls [bind] in `init`. */
@ModelScoped
internal class BuybackBlockaidDelegate @Inject constructor(
    private val analyticsEventHandler: AnalyticsEventHandler,
) : BuybackBlockaidHost {

    override val buybackBlockaidNavigation = SlotNavigation<Unit>()
    override val buybackBlockaidSheetUM: BlockaidSheetUM = buybackBlockaidSheetUM(
        onCancel = ::onSheetCancel,
        onContinue = ::onSheetContinue,
    )

    private lateinit var onCancel: (PendingBuyback) -> Unit
    private lateinit var onContinue: (PendingBuyback) -> Unit
    private var pendingBuyback: PendingBuyback? = null

    fun bind(onCancel: (PendingBuyback) -> Unit, onContinue: (PendingBuyback) -> Unit) {
        this.onCancel = onCancel
        this.onContinue = onContinue
    }

    fun show(pending: PendingBuyback) {
        pendingBuyback = pending
        buybackBlockaidNavigation.activate(Unit)
        analyticsEventHandler.send(CollectiblesAnalyticsEvent.BuybackBlockaidWarning())
    }

    override fun restoreBuybackBlockaidSheet() {
        if (pendingBuyback != null) buybackBlockaidNavigation.activate(Unit)
    }

    private fun onSheetCancel() {
        val pending = takePending() ?: return
        onCancel(pending)
    }

    private fun onSheetContinue() {
        val pending = takePending() ?: return
        onContinue(pending)
    }

    private fun takePending(): PendingBuyback? {
        val pending = pendingBuyback ?: return null
        pendingBuyback = null
        buybackBlockaidNavigation.dismiss()
        return pending
    }
}