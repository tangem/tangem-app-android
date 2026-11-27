package com.tangem.features.jointaccount.join.invitepreview.state.transformers

import com.tangem.core.ui.ds.image.DeviceIconUM
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.features.jointaccount.join.invitepreview.ui.state.JointAccountInvitePreviewUM
import com.tangem.utils.transformer.Transformer

internal class UpdateInvitePreviewWalletsTransformer(
    private val wallets: List<UserWallet>,
    private val selectedWallet: UserWallet?,
    private val selectedWalletIcon: DeviceIconUM?,
    private val onWalletRowClick: () -> Unit,
) : Transformer<JointAccountInvitePreviewUM> {

    override fun transform(prevState: JointAccountInvitePreviewUM): JointAccountInvitePreviewUM {
        if (prevState !is JointAccountInvitePreviewUM.Content) return prevState

        return prevState.copy(
            wallet = resolveWalletRow(
                wallets = wallets,
                selectedWallet = selectedWallet,
                selectedWalletIcon = selectedWalletIcon,
                onWalletRowClick = onWalletRowClick,
            ),
        )
    }
}

/** A single wallet leaves nothing to choose, so the row is not shown at all. */
internal fun resolveWalletRow(
    wallets: List<UserWallet>,
    selectedWallet: UserWallet?,
    selectedWalletIcon: DeviceIconUM?,
    onWalletRowClick: () -> Unit,
): JointAccountInvitePreviewUM.Content.WalletUM? {
    return if (wallets.size > 1 && selectedWallet != null && selectedWalletIcon != null) {
        JointAccountInvitePreviewUM.Content.WalletUM(
            name = selectedWallet.name,
            deviceIcon = selectedWalletIcon,
            onClick = onWalletRowClick,
        )
    } else {
        null
    }
}