package com.tangem.features.collectibles.impl.common.buyback

import com.tangem.common.ui.blockaid.BlockaidSheetUM
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.resourceReference

internal fun buybackBlockaidSheetUM(onCancel: () -> Unit, onContinue: () -> Unit): BlockaidSheetUM = BlockaidSheetUM(
    title = resourceReference(R.string.collectibles_buyback_warning_title),
    body = resourceReference(R.string.collectibles_buyback_warning_description),
    secondaryButton = BlockaidSheetUM.ButtonUM(text = resourceReference(R.string.common_cancel), onClick = onCancel),
    primaryButton = BlockaidSheetUM.ButtonUM(
        text = resourceReference(R.string.collectibles_buyback_warning_continue_button),
        onClick = onContinue,
    ),
    onClose = onCancel,
    tone = BlockaidSheetUM.Tone.WARNING,
)