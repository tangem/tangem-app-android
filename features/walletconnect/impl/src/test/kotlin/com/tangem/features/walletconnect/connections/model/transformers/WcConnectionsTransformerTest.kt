package com.tangem.features.walletconnect.connections.model.transformers

import androidx.compose.ui.graphics.Color
import com.google.common.truth.Truth.assertThat
import com.tangem.core.ui.components.appbar.models.TopAppBarButtonUM
import com.tangem.core.ui.components.dropdownmenu.TangemDropdownMenuItem
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.themedColor
import com.tangem.domain.core.lce.Lce
import com.tangem.domain.mcp.repository.McpSessionsLce
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.features.walletconnect.connections.entity.WcAgentsUM
import com.tangem.features.walletconnect.connections.entity.WcConnections
import com.tangem.features.walletconnect.connections.entity.WcConnectionsState
import com.tangem.features.walletconnect.connections.entity.WcConnectionsTopAppBarConfig
import io.mockk.every
import io.mockk.mockk
import kotlinx.collections.immutable.persistentListOf
import org.junit.jupiter.api.Test

internal class WcConnectionsTransformerTest {

    private val initialState = WcConnectionsState(
        topAppBarConfig = WcConnectionsTopAppBarConfig(
            startButtonUM = TopAppBarButtonUM.Back(onBackClicked = {}),
            disconnectAllItem = TangemDropdownMenuItem(
                title = stringReference(""),
                textColor = themedColor { Color.Unspecified },
                onClick = {},
            ),
        ),
        connections = WcConnections.Loading,
        onNewConnectionClick = {},
    )

    @Test
    fun `GIVEN wallet without connections WHEN transform THEN wallet still has a tab with empty state`() {
        // Arrange
        val wallet = wallet(id = "01", name = "Main")

        // Act
        val actual = transform(wallets = listOf(wallet), mcpSessions = Lce.Content(emptyList()))

        // Assert
        val content = actual.connections as WcConnections.Content
        assertThat(content.wallets.map { it.userWalletId }).containsExactly("01")
        assertThat(content.selectedWallet.isEmpty).isTrue()
    }

    @Test
    fun `GIVEN locked and unlocked wallets WHEN transform THEN only unlocked wallets have tabs`() {
        // Arrange
        val unlocked = wallet(id = "01", name = "Main")
        val locked = wallet(id = "02", name = "Locked", isLocked = true)
        val secondUnlocked = wallet(id = "03", name = "Second")

        // Act
        val actual = transform(
            wallets = listOf(unlocked, locked, secondUnlocked),
            mcpSessions = Lce.Content(emptyList()),
        )

        // Assert
        val content = actual.connections as WcConnections.Content
        assertThat(content.wallets.map { it.userWalletId }).containsExactly("01", "03").inOrder()
    }

    @Test
    fun `GIVEN all wallets locked WHEN transform THEN connections are empty`() {
        // Arrange
        val wallets = listOf(wallet(id = "01", isLocked = true), wallet(id = "02", isLocked = true))

        // Act
        val actual = transform(wallets = wallets, mcpSessions = Lce.Content(emptyList()))

        // Assert
        assertThat(actual.connections).isEqualTo(WcConnections.Empty)
    }

    @Test
    fun `GIVEN agents still loading WHEN transform THEN wallet tab shows loading and is not empty`() {
        // Arrange
        val wallet = wallet(id = "01")

        // Act
        val actual = transform(wallets = listOf(wallet), mcpSessions = Lce.Loading(partialContent = null))

        // Assert
        val selected = (actual.connections as WcConnections.Content).selectedWallet
        assertThat(selected.agents).isEqualTo(WcAgentsUM.Loading)
        assertThat(selected.isEmpty).isFalse()
    }

    @Test
    fun `GIVEN agents failed to load WHEN transform THEN every wallet tab shows the error and is not empty`() {
        // Arrange
        val wallets = listOf(wallet(id = "01"), wallet(id = "02"))

        // Act
        val actual = transform(wallets = wallets, mcpSessions = Lce.Error(IllegalStateException("boom")))

        // Assert
        val content = actual.connections as WcConnections.Content
        assertThat(content.wallets.map { it.agents::class.java }).containsExactly(
            WcAgentsUM.Error::class.java,
            WcAgentsUM.Error::class.java,
        )
        assertThat(content.wallets.none { it.isEmpty }).isTrue()
    }

    @Test
    fun `GIVEN selected wallet no longer listed WHEN transform THEN first wallet is selected`() {
        // Arrange
        val wallets = listOf(wallet(id = "01"), wallet(id = "02"))

        // Act
        val actual = transform(
            wallets = wallets,
            mcpSessions = Lce.Content(emptyList()),
            selectedWalletId = "missing",
        )

        // Assert
        assertThat((actual.connections as WcConnections.Content).selectedWalletId).isEqualTo("01")
    }

    @Test
    fun `GIVEN single-currency wallet WHEN transform THEN it has no tab`() {
        // Arrange
        val multiCurrency = wallet(id = "01")
        val singleCurrency = coldWallet(id = "02", isMultiCurrency = false)

        // Act
        val actual = transform(wallets = listOf(multiCurrency, singleCurrency), mcpSessions = Lce.Content(emptyList()))

        // Assert
        val content = actual.connections as WcConnections.Content
        assertThat(content.wallets.map { it.userWalletId }).containsExactly("01")
    }

    private fun transform(
        wallets: List<UserWallet>,
        mcpSessions: McpSessionsLce,
        selectedWalletId: String? = null,
    ): WcConnectionsState = WcConnectionsTransformer(
        wallets = wallets,
        sessionsMap = emptyMap(),
        accountLists = emptyList(),
        mcpSessions = mcpSessions,
        isAgentsReloading = false,
        isAccountMode = false,
        selectedWalletId = selectedWalletId,
        onWalletSelect = {},
        onAgentsReloadClick = {},
        openAppInfoModal = {},
        openMcpSessionModal = { _, _ -> },
    ).transform(initialState)

    private fun wallet(id: String, name: String = "Wallet $id", isLocked: Boolean = false): UserWallet {
        val hot: UserWallet.Hot = mockk()
        every { hot.walletId } returns UserWalletId(id)
        every { hot.name } returns name
        every { hot.isLocked } returns isLocked
        return hot
    }

    private fun coldWallet(id: String, isMultiCurrency: Boolean): UserWallet {
        val cold: UserWallet.Cold = mockk()
        every { cold.walletId } returns UserWalletId(id)
        every { cold.name } returns "Wallet $id"
        every { cold.isLocked } returns false
        every { cold.isMultiCurrency } returns isMultiCurrency
        return cold
    }
}