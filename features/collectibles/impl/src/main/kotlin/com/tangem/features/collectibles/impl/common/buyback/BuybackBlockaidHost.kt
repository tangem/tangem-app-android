package com.tangem.features.collectibles.impl.common.buyback

import com.arkivanov.decompose.router.slot.SlotNavigation
import com.tangem.common.ui.blockaid.BlockaidSheetUM

/** What a screen's component needs to host the Blockaid warning shown before a flagged buyback is signed. */
internal interface BuybackBlockaidHost {

    val buybackBlockaidNavigation: SlotNavigation<Unit>

    val buybackBlockaidSheetUM: BlockaidSheetUM

    /** The slot is not saved, so a recreated component asks for the sheet the user has not answered yet. */
    fun restoreBuybackBlockaidSheet()
}