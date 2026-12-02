package com.tangem.features.walletconnect.connections.model.transformers

import com.tangem.domain.account.models.AccountList
import com.tangem.domain.mcp.models.McpSession
import com.tangem.domain.mcp.repository.McpSessionsLce
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.isLocked
import com.tangem.domain.models.wallet.isMultiCurrency
import com.tangem.domain.walletconnect.model.WcSession
import com.tangem.features.walletconnect.connections.entity.*
import com.tangem.utils.transformer.Transformer
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toPersistentList

/**
 * Lays the connections out per wallet, which is what the tab row is built from.
 *
 * Every unlocked multi-currency wallet gets a tab, whether or not it has connections: a wallet without any shows
 * the empty state inside its tab, and while the agents are still loading its tab shows the loading state. A locked
 * wallet has no tab — its sessions are not readable, so there would be nothing behind it. Neither has a
 * single-currency wallet: WalletConnect pairing works only with multi-currency ones. With no such wallet at all
 * the screen is [WcConnections.Empty].
 */
@Suppress("LongParameterList")
internal class WcConnectionsTransformer(
    private val wallets: List<UserWallet>,
    private val sessionsMap: Map<UserWallet, List<WcSession>>,
    private val accountLists: List<AccountList>,
    private val mcpSessions: McpSessionsLce,
    private val isAgentsReloading: Boolean,
    private val isAccountMode: Boolean,
    private val selectedWalletId: String?,
    private val onWalletSelect: (String) -> Unit,
    private val onAgentsReloadClick: () -> Unit,
    private val openAppInfoModal: (WcSession) -> Unit,
    private val openMcpSessionModal: (McpSession, String) -> Unit,
) : Transformer<WcConnectionsState> {

    override fun transform(prevState: WcConnectionsState): WcConnectionsState {
        val walletConnections = wallets
            .filter { !it.isLocked && it.isMultiCurrency }
            .map(::createWallet)
            .toPersistentList()

        val connections = if (walletConnections.isEmpty()) {
            WcConnections.Empty
        } else {
            createContent(walletConnections)
        }

        return prevState.copy(connections = connections)
    }

    private fun createContent(walletsWithConnections: ImmutableList<WcWalletConnectionsUM>) = WcConnections.Content(
        wallets = walletsWithConnections,
        // The selected wallet may have just been locked and left the row.
        selectedWalletId = walletsWithConnections
            .firstOrNull { it.userWalletId == selectedWalletId }
            ?.userWalletId
            ?: walletsWithConnections.first().userWalletId,
        onWalletSelect = onWalletSelect,
    )

    private fun createWallet(wallet: UserWallet) = WcWalletConnectionsUM(
        userWalletId = wallet.walletId.stringValue,
        walletName = wallet.name,
        agents = convertAgents(wallet),
        dAppGroups = convertDAppGroups(wallet),
    )

    private fun convertAgents(wallet: UserWallet) = WcAgentsConverter.convert(
        value = WcAgentsConverter.Input(
            wallet = wallet,
            sessions = mcpSessions,
            isReloading = isAgentsReloading,
            onReloadClick = onAgentsReloadClick,
            onAgentClick = openMcpSessionModal,
        ),
    )

    private fun convertDAppGroups(wallet: UserWallet) = WcDAppGroupsConverter.convert(
        value = WcDAppGroupsConverter.Input(
            wallet = wallet,
            sessions = sessionsMap[wallet].orEmpty(),
            accountList = accountLists.firstOrNull { it.userWalletId == wallet.walletId },
            isAccountMode = isAccountMode,
            onAppClick = openAppInfoModal,
        ),
    )
}