package com.tangem.features.earn.vault.impl.session

import com.tangem.core.ui.extensions.TextReference
import com.tangem.features.earn.product.api.session.EarnActionInput
import com.tangem.features.earn.product.api.session.EarnFlowAction
import com.tangem.features.earn.vault.impl.product.VaultUnwrapTexts

internal object VaultUnwrap : EarnFlowAction {

    override val id: String = "vault_unwrap"

    override val label: TextReference = VaultUnwrapTexts.button

    override val input: EarnActionInput = EarnActionInput.None

    override val isGaslessAllowed: Boolean = false

    override fun title(productTitle: TextReference): TextReference = VaultUnwrapTexts.title(WRAPPED_SYMBOL)

    override fun confirmTitle(productTitle: TextReference): TextReference = title(productTitle)
}