package com.tangem.feature.walletsettings.entity

import androidx.compose.runtime.Immutable
import com.tangem.common.ui.userwallet.state.UserWalletItemUM
import com.tangem.common.ui.userwallet.state.UserWalletItemUM.ImageState
import com.tangem.core.ui.components.block.model.BlockUM
import com.tangem.core.ui.extensions.TextReference
import kotlinx.collections.immutable.ImmutableList

@Immutable
internal sealed class WalletSettingsItemUM {

    abstract val id: String

    data class WithItems(
        override val id: String,
        val description: TextReference?,
        val blocks: ImmutableList<BlockUM>,
    ) : WalletSettingsItemUM()

    data class WithSwitch(
        override val id: String,
        val title: TextReference,
        val isChecked: Boolean,
        val onCheckedChange: (Boolean) -> Unit,
    ) : WalletSettingsItemUM()

    data class CardBlock(
        override val id: String,
        val title: TextReference,
        val text: TextReference,
        val isEnabled: Boolean,
        val imageState: ImageState,
        val additionalBlock: BlockUM? = null,
        val onClick: () -> Unit,
    ) : WalletSettingsItemUM()

    data class DescriptionWithMore(
        override val id: String,
        val text: TextReference,
        val more: TextReference,
        val onClick: () -> Unit,
    ) : WalletSettingsItemUM()

    data class NotificationPermission(
        override val id: String,
        val title: TextReference,
        val description: TextReference,
    ) : WalletSettingsItemUM()

    data class ExportHistory(
        override val id: String,
        val state: State,
    ) : WalletSettingsItemUM() {

        @Immutable
        sealed interface State {

            val description: TextReference

            data class Available(
                val title: TextReference,
                override val description: TextReference,
                val onClick: () -> Unit,
            ) : State

            data class Unavailable(
                val title: TextReference,
                override val description: TextReference,
            ) : State

            data class InProgress(
                val title: TextReference,
                override val description: TextReference,
            ) : State

            data class Failed(
                val title: TextReference,
                val subtitle: TextReference,
                override val description: TextReference,
                val onRetryClick: () -> Unit,
            ) : State

            data class Exported(
                val label: TextReference,
                val fileName: String,
                override val description: TextReference,
                val exportAgain: TextReference,
                val onShareClick: () -> Unit,
                val onExportAgainClick: () -> Unit,
            ) : State
        }
    }
}

@Immutable
internal sealed class WalletSettingsAccountsUM : WalletSettingsItemUM() {

    data class Header(
        override val id: String,
        val text: TextReference,
    ) : WalletSettingsAccountsUM()

    data class Account(
        val state: UserWalletItemUM,
    ) : WalletSettingsAccountsUM() {
        override val id: String = state.id
    }

    data class JointAccount(
        val state: UserWalletItemUM,
    ) : WalletSettingsAccountsUM() {
        override val id: String = state.id
    }

    data class CollectiblesAccount(
        val state: UserWalletItemUM,
    ) : WalletSettingsAccountsUM() {
        override val id: String = state.id
    }

    data class Footer(
        override val id: String,
        val addAccount: AddAccountUM,
        val archivedAccounts: BlockUM?,
        val shouldShowDescription: Boolean,
        val description: TextReference,
    ) : WalletSettingsAccountsUM() {

        data class AddAccountUM(
            val title: TextReference,
            val isAddAccountEnabled: Boolean,
            val onAddAccountClick: () -> Unit,
        )
    }
}