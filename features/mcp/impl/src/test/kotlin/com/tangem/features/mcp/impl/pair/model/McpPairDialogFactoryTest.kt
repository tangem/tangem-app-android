package com.tangem.features.mcp.impl.pair.model

import com.google.common.truth.Truth.assertThat
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.message.DialogMessage
import com.tangem.features.mcp.impl.R
import com.tangem.utils.annotations.RemoveWithToggle
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

internal class McpPairDialogFactoryTest {

    @Test
    fun `GIVEN retry later dialog WHEN created THEN has generic title and message`() {
        // Act
        val dialog = McpPairDialogFactory.retryLater()

        // Assert
        assertThat(dialog.titleId()).isEqualTo(R.string.common_something_went_wrong)
        assertThat(dialog.messageId()).isEqualTo(R.string.common_try_again_later)
    }

    @Test
    fun `GIVEN no compatible wallet dialog WHEN created THEN has its own title and message`() {
        // Act
        val dialog = McpPairDialogFactory.noCompatibleWallet()

        // Assert
        assertThat(dialog.titleId()).isEqualTo(R.string.mcp_connection_request_no_compatible_wallet_title)
        assertThat(dialog.messageId()).isEqualTo(R.string.mcp_connection_request_no_compatible_wallet_description)
    }

    @RemoveWithToggle("AND_19455_MCP_WALLET_LINKING_ENABLED")
    @Nested
    inner class WalletNeedsSync {

        @Test
        fun `GIVEN wallet needs sync dialog WHEN created THEN has its own text and got it action`() {
            // Act
            val dialog = McpPairDialogFactory.walletNeedsSync()

            // Assert
            assertThat(dialog.titleId()).isEqualTo(R.string.mcp_connection_request_wallet_needs_sync_title)
            assertThat(dialog.messageId()).isEqualTo(R.string.mcp_connection_request_wallet_needs_sync_description)
            assertThat((dialog.firstAction.title as? TextReference.Res)?.id).isEqualTo(R.string.common_got_it)
        }
    }

    private fun DialogMessage.titleId() = (title as? TextReference.Res)?.id

    private fun DialogMessage.messageId() = (message as? TextReference.Res)?.id
}