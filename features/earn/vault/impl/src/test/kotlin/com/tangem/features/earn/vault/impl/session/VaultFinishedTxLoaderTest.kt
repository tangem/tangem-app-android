package com.tangem.features.earn.vault.impl.session

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Blockchain
import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.tangem.domain.earn.vault.models.EarnVaultError
import com.tangem.domain.earn.vault.models.EarnVaultTransaction
import com.tangem.domain.earn.vault.models.EarnVaultTransactionErrorCode
import com.tangem.domain.earn.vault.models.EarnVaultTransactionStatus
import com.tangem.domain.earn.vault.models.EarnVaultTransactionType
import com.tangem.domain.models.earn.EarnProductId
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.features.earn.api.EarnFeatureToggles
import com.tangem.features.earn.product.api.session.EarnFinishedTx
import com.tangem.features.earn.product.api.session.EarnFinishedTxLoader
import com.tangem.features.earn.vault.impl.supplier.FakeEarnVaultRepository
import com.tangem.features.earn.vault.impl.supplier.VaultMarketMatcher
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.mock.earn.MockEarnVault
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.Instant
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class VaultFinishedTxLoaderTest {

    private val currencies = MockCryptoCurrencyFactory()
    private val eth = currencies.createCoin(Blockchain.Ethereum)
    private val toggles: EarnFeatureToggles = mockk()
    private lateinit var repository: FakeEarnVaultRepository
    private lateinit var loader: VaultFinishedTxLoader

    private val params = EarnFinishedTxLoader.Params(
        userWalletId = UserWalletId("011"),
        currency = eth,
        transactionId = TX_ID,
    )

    @BeforeEach
    fun setUp() {
        every { toggles.isGauntletVaultEnabled } returns true
        repository = FakeEarnVaultRepository()
        repository.markets.value = listOf(MockEarnVault.createMarket(vaultId = VAULT_ID, networkId = eth.network.rawId))
        loader = VaultFinishedTxLoader(repository = repository, marketMatcher = VaultMarketMatcher(), toggles = toggles)
    }

    @Test
    fun `GIVEN completed queued withdrawal WHEN load THEN its result links the settlement`() = runTest {
        // Arrange
        val transaction = transaction()
        repository.getResults = ArrayDeque(listOf(transaction.right()))
        val status = transaction.toTxStatus(eth, VaultTxContext())
        val expected = EarnFinishedTx(
            productId = EarnProductId("vault:$VAULT_ID"),
            status = status,
            result = requireNotNull(status.result),
            explorerHash = "0xsettlement",
            amount = BigDecimal("1.49"),
            timestamp = COMPLETED_AT,
        )

        // Act
        val actual = loader.load(params)

        // Assert
        assertThat(actual).isEqualTo(expected)
    }

    @Test
    fun `GIVEN instant withdrawal without settlement WHEN load THEN its result links the withdrawal itself`() =
        runTest {
            // Arrange
            val transaction = transaction(settlementTxHash = null, receivedAmount = null)
            repository.getResults = ArrayDeque(listOf(transaction.right()))
            val status = transaction.toTxStatus(eth, VaultTxContext())
            val expected = EarnFinishedTx(
                productId = EarnProductId("vault:$VAULT_ID"),
                status = status,
                result = requireNotNull(status.result),
                explorerHash = "0xwithdraw",
                amount = BigDecimal("1.5"),
                timestamp = COMPLETED_AT,
            )

            // Act
            val actual = loader.load(params)

            // Assert
            assertThat(actual).isEqualTo(expected)
        }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN transaction the push can not show WHEN load THEN nothing is loaded`(model: RejectedModel) = runTest {
        // Arrange
        repository.getResults = ArrayDeque(listOf(model.response))

        // Act
        val actual = loader.load(params)

        // Assert
        assertThat(actual).isNull()
    }

    private fun provideTestModels() = listOf(
        RejectedModel(name = "request failed", response = EarnVaultError.Network(RuntimeException()).left()),
        RejectedModel(
            name = "still in progress",
            response = transaction(status = EarnVaultTransactionStatus.WITHDRAWAL_IN_PROGRESS).right(),
        ),
        RejectedModel(
            name = "returned",
            response = transaction(status = EarnVaultTransactionStatus.RETURNED).right(),
        ),
        RejectedModel(name = "deposit", response = transaction(type = EarnVaultTransactionType.DEPOSIT).right()),
        RejectedModel(name = "another vault", response = transaction(vaultId = "other").right()),
    )

    data class RejectedModel(
        val name: String,
        val response: Either<EarnVaultError, EarnVaultTransaction> =
            EarnVaultError.UnknownTransaction.left(),
    ) {
        override fun toString(): String = name
    }

    private fun transaction(
        vaultId: String = VAULT_ID,
        type: EarnVaultTransactionType = EarnVaultTransactionType.WITHDRAW,
        status: EarnVaultTransactionStatus = EarnVaultTransactionStatus.COMPLETED,
        receivedAmount: BigDecimal? = BigDecimal("1.49"),
        settlementTxHash: String? = "0xsettlement",
    ) = EarnVaultTransaction(
        id = TX_ID,
        vaultId = vaultId,
        type = type,
        amount = BigDecimal("1.5"),
        receivedAmount = receivedAmount,
        status = status,
        txHash = "0xwithdraw",
        settlementTxHash = settlementTxHash,
        expectedBy = null,
        completedAt = COMPLETED_AT,
        errorCode = EarnVaultTransactionErrorCode.UNKNOWN,
    )

    private companion object {
        const val TX_ID = "4b1c9a7e-2f3d-4e5a-8b6c-1d2e3f4a5b6c"
        const val VAULT_ID = "gteth"
        val COMPLETED_AT: Instant = Instant.parse("2026-12-01T10:00:00Z")
    }
}