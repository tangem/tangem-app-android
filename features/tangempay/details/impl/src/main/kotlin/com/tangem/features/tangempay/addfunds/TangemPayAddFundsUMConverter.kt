package com.tangem.features.tangempay.addfunds

import com.tangem.core.ui.ds2.image.TangemIconUM
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_card_20
import com.tangem.core.ui.res.generated.icons.ic_clock_20
import com.tangem.core.ui.res.generated.icons.ic_government_20
import com.tangem.core.ui.res.generated.icons.ic_logo_tangem_20
import com.tangem.domain.models.account.VirtualAccountOnramp
import com.tangem.domain.tangempay.model.TangemPayTopUpData
import com.tangem.features.tangempay.details.impl.R
import com.tangem.utils.annotations.RemoveWithToggle
import com.tangem.utils.converter.Converter
import kotlinx.collections.immutable.toPersistentList

internal class TangemPayAddFundsUMConverter(
    private val listener: AddFundsListener,
    private val onBankTransferClick: () -> Unit,
    private val virtualAccountOnramp: VirtualAccountOnramp?,
) : Converter<TangemPayAddFundsUMConverter.Input, TangemPayAddFundsUM> {

    data class Input(
        val data: TangemPayTopUpData,
        @RemoveWithToggle(toggleName = "AND_19752_BANK_DETAILS_SCREEN_LOADING_ENABLED")
        val isBankTransferLoading: Boolean = false,
    )

    override fun convert(value: Input): TangemPayAddFundsUM {
        val swap = TangemPayAddFundsItemUM(
            icon = TangemIconUM.Icon(
                imageVector = Icons.ic_logo_tangem_20,
                tintReference = {
                    TangemTheme.colors3.icon.brand
                },
            ),
            title = resourceReference(R.string.tangempay_topup_swap_title),
            description = resourceReference(R.string.tangempay_topup_swap_body),
            onClick = { listener.onClickSwap(value.data) },
        )
        val receive = TangemPayAddFundsItemUM(
            icon = TangemIconUM.Icon(
                imageVector = Icons.ic_card_20,
                tintReference = {
                    TangemTheme.colors3.icon.brand
                },
            ),
            title = resourceReference(R.string.tangempay_topup_receive_title),
            description = resourceReference(R.string.tangempay_topup_receive_body_multichain),
            onClick = { listener.onClickReceive(value.data) },
        )
        val bankTransfer = bankTransferItem(isLoading = value.isBankTransferLoading)
        return TangemPayAddFundsUM(
            items = listOfNotNull(swap, receive, bankTransfer).toPersistentList(),
            dismiss = listener::onDismissAddFunds,
            errorMessage = null,
        )
    }

    private fun bankTransferItem(isLoading: Boolean): TangemPayAddFundsItemUM? {
        val onramp = virtualAccountOnramp ?: return null
        return when (onramp) {
            VirtualAccountOnramp.Processing -> pendingBankTransferItem()
            VirtualAccountOnramp.Eligible,
            VirtualAccountOnramp.Failed,
            is VirtualAccountOnramp.Available,
            -> clickableBankTransferItem(isLoading = isLoading)
        }
    }

    private fun clickableBankTransferItem(isLoading: Boolean) = TangemPayAddFundsItemUM(
        icon = TangemIconUM.Icon(
            imageVector = Icons.ic_government_20,
            tintReference = { TangemTheme.colors3.icon.brand },
        ),
        title = resourceReference(R.string.tangempay_topup_bank_transfer_title),
        description = resourceReference(R.string.tangempay_topup_bank_transfer_body),
        onClick = if (isLoading) null else onBankTransferClick,
        isLoading = isLoading,
    )

    private fun pendingBankTransferItem() = TangemPayAddFundsItemUM(
        icon = TangemIconUM.Icon(
            imageVector = Icons.ic_clock_20,
            tintReference = { TangemTheme.colors3.icon.status.warning },
        ),
        title = resourceReference(R.string.tangempay_topup_bank_transfer_title),
        description = resourceReference(R.string.tangempay_topup_bank_transfer_pending_body),
        onClick = null,
        accent = TangemPayAddFundsItemUM.Accent.Warning,
    )
}