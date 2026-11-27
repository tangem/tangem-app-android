package com.tangem.domain.collectibles.support

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.collectibles.account.flow.CollectiblesAccountStatusSupplier
import com.tangem.domain.collectibles.flow.CollectiblesActiveTxsSupplier
import com.tangem.domain.collectibles.models.CollectibleActiveTx
import com.tangem.domain.collectibles.models.CollectibleTxStatus
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.account.CollectiblesAccountStatusValue
import com.tangem.domain.models.account.CollectiblesVaultBalance
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class CollectiblesSupportChatInfoProviderTest {

    private val accountStatusSupplier: CollectiblesAccountStatusSupplier = mockk()
    private val activeTxsSupplier: CollectiblesActiveTxsSupplier = mockk()

    private val provider = CollectiblesSupportChatInfoProvider(
        accountStatusSupplier = accountStatusSupplier,
        activeTxsSupplier = activeTxsSupplier,
    )

    @BeforeEach
    fun setUp() {
        clearMocks(accountStatusSupplier, activeTxsSupplier)
        every { accountStatusSupplier(WALLET_ID) } returns flowOf(ONBOARDED)
        every { activeTxsSupplier(WALLET_ID) } returns flowOf(listOf(FAILED_TX, WAITING_TX))
    }

    @Test
    fun `GIVEN no subject WHEN getInfo THEN lists the vault and every unfinished purchase`() = runTest {
        // Act
        val actual = provider.getInfo(WALLET_ID, subject = null)

        // Assert
        assertThat(actual).isEqualTo(
            """
            Packs account state: ready
            Packs vault address: $VAULT_ADDRESS
            Packs vault USDC account: $ATA_ADDRESS
            Packs unfinished purchase: tx $FAILED_TX_ID, machine pokemon-151, status PACK_OPENING_ERROR
            Packs unfinished purchase: tx $WAITING_TX_ID, machine one-piece-op05, status WAITING_FOR_PAYMENT
            """.trimIndent(),
        )
    }

    @Test
    fun `GIVEN a subject WHEN getInfo THEN writes it as is above every unfinished purchase`() = runTest {
        // Act
        val actual = provider.getInfo(WALLET_ID, subject = FAILED_TX_ID)

        // Assert
        assertThat(actual).isEqualTo(
            """
            Packs account state: ready
            Packs vault address: $VAULT_ADDRESS
            Packs vault USDC account: $ATA_ADDRESS
            Packs failed pack opening: $FAILED_TX_ID
            Packs unfinished purchase: tx $FAILED_TX_ID, machine pokemon-151, status PACK_OPENING_ERROR
            Packs unfinished purchase: tx $WAITING_TX_ID, machine one-piece-op05, status WAITING_FOR_PAYMENT
            """.trimIndent(),
        )
    }

    @Test
    fun `GIVEN nothing read yet WHEN getInfo THEN marks every value not loaded`() = runTest {
        // Arrange
        every { accountStatusSupplier(WALLET_ID) } returns emptyFlow()
        every { activeTxsSupplier(WALLET_ID) } returns emptyFlow()

        // Act
        val actual = provider.getInfo(WALLET_ID, subject = null)

        // Assert
        assertThat(actual).isEqualTo(
            """
            Packs account state: no account
            Packs vault address: [not loaded]
            Packs vault USDC account: [not loaded]
            Packs unfinished purchase: [not loaded]
            """.trimIndent(),
        )
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN account status WHEN getInfo THEN describes the state`(model: StateModel) = runTest {
        // Arrange
        every { accountStatusSupplier(WALLET_ID) } returns flowOf(model.status)

        // Act
        val actual = provider.getInfo(WALLET_ID, subject = null)

        // Assert
        assertThat(actual.lines().first()).isEqualTo("Packs account state: ${model.expected}")
    }

    internal data class StateModel(val status: CollectiblesAccountStatusValue, val expected: String)

    private fun provideTestModels() = listOf(
        StateModel(CollectiblesAccountStatusValue.Loading, "not loaded"),
        StateModel(CollectiblesAccountStatusValue.NotOnboarded, "not onboarded"),
        StateModel(CollectiblesAccountStatusValue.MissedDerivation, "missed derivation"),
        StateModel(ONBOARDED, "ready"),
        StateModel(CollectiblesAccountStatusValue.UpdateRequired(source = StatusSource.ACTUAL), "relink required"),
        StateModel(CollectiblesAccountStatusValue.Error.Unavailable, "unavailable"),
    )

    private companion object {
        val WALLET_ID = UserWalletId("011")
        const val VAULT_ADDRESS = "2vGcsCvxSko1brtU6BX8EcjpgrFdqxkhHcrbZR4Muk6h"
        const val ATA_ADDRESS = "CZFrw3eymbb4J6wCYZn7qCg5a9FcQRdLsA6E2bXqAbab"
        const val FAILED_TX_ID = "0d8b5c2e-41aa"
        const val WAITING_TX_ID = "77c2a9f0-e915"

        val VAULT_BALANCE: CollectiblesVaultBalance = mockk {
            every { vaultAddress } returns VAULT_ADDRESS
            every { ataAddress } returns ATA_ADDRESS
        }
        val ONBOARDED = CollectiblesAccountStatusValue.Onboarded(source = StatusSource.ACTUAL, vaultBalance = VAULT_BALANCE)

        val FAILED_TX = CollectibleActiveTx(
            txId = FAILED_TX_ID,
            status = CollectibleTxStatus.PACK_OPENING_ERROR,
            machineId = "pokemon-151",
            isTurboModeEnabled = false,
        )
        val WAITING_TX = CollectibleActiveTx(
            txId = WAITING_TX_ID,
            status = CollectibleTxStatus.WAITING_FOR_PAYMENT,
            machineId = "one-piece-op05",
            isTurboModeEnabled = true,
        )
    }
}