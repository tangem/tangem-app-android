package com.tangem.features.mcp.impl.pair.model

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.wallet.UserWallet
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
    private val wallet: UserWallet = mockk()

    private val gate = McpWalletLinkGate(mcpFeatureToggles, ensureWalletLinkedUseCase)

    @BeforeEach
    fun setup() {
        clearMocks(mcpFeatureToggles, ensureWalletLinkedUseCase)
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN toggle and link result WHEN ensureLinked THEN returns whether wallet may be authorized`(
        model: GateModel,
    ) = runTest {
        // Arrange
        every { mcpFeatureToggles.isWalletLinkingEnabled } returns model.isEnabled
        coEvery { ensureWalletLinkedUseCase(wallet) } returns model.isLinked

        // Act
        val actual = gate.ensureLinked(wallet)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
        coVerify(exactly = if (model.isEnabled) 1 else 0) { ensureWalletLinkedUseCase(wallet) }
    }

    private fun provideTestModels() = listOf(
        GateModel(isEnabled = false, isLinked = false, expected = true),
        GateModel(isEnabled = true, isLinked = true, expected = true),
        GateModel(isEnabled = true, isLinked = false, expected = false),
    )

    data class GateModel(val isEnabled: Boolean, val isLinked: Boolean, val expected: Boolean)
}