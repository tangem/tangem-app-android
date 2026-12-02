package com.tangem.features.collectibles.impl.common.buyback

import com.arkivanov.decompose.router.slot.SlotNavigation
import com.arkivanov.decompose.router.slot.activate
import com.arkivanov.decompose.router.slot.dismiss
import com.tangem.common.ui.blockaid.BlockaidSheetUM
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.domain.collectibles.models.BuybackBlockaidVerdict
import com.tangem.features.collectibles.impl.common.analytics.CollectiblesAnalyticsEvent.BlockaidResultType
import com.tangem.features.collectibles.impl.common.analytics.CollectiblesAnalyticsEvent.BuybackBlockaidIssue
import javax.inject.Inject

/** Holds a malicious buyback while the user answers the Blockaid warning. The owning model calls [bind] in `init`. */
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

    fun handle(pending: PendingBuyback) {
        when (val verdict = pending.prepared.verdict) {
            is BuybackBlockaidVerdict.Malicious -> {
                pendingBuyback = pending
                buybackBlockaidNavigation.activate(Unit)
                analyticsEventHandler.send(BuybackBlockaidIssue(BlockaidResultType.Malicious, verdict.classification))
            }
            is BuybackBlockaidVerdict.Warning -> {
                analyticsEventHandler.send(BuybackBlockaidIssue(BlockaidResultType.Warning, verdict.classification))
                onContinue(pending)
            }
            BuybackBlockaidVerdict.Safe, BuybackBlockaidVerdict.Unchecked -> onContinue(pending)
        }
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