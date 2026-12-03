package com.tangem.data.txhistory.list

import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Blockchain
import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.txhistory.TxHistoryFeatureToggles
import com.tangem.domain.txhistory.model.EarnVaultOperation
import com.tangem.domain.txhistory.model.EarnVaultTx
import com.tangem.domain.walletmanager.WalletManagersFacade
import com.tangem.store.datasource.txhistory.db.dao.EarnVaultTransactionDao
import com.tangem.store.datasource.txhistory.db.entity.earnvault.EarnVaultTransactionEntity
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.mock.MockAccounts
import com.tangem.test.mock.earn.MockEarnVault
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class EarnVaultTransfersTest {

    private val dao: EarnVaultTransactionDao = mockk()
    private val walletManagersFacade: WalletManagersFacade = mockk()
    private val featureToggles: TxHistoryFeatureToggles = mockk()

    private val transfers = EarnVaultTransfers(
        dao = dao,
        walletManagersFacade = walletManagersFacade,
        featureToggles = featureToggles,
    )

    @BeforeEach
    fun setup() {
        clearMocks(dao, walletManagersFacade, featureToggles)
        every { featureToggles.isEarnVaultHistoryEnabled } returns true
        coEvery { walletManagersFacade.getDefaultAddress(WALLET_ID, any()) } returns "0xAbC"
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN vault row WHEN observe THEN routed to the viewed currency`(model: RoutingModel) = runTest {
        // Arrange
        every { dao.observe(any(), any(), any(), any()) } returns flowOf(listOf(model.entity))

        // Act
        val actual = transfers.observe(WALLET_ID, model.currency, fromBlockTimeMillis = FROM_MILLIS).first()

        // Assert
        val operation = createOperation(model.entity)
        val expected = when (val isIncoming = model.expectedIncoming) {
            null -> EarnVaultOverlay(shown = emptyList(), claimOnly = listOf(operation))
            else -> EarnVaultOverlay(
                shown = listOf(EarnVaultTx(operation = operation, isIncoming = isIncoming, legs = emptyList())),
                claimOnly = emptyList(),
            )
        }
        assertThat(actual).isEqualTo(expected)
    }

    private fun provideTestModels() = listOf(
        RoutingModel(createEntity(type = "DEPOSIT"), ETH, expectedIncoming = false),
        RoutingModel(createEntity(type = "DEPOSIT"), WETH, expectedIncoming = null),
        RoutingModel(
            entity = createEntity(type = "WITHDRAW", status = "WITHDRAWAL_IN_PROGRESS", withdrawMode = "QUEUED"),
            currency = ETH,
            expectedIncoming = true,
        ),
        RoutingModel(
            entity = createEntity(type = "WITHDRAW", status = "COMPLETED", withdrawMode = "QUEUED"),
            currency = ETH,
            expectedIncoming = null,
        ),
        RoutingModel(
            entity = createEntity(type = "WITHDRAW", status = "COMPLETED", withdrawMode = "QUEUED"),
            currency = WETH,
            expectedIncoming = true,
        ),
        RoutingModel(
            entity = createEntity(type = "WITHDRAW", status = "RETURNED", withdrawMode = "QUEUED"),
            currency = ETH,
            expectedIncoming = true,
        ),
        RoutingModel(
            entity = createEntity(type = "WITHDRAW", status = "COMPLETED", withdrawMode = "INSTANT"),
            currency = ETH,
            expectedIncoming = true,
        ),
        RoutingModel(createEntity(type = "UNWRAP"), ETH, expectedIncoming = true),
        RoutingModel(createEntity(type = "UNWRAP"), WETH, expectedIncoming = false),
        RoutingModel(createEntity(type = "DEPOSIT"), USDT, expectedIncoming = null),
    )

    @Test
    fun `GIVEN toggle off WHEN observe THEN EMPTY`() = runTest {
        // Arrange
        every { featureToggles.isEarnVaultHistoryEnabled } returns false

        // Act
        val actual = transfers.observe(WALLET_ID, ETH, fromBlockTimeMillis = FROM_MILLIS).first()

        // Assert
        assertThat(actual).isEqualTo(EarnVaultOverlay.EMPTY)
        verify(exactly = 0) { dao.observe(any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN block time bound WHEN observe THEN dao bound is one hour earlier`() = runTest {
        // Arrange
        every { dao.observe(any(), any(), any(), any()) } returns flowOf(emptyList())

        // Act
        transfers.observe(WALLET_ID, ETH, fromBlockTimeMillis = FROM_MILLIS).first()

        // Assert
        verify(exactly = 1) {
            dao.observe(
                userWalletId = WALLET_ID.stringValue,
                networkId = ETH.network.rawId,
                address = "0xabc",
                fromSubmittedAtMillis = FROM_MILLIS - 3_600_000L,
            )
        }
    }

    @Test
    fun `GIVEN no lower bound WHEN observe THEN dao bound is not negative`() = runTest {
        // Arrange
        every { dao.observe(any(), any(), any(), any()) } returns flowOf(emptyList())

        // Act
        transfers.observe(WALLET_ID, ETH, fromBlockTimeMillis = 0L).first()

        // Assert
        verify(exactly = 1) { dao.observe(WALLET_ID.stringValue, ETH.network.rawId, "0xabc", 0L) }
    }

    @Test
    fun `GIVEN settled row submitted before the bound WHEN observe THEN late settlement`() = runTest {
        // Arrange
        val settled = createEntity(
            type = "WITHDRAW",
            withdrawMode = "QUEUED",
            settlementTxHash = "0xsettle",
            submittedAtMillis = FROM_MILLIS - 72 * 3_600_000L,
        )
        every { dao.observe(any(), any(), any(), any()) } returns flowOf(listOf(settled))

        // Act
        val actual = transfers.observe(WALLET_ID, WETH, fromBlockTimeMillis = FROM_MILLIS).first()

        // Assert
        val expected = EarnVaultOverlay(
            shown = emptyList(),
            claimOnly = emptyList(),
            lateSettlements = listOf(
                EarnVaultTx(operation = createOperation(settled), isIncoming = true, legs = emptyList()),
            ),
        )
        assertThat(actual).isEqualTo(expected)
    }

    @Test
    fun `GIVEN settled row of another currency submitted before the bound WHEN observe THEN claim-only`() = runTest {
        // Arrange
        val settled = createEntity(
            type = "WITHDRAW",
            withdrawMode = "QUEUED",
            settlementTxHash = "0xsettle",
            submittedAtMillis = FROM_MILLIS - 72 * 3_600_000L,
        )
        every { dao.observe(any(), any(), any(), any()) } returns flowOf(listOf(settled))

        // Act
        val actual = transfers.observe(WALLET_ID, ETH, fromBlockTimeMillis = FROM_MILLIS).first()

        // Assert
        val expected = EarnVaultOverlay(shown = emptyList(), claimOnly = listOf(createOperation(settled)))
        assertThat(actual).isEqualTo(expected)
    }

    @Test
    fun `GIVEN REPLACED status row WHEN observe THEN dropped`() = runTest {
        // Arrange
        val replaced = createEntity(type = "DEPOSIT", status = "REPLACED")
        every { dao.observe(any(), any(), any(), any()) } returns flowOf(listOf(replaced))

        // Act
        val actual = transfers.observe(WALLET_ID, ETH, fromBlockTimeMillis = FROM_MILLIS).first()

        // Assert
        assertThat(actual).isEqualTo(EarnVaultOverlay.EMPTY)
    }

    @Test
    fun `GIVEN no default address WHEN observe THEN EMPTY without reading rows`() = runTest {
        // Arrange
        coEvery { walletManagersFacade.getDefaultAddress(WALLET_ID, any()) } returns null

        // Act
        val actual = transfers.observe(WALLET_ID, ETH, fromBlockTimeMillis = FROM_MILLIS).first()

        // Assert
        assertThat(actual).isEqualTo(EarnVaultOverlay.EMPTY)
        verify(exactly = 0) { dao.observe(any(), any(), any(), any()) }
    }

    internal data class RoutingModel(
        val entity: EarnVaultTransactionEntity,
        val currency: CryptoCurrency,
        /** `null` — the row only claims its legs in this currency */
        val expectedIncoming: Boolean?,
    )

    private fun createOperation(entity: EarnVaultTransactionEntity) = MockEarnVault.createEarnVaultOperation(
        id = entity.id,
        vaultId = entity.vaultId,
        type = EarnVaultOperation.Type.valueOf(entity.type),
        status = EarnVaultOperation.Status.valueOf(entity.status),
        amount = BigDecimal("1.500000000000000000"),
        txHash = "0xDEPOSIT",
        stepTxHashes = listOf("0xwrap", "0xapprove"),
        isQueued = entity.withdrawMode == "QUEUED",
        settlementTxHash = entity.settlementTxHash,
        submittedAtMillis = entity.submittedAtMillis,
    )

    private fun createEntity(
        type: String,
        status: String = "COMPLETED",
        withdrawMode: String? = null,
        expectedByMillis: Long? = null,
        settlementTxHash: String? = null,
        submittedAtMillis: Long = FROM_MILLIS + 10,
    ) = EarnVaultTransactionEntity(
        id = "op-$type-$status",
        userWalletId = WALLET_ID.stringValue,
        networkId = ETH.network.rawId,
        address = "0xabc",
        vaultId = "vault",
        type = type,
        status = status,
        errorCode = null,
        amount = "1500000000000000000",
        receivedAmount = null,
        txHash = "0xDEPOSIT",
        stepTxHashes = "0xwrap,0xapprove",
        settlementTxHash = settlementTxHash,
        withdrawMode = withdrawMode,
        submittedAtMillis = submittedAtMillis,
        expectedByMillis = expectedByMillis,
        tokenContractAddress = null,
        wrappedTokenAddress = WETH_ADDRESS.lowercase(),
        tokenDecimals = 18,
    )

    private companion object {
        val WALLET_ID: UserWalletId = MockAccounts.userWalletId
        const val FROM_MILLIS = 10_000_000L
        const val WETH_ADDRESS = "0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2"

        val ETH: CryptoCurrency = MockCryptoCurrencyFactory().ethereum
        val WETH: CryptoCurrency = MockCryptoCurrencyFactory().createToken(
            blockchain = Blockchain.Ethereum,
            id = "weth",
            contractAddress = WETH_ADDRESS,
        )
        val USDT: CryptoCurrency = MockCryptoCurrencyFactory().createToken(
            blockchain = Blockchain.Ethereum,
            id = "tether",
            contractAddress = "0xdAC17F958D2ee523a2206206994597C13D831ec7",
        )
    }
}