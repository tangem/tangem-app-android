package com.tangem.features.collectibles.impl.common.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.tangem.core.ui.ds2.button.HoldToConfirm
import com.tangem.core.ui.ds2.button.TangemButton
import com.tangem.core.ui.ds2.image.TangemIconUM
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_logo_tangem_24

/**
 * Primary action that the wallet owner signs: a tap with the Tangem logo for a card wallet, a hold for a hot
 * wallet — it has no card to tap, and the hold guards against signing by an accidental tap.
 */
@Suppress("LongParameterList")
@Composable
internal fun CollectiblesSignButton(
    isHotWallet: Boolean,
    text: TextReference,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isLoading: Boolean = false,
    isEnabled: Boolean = true,
    contentDescription: String? = null,
) {
    if (isHotWallet) {
        TangemButton.HoldToConfirm(
            modifier = modifier,
            variant = TangemButton.HoldVariant.Primary,
            size = TangemButton.Size.X12,
            isLoading = isLoading,
            isEnabled = isEnabled,
            text = text,
            contentDescription = contentDescription,
            onConfirm = onClick,
        )
    } else {
        TangemButton(
            modifier = modifier,
            variant = TangemButton.Variant.Primary,
            size = TangemButton.Size.X12,
            isLoading = isLoading,
            isEnabled = isEnabled,
            iconEnd = TangemIconUM.Icon(imageVector = Icons.ic_logo_tangem_24).takeIf { isEnabled },
            text = text,
            contentDescription = contentDescription,
            onClick = onClick,
        )
    }
}