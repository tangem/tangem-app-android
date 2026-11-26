package com.tangem.features.tokenreceive.helper

import com.tangem.core.ui.extensions.TextReference
import kotlinx.collections.immutable.ImmutableList

internal data class ReceiveHelperInstruction(
    val intro: TextReference?,
    val steps: ImmutableList<ReceiveHelperStep>,
    val tip: TextReference?,
)

internal sealed interface ReceiveHelperStep {

    val title: TextReference

    data class CopyAddress(override val title: TextReference) : ReceiveHelperStep

    data class Text(override val title: TextReference, val description: TextReference) : ReceiveHelperStep
}