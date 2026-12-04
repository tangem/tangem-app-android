package com.tangem.features.earn.impl.picker.ui.state

import androidx.compose.runtime.Immutable
import com.tangem.core.ui.ds2.badge.TangemBadgeUM
import com.tangem.core.ui.ds2.button.TangemButtonUM
import com.tangem.core.ui.ds2.image.TangemIconUM
import com.tangem.core.ui.extensions.TextReference
import com.tangem.features.earn.api.ui.EarnRowUM
import com.tangem.features.earn.impl.ui.EarnIncentiveUM
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

/**
 * @property barTitle the selected product, the screen title while nothing is loaded
 * @property isCardsLayout product cards with risk and withdrawals badges instead of the compact cards
 */
@Immutable
internal data class EarnPickerUM(
    val title: TextReference,
    val subtitle: TextReference,
    val barTitle: TextReference,
    val products: ImmutableList<EarnProductCardUM>,
    val content: ContentUM,
    val cta: TangemButtonUM,
    val onClose: () -> Unit,
    val isCardsLayout: Boolean = false,
) {

    @Immutable
    sealed interface ContentUM {

        data object Loading : ContentUM

        data class Unavailable(val onRetryClick: () -> Unit) : ContentUM

        /**
         * @property description shown under the product cards; `null` when [detailsDescription] takes it
         * @property detailsDescription the first line of More details
         */
        data class Ready(
            val description: TextReference?,
            val incentive: EarnIncentiveUM?,
            val sections: ImmutableList<EarnPickerTab>,
            val benefits: ImmutableList<EarnBenefitUM>,
            val details: ImmutableList<EarnRowUM>,
            val onTabClick: (EarnPickerTab) -> Unit,
            val detailsDescription: TextReference? = null,
        ) : ContentUM
    }
}

@Immutable
internal data class EarnProductCardUM(
    val id: String,
    val title: TextReference,
    val rate: TextReference,
    val isSelected: Boolean,
    val onClick: () -> Unit,
    val badges: ImmutableList<TangemBadgeUM> = persistentListOf(),
    val isIncentivised: Boolean = false,
)

@Immutable
internal data class EarnBenefitUM(
    val icon: TangemIconUM.Icon?,
    val title: TextReference,
    val description: TextReference,
)

internal enum class EarnPickerTab { Calculator, Benefits, Details }