package com.tangem.features.moneyaccount.details.addfunds.options

import androidx.compose.ui.graphics.vector.ImageVector
import com.tangem.core.ui.ds2.image.TangemIconUM
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_arrow_refresh_20
import com.tangem.core.ui.res.generated.icons.ic_government_20
import com.tangem.core.ui.res.generated.icons.ic_grid_20
import com.tangem.domain.models.tangempay.TangemPayProduct
import com.tangem.features.moneyaccount.details.impl.R
import com.tangem.utils.annotations.RemoveWithToggle
import com.tangem.utils.converter.Converter
import kotlinx.collections.immutable.toImmutableList

internal class MoneyAccountAddFundsOptionsUMConverter(
    private val depositAddress: String?,
    product: TangemPayProduct,
    private val onSwapClick: () -> Unit,
    private val onReceiveClick: (depositAddress: String) -> Unit,
    private val onBankTransferClick: () -> Unit,
) : Converter<MoneyAccountAddFundsOptionsUMConverter.Input, MoneyAccountAddFundsOptionsUM> {

    private val isEurAccount = product == TangemPayProduct.BANKING_ACCOUNT_EUR

    data class Input(
        @RemoveWithToggle(
            toggleName = "AND_19752_BANK_DETAILS_SCREEN_LOADING_ENABLED",
            description = "Drop the isLoading plumbing of bankTransferItem too",
        )
        val isBankTransferLoading: Boolean = false,
        val hasSpei: Boolean = false,
    )

    override fun convert(value: Input): MoneyAccountAddFundsOptionsUM = MoneyAccountAddFundsOptionsUM(
        items = listOfNotNull(
            swapItem(),
            receiveItem(),
            bankTransferItem(isLoading = value.isBankTransferLoading, hasSpei = value.hasSpei),
        ).toImmutableList(),
    )

    private fun swapItem(): MoneyAccountAddFundsOptionUM? {
        if (depositAddress == null) return null
        return MoneyAccountAddFundsOptionUM(
            icon = brandIcon(Icons.ic_arrow_refresh_20),
            title = resourceReference(R.string.tangempay_topup_swap_title),
            description = if (isEurAccount) {
                resourceReference(R.string.money_account_add_funds_eur_swap_description)
            } else {
                resourceReference(R.string.money_account_add_funds_swap_description)
            },
            onClick = onSwapClick,
        )
    }

    private fun receiveItem(): MoneyAccountAddFundsOptionUM? {
        val depositAddress = depositAddress ?: return null
        return MoneyAccountAddFundsOptionUM(
            icon = brandIcon(Icons.ic_grid_20),
            title = resourceReference(R.string.tangempay_topup_receive_title),
            description = if (isEurAccount) {
                resourceReference(R.string.money_account_add_funds_eur_receive_description)
            } else {
                resourceReference(R.string.money_account_add_funds_receive_description)
            },
            onClick = { onReceiveClick(depositAddress) },
        )
    }

    private fun bankTransferItem(isLoading: Boolean, hasSpei: Boolean) = MoneyAccountAddFundsOptionUM(
        icon = brandIcon(Icons.ic_government_20),
        title = resourceReference(R.string.tangempay_topup_bank_transfer_title),
        description = when {
            isEurAccount -> resourceReference(R.string.money_account_add_funds_eur_bank_description)
            hasSpei -> resourceReference(R.string.money_account_add_funds_bank_description)
            else -> resourceReference(R.string.tangempay_topup_bank_transfer_body)
        },
        onClick = if (isLoading) null else onBankTransferClick,
        isLoading = isLoading,
    )

    private fun brandIcon(imageVector: ImageVector) = TangemIconUM.Icon(
        imageVector = imageVector,
        tintReference = { TangemTheme.colors3.icon.brand },
    )
}