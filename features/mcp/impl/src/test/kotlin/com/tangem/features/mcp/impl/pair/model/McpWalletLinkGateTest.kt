package com.tangem.features.mcp.impl.pair.model

import org.junit.jupiter.api.Test
import io.mockk.coVerifyOrder
import arrow.core.left
import arrow.core.right
import com.tangem.domain.wallets.registration.WalletLinkError
import com.tangem.domain.wallets.registration.WalletDeviceLinkRepository
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.wallets.usecase.EnsureWalletLinkedUseCase.Outcome
import com.tangem.domain.wallets.usecase.EnsureWalletLinkedUseCase
import com.tangem.features.mcp.api.McpFeatureToggles
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class McpWalletLinkGateTest {

    private val mcpFeatureToggles: McpFeatureToggles = mockk()
    private val ensureWalletLinkedUseCase: EnsureWalletLinkedUseCase = mockk()
    private val walletDeviceLinkRepository: WalletDeviceLinkRepository = mockk(relaxed = true)
    private val wallet: UserWallet = mockk()

    private val gate = McpWalletLinkGate(mcpFeatureToggles, walletDeviceLinkRepository, ensureWalletLinkedUseCase)

    @BeforeEach
    fun setup() {
        clearMocks(mcpFeatureToggles, walletDeviceLinkRepository, ensureWalletLinkedUseCase)
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN toggle and link result WHEN ensureLinked THEN returns whether wallet may be authorized`(
        model: GateModel,
    ) = runTest {
        // Arrange
        every { mcpFeatureToggles.isWalletLinkingEnabled } returns model.isEnabled
        coEvery { ensureWalletLinkedUseCase.requestIfNeeded(wallet) } returns model.outcome

        // Act
        val actual = gate.ensureLinked(wallet)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
        coVerify(exactly = if (model.isEnabled) 1 else 0) { ensureWalletLinkedUseCase.requestIfNeeded(wallet) }
    }

    @Test
    fun `GIVEN backend refused the wallet WHEN relink THEN link mark dropped before linking again`() = runTest {
        // Arrange
        every { mcpFeatureToggles.isWalletLinkingEnabled } returns true
        coEvery { walletDeviceLinkRepository.forgetLink(wallet) } returns Unit.right()
        coEvery { ensureWalletLinkedUseCase.requestIfNeeded(wallet) } returns Outcome.Linked

        // Act
        val actual = gate.relink(wallet)

        // Assert
        assertThat(actual).isEqualTo(McpLinkResult.Linked)
        coVerifyOrder {
            walletDeviceLinkRepository.forgetLink(wallet)
            ensureWalletLinkedUseCase.requestIfNeeded(wallet)
        }
    }

    @Test
    fun `GIVEN link mark can not be dropped WHEN relink THEN returns TryLater without linking again`() = runTest {
        // Arrange
        every { mcpFeatureToggles.isWalletLinkingEnabled } returns true
        coEvery { walletDeviceLinkRepository.forgetLink(wallet) } returns
            WalletLinkError.Failed(stage = WalletLinkError.Failed.Stage.Forget, reason = "write failed").left()

        // Act
        val actual = gate.relink(wallet)

        // Assert
        assertThat(actual).isEqualTo(McpLinkResult.TryLater)
        coVerify(exactly = 0) { ensureWalletLinkedUseCase.requestIfNeeded(any()) }
    }

    private fun provideTestModels() = listOf(
        GateModel(false, Outcome.Dismissed, McpLinkResult.Linked),
        GateModel(true, Outcome.Linked, McpLinkResult.Linked),
        GateModel(true, Outcome.Dismissed, McpLinkResult.Dismissed),
        GateModel(true, Outcome.NotSupported, McpLinkResult.NotSupported),
        GateModel(true, Outcome.StatusUnknown, McpLinkResult.TryLater),
        GateModel(true, Outcome.Unavailable, McpLinkResult.TryLater),
    )

    data class GateModel(val isEnabled: Boolean, val outcome: Outcome, val expected: McpLinkResult)
}