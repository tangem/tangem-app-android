package com.tangem.features.earn.impl.info.ui.state

import androidx.compose.runtime.Immutable
import com.tangem.core.ui.ds2.button.TangemButtonUM
import com.tangem.core.ui.extensions.ImageReference
import com.tangem.core.ui.extensions.TextReference
import com.tangem.features.earn.api.ui.EarnRowUM
import com.tangem.features.earn.impl.picker.ui.state.EarnBenefitUM
import kotlinx.collections.immutable.ImmutableList

/**
 * @property strategyDescription when set, the page shows the Strategy section with [details] instead of [tabs]
 * @property lastUpdate when set, the balance is the last known one and the page says when it was read
 */
@Immutable
internal data class EarnInfoUM(
    val title: TextReference,
    val subtitle: TextReference,
    val balanceFiat: TextReference,
    val balanceCrypto: TextReference,
    val rewards: RewardsUM?,
    val tabs: ImmutableList<EarnInfoTab>,
    val myFunds: MyFundsUM,
    val benefits: ImmutableList<EarnBenefitUM>,
    val details: ImmutableList<EarnRowUM>,
    val secondary: ImmutableList<TangemButtonUM>,
    val primary: TangemButtonUM,
    val onClose: () -> Unit,
    val footerNotice: TextReference? = null,
    val strategyDescription: TextReference? = null,
    val lastUpdate: TextReference? = null,
    val earned: TextReference? = null,
) {

    /** @property onHowItWorksClick `null` when the product has no "How it works" explanation */
    @Immutable
    data class MyFundsUM(
        val provider: TextReference,
        val providerIcon: ImageReference,
        val description: TextReference?,
        val rows: ImmutableList<EarnRowUM>,
        val onHowItWorksClick: (() -> Unit)?,
    )

    @Immutable
    data class RewardsUM(
        val title: TextReference,
        val description: TextReference,
        val claim: TangemButtonUM,
    )
}

internal enum class EarnInfoTab { MyFunds, Benefits, Details }