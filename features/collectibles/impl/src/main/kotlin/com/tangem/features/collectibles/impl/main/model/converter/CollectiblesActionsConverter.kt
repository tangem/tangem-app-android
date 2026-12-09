package com.tangem.features.collectibles.impl.main.model.converter

import com.tangem.core.ui.ds2.button.TangemButton
import com.tangem.core.ui.ds2.button.TangemButtonUM
import com.tangem.core.ui.ds2.image.TangemIconUM
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_arrow_down_24
import com.tangem.core.ui.res.generated.icons.ic_arrow_up_24
import com.tangem.domain.models.account.CollectiblesAccountStatusValue
import com.tangem.features.collectibles.impl.R
import com.tangem.utils.converter.Converter
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

internal class CollectiblesActionsConverter(
    private val onAddFundsClick: () -> Unit,
    private val onWithdrawalClick: () -> Unit,
) : Converter<CollectiblesAccountStatusValue, ImmutableList<TangemButtonUM>> {

    override fun convert(value: CollectiblesAccountStatusValue): ImmutableList<TangemButtonUM> {
        val isFresh = value.source.isActual()
        return persistentListOf(
            TangemButtonUM(
                text = TextReference.Res(R.string.common_add_funds),
                iconStart = TangemIconUM.Icon(imageVector = Icons.ic_arrow_down_24),
                variant = TangemButton.Variant.Material,
                size = TangemButton.Size.X14,
                isEnabled = isFresh && value.cryptoCurrencyStatus != null,
                onClick = onAddFundsClick,
            ),
            TangemButtonUM(
                text = TextReference.Res(R.string.common_withdrawal),
                iconStart = TangemIconUM.Icon(imageVector = Icons.ic_arrow_up_24),
                variant = TangemButton.Variant.Material,
                size = TangemButton.Size.X14,
                isEnabled = isFresh && value.balance?.usdcAmount?.signum() == 1,
                onClick = onWithdrawalClick,
            ),
        )
    }
}