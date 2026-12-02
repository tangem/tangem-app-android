package com.tangem.features.earn.product.api.product

import com.tangem.core.ui.extensions.TextReference
import com.tangem.features.earn.api.overview.EarnProductRate
import com.tangem.features.earn.product.api.session.EarnAction

sealed interface EarnProductState {

    data object Loading : EarnProductState

    /** No data at all: the chip is disabled, the screen offers Retry. */
    data object Unavailable : EarnProductState

    /**
     * @property rate `null`: not published yet, shown as N/A
     * @property howItWorks the sheet of this offer; `null` takes the one of the product
     * @property title the name of this offer; `null` takes the title of the product
     * @property subtitle the Info screen subtitle; `null` keeps the host's default
     * @property footerNotice a note above the Info screen buttons
     */
    data class Ready(
        val rate: EarnProductRate?,
        val description: TextReference,
        val projection: EarnProjection?,
        val benefits: List<EarnTextBlock>,
        val details: List<EarnRow>,
        val limits: EarnLimits,
        val apyPeriods: List<EarnPeriod>,
        val primary: EarnActionItem,
        val secondary: List<EarnActionItem> = emptyList(),
        val freshness: EarnFreshness?,
        val position: EarnPositionState,
        val incentiveRate: EarnProductRate? = null,
        val howItWorks: EarnHowItWorks? = null,
        val title: TextReference? = null,
        val subtitle: TextReference? = null,
        val footerNotice: TextReference? = null,
        val infoLayout: EarnInfoLayout = EarnInfoLayout.Sections,
    ) : EarnProductState
}

enum class EarnInfoLayout {

    /** Section chips over My funds, Benefits and Details */
    Sections,

    /** One section with the strategy description and the details, without chips and My funds */
    Strategy,
}

/**
 * A button of the state: the action, why it cannot be done now, and the button caption.
 *
 * @property block `null`: the action is available; otherwise the button is dimmed and a click shows `block.reason`
 * @property label the caption of the button, equal to the action label by default; the action itself goes to the route
 */
data class EarnActionItem(
    val action: EarnAction,
    val block: EarnBlock? = null,
    val label: TextReference = action.label,
)