package com.tangem.common.ui.cosign

import androidx.compose.runtime.Immutable
import com.tangem.core.ui.extensions.TextReference

/**
 * A compact cosign request row with a signature-progress avatar stack (Figma: "💠 Row").
 *
 * @param progress `null` for a request the members cancelled: the row turns red and shows an error mark instead
 */
@Immutable
data class CosignRequestRowUM(
    val title: TextReference,
    val progress: SignatureProgressUM?,
    val onClick: (() -> Unit)? = null,
)