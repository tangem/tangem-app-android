package com.tangem.features.mcp.impl.pair.model

import org.junit.jupiter.api.Test
import io.mockk.coVerifyOrder
import arrow.core.left
import arrow.core.right
import com.tangem.domain.wallets.registration.WalletLinkError
import com.tangem.domain.wallets.registration.WalletDeviceLinkRepository
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.wallets.usecase.EnsureWalletLinkedUseCase.Result
import com.tangem.domain.wallets.usecase.EnsureWalletLinkedUseCase
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class McpWalletLinkGateTest {

    private val ensureWalletLinkedUseCase: EnsureWalletLinkedUseCase = mockk()
    private val walletDeviceLinkRepository: WalletDeviceLinkRepository = mockk(relaxed = true)
    private val wallet: UserWallet = mockk()

    private val gate = McpWalletLinkGate(walletDeviceLinkRepository, ensureWalletLinkedUseCase)

    @BeforeEach
    fun setup() {
        clearMocks(walletDeviceLinkRepository, ensureWalletLinkedUseCase)
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN link result WHEN ensureLinked THEN returns whether wallet may be authorized`(
        model: GateModel,
    ) = runTest {
        // Arrange
        coEvery { ensureWalletLinkedUseCase.requestIfNeeded(wallet) } returns model.result

        // Act
        val actual = gate.ensureLinked(wallet)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
        coVerify(exactly = 1) { ensureWalletLinkedUseCase.requestIfNeeded(wallet) }
    }

    @Test
    fun `GIVEN backend refused the wallet WHEN relink THEN link mark dropped before linking again`() = runTest {
        // Arrange
        coEvery { walletDeviceLinkRepository.forgetLink(wallet) } returns Unit.right()
        coEvery { ensureWalletLinkedUseCase.requestIfNeeded(wallet) } returns Result.Linked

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
        coEvery { walletDeviceLinkRepository.forgetLink(wallet) } returns
            WalletLinkError.Failed(stage = WalletLinkError.Failed.Stage.Forget, reason = "write failed").left()

        // Act
        val actual = gate.relink(wallet)

        // Assert
        assertThat(actual).isEqualTo(McpLinkResult.TryLater)
        coVerify(exactly = 0) { ensureWalletLinkedUseCase.requestIfNeeded(any()) }
    }

    private fun provideTestModels() = listOf(
        GateModel(Result.Linked, McpLinkResult.Linked),
        GateModel(Result.Dismissed, McpLinkResult.Dismissed),
        GateModel(Result.NotSupported, McpLinkResult.NotSupported),
        GateModel(Result.StatusUnknown, McpLinkResult.TryLater),
        GateModel(Result.Unavailable, McpLinkResult.TryLater),
    )

    data class GateModel(val result: Result, val expected: McpLinkResult)
}