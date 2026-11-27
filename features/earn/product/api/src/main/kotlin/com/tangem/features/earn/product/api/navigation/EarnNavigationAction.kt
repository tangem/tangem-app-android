package com.tangem.features.earn.product.api.navigation

import com.tangem.core.ui.extensions.TextReference
import com.tangem.features.earn.product.api.session.EarnAction

/** Routes the click of a row to a screen. It is never drawn as a button, so it has no label. */
sealed interface EarnNavigationAction : EarnAction {

    override val label: TextReference
        get() = TextReference.EMPTY

    data object OpenPosition : EarnNavigationAction {
        override val id: String = "open_position"
    }

    data object OpenPicker : EarnNavigationAction {
        override val id: String = "open_picker"
    }
}