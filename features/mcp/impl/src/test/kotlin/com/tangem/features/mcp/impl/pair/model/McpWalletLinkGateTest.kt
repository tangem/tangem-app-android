package com.tangem.features.mcp.impl.pair.model

import org.junit.jupiter.api.Test
import io.mockk.coVerifyOrder
import com.tangem.domain.wallets.registration.WalletDeviceLinkRepository
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.wallets.registration.WalletLinkRequester.Result
import com.tangem.domain.wallets.repository.WalletsRepository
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
    private val walletsRepository: WalletsRepository = mockk()
    private val walletDeviceLinkRepository: WalletDeviceLinkRepository = mockk(relaxed = true)
    private val walletId = UserWalletId("aabbcc")
    private val wallet: UserWallet = mockk()

    private val gate = McpWalletLinkGate(mcpFeatureToggles, walletsRepository, walletDeviceLinkRepository, ensureWalletLinkedUseCase)

    @BeforeEach
    fun setup() {
        clearMocks(mcpFeatureToggles, walletsRepository, walletDeviceLinkRepository, ensureWalletLinkedUseCase)
        every { wallet.walletId } returns walletId
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN toggle and link result WHEN ensureLinked THEN returns whether wallet may be authorized`(
        model: GateModel,
    ) = runTest {
        // Arrange
        every { mcpFeatureToggles.isWalletLinkingEnabled } returns model.isEnabled
        coEvery { ensureWalletLinkedUseCase.requestIfNeeded(wallet) } returns model.result
        coEvery { walletsRepository.isWalletRegistered(walletId) } returns model.registered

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
        coEvery { ensureWalletLinkedUseCase.requestIfNeeded(wallet) } returns Result.Linked
        coEvery { walletsRepository.isWalletRegistered(walletId) } returns true

        // Act
        val actual = gate.relink(wallet)

        // Assert
        assertThat(actual).isEqualTo(Result.Linked)
        coVerifyOrder {
            walletDeviceLinkRepository.forgetLink(wallet)
            ensureWalletLinkedUseCase.requestIfNeeded(wallet)
        }
    }

    private fun provideTestModels() = listOf(
        GateModel(false, Result.Dismissed, false, Result.Linked),
        GateModel(true, Result.Linked, true, Result.Linked),
        GateModel(true, Result.Linked, false, Result.Unavailable),
        GateModel(true, Result.Dismissed, false, Result.Dismissed),
        GateModel(true, Result.Unavailable, false, Result.Unavailable),
    )

    data class GateModel(val isEnabled: Boolean, val result: Result, val registered: Boolean, val expected: Result)
}