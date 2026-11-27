package com.tangem.features.addressbook.editcontact.ui.state

import androidx.compose.runtime.Immutable
import com.tangem.common.ui.account.AccountIconUM
import com.tangem.core.ui.ds2.button.TangemButtonUM
import com.tangem.core.ui.extensions.TextReference
import com.tangem.domain.models.account.CryptoPortfolioIcon
import kotlinx.collections.immutable.ImmutableList

@Immutable
internal data class EditContactUM(
    val title: TextReference,
    val name: String,
    val namePlaceholder: TextReference,
    val nameError: TextReference?,
    val portfolioIcon: AccountIconUM.CryptoPortfolio,
    val colors: Colors,
    val addresses: ImmutableList<ValidatedAddress>,
    val walletBlock: WalletBlockUM,
    val isAddAddressEnabled: Boolean,
    val saveButton: TangemButtonUM,
    val onNameChange: (String) -> Unit,
    val onCloseClick: () -> Unit,
    val onAddAddressClick: () -> Unit,
    val onAddressClick: (ValidatedAddress) -> Unit,
    val onDeleteClick: (() -> Unit)?,
) {

    data class Colors(
        val selected: CryptoPortfolioIcon.Color,
        val list: ImmutableList<CryptoPortfolioIcon.Color>,
        val onColorSelect: (CryptoPortfolioIcon.Color) -> Unit,
    )

    data class WalletBlockUM(
        val walletName: String,
        val isChangeable: Boolean,
        val onClick: () -> Unit,
    )
}