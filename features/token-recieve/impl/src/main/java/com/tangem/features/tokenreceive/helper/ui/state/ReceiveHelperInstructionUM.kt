package com.tangem.features.tokenreceive.helper.ui.state

import com.tangem.core.ui.extensions.TextReference
import com.tangem.features.tokenreceive.helper.ReceiveHelperStep
import kotlinx.collections.immutable.ImmutableList

internal data class ReceiveHelperInstructionUM(
    val intro: TextReference?,
    val steps: ImmutableList<ReceiveHelperStep>,
    val tip: TextReference?,
    val address: String,
    val onCopyAddressClick: () -> Unit,
    val onNeedHelpClick: () -> Unit,
)