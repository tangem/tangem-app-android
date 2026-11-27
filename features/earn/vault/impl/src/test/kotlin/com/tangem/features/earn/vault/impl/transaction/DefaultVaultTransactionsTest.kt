package com.tangem.features.earn.vault.impl.transaction

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchain.common.transaction.Fee
import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.tangem.domain.earn.vault.EarnVaultContractReader
import com.tangem.domain.earn.vault.EarnVaultRepository
import com.tangem.domain.earn.vault.models.EarnVaultDepositPreparation
import com.tangem.domain.earn.vault.models.EarnVaultError
import com.tangem.domain.earn.vault.models.EarnVaultMode
import com.tangem.domain.earn.vault.models.EarnVaultWithdrawPreparation
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.features.earn.vault.impl.supplier.VaultMarketState
import com.tangem.features.earn.vault.impl.supplier.VaultPositionState
import com.tangem.features.earn.vault.impl.transaction.VaultBatchTestFactory.createBatch
import com.tangem.features.earn.vault.impl.transaction.VaultBatchTestFactory.createMarket
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.math.BigDecimal

internal class DefaultVaultTransactionsTest {

    private val repository: EarnVaultRepository = mockk()
    private val contractReader: EarnVaultContractReader = mockk()
    private val verifier: VaultBatchVerifier = mockk()
    private val builder: VaultBatchBuilder = mockk()

    private val walletId = UserWalletId("0123456789abcdef")
    private val userWallet: UserWallet = mockk()
    private val currency = MockCryptoCurrencyFactory().ethereum
    private val market = createMarket()
    private val state = createState(address = OWNER)
    private val amount = BigDecimal.ONE

    private val transactions = DefaultVaultTransactions(repository, contractReader, verifier, builder)

    @BeforeEach
    fun resetMocks() {
        every { userWallet.walletId } returns walletId
        clearMocks(repository, contractReader, verifier, builder)
    }

    @Test
    fun `GIVEN valid deposit WHEN prepareDeposit THEN prepare, provisioner read and verify run in order`() = runTest {
        // Arrange
        val preparation = EarnVaultDepositPreparation(createBatch(emptyList()), amount)
        stubProvisioner()
        coEvery { repository.prepareDeposit(walletId, market.id, OWNER, amount) } returns preparation.right()
        every { verifier.verify(preparation.batch, VaultBatchRule.DEPOSIT, market, PROVISIONER) } returns
            Unit.right()

        // Act
        val actual = transactions.prepareDeposit(userWallet, state, amount)

        // Assert
        val expected = VerifiedVaultBatch.Deposit(
            preparation = preparation,
            market = market,
            blockchain = Blockchain.Ethereum,
            owner = OWNER,
        )
        assertThat(actual).isEqualTo(expected.right())
        coVerifyOrder {
            repository.prepareDeposit(walletId, market.id, OWNER, amount)
            contractReader.getProvisioner(walletId, currency.network, market.vaultAddress)
            verifier.verify(preparation.batch, VaultBatchRule.DEPOSIT, market, PROVISIONER)
        }
    }

    @Test
    fun `GIVEN provisioner read fails WHEN prepareDeposit THEN ProvisionerUnavailable and verifier not called`() =
        runTest {
            // Arrange
            val preparation = EarnVaultDepositPreparation(createBatch(emptyList()), amount)
            coEvery { repository.prepareDeposit(any(), any(), any(), any()) } returns preparation.right()
            coEvery { contractReader.getProvisioner(any(), any(), any()) } returns EarnVaultError.VaultUnavailable.left()

            // Act
            val actual = transactions.prepareDeposit(userWallet, state, amount)

            // Assert
            assertThat(actual).isEqualTo(Either.Left(VaultTxError.ProvisionerUnavailable))
            verify(exactly = 0) { verifier.verify(any(), any(), any(), any()) }
        }

    @Test
    fun `GIVEN prepare fails WHEN prepareDeposit THEN Backend error and provisioner not read`() = runTest {
        // Arrange
        val error = EarnVaultError.VaultUnavailable
        coEvery { repository.prepareDeposit(any(), any(), any(), any()) } returns error.left()

        // Act
        val actual = transactions.prepareDeposit(userWallet, state, amount)

        // Assert
        assertThat(actual).isEqualTo(Either.Left(VaultTxError.Backend(error)))
        coVerify(exactly = 0) { contractReader.getProvisioner(any(), any(), any()) }
    }

    @Test
    fun `GIVEN verifier rejects WHEN prepareDeposit THEN Unverified is returned`() = runTest {
        // Arrange
        val rejection = VaultTxError.Unverified("bad")
        stubProvisioner()
        coEvery { repository.prepareDeposit(any(), any(), any(), any()) } returns
            EarnVaultDepositPreparation(createBatch(emptyList()), amount).right()
        every { verifier.verify(any(), any(), any(), any()) } returns rejection.left()

        // Act
        val actual = transactions.prepareDeposit(userWallet, state, amount)

        // Assert
        assertThat(actual).isEqualTo(Either.Left(rejection))
    }

    @Test
    fun `GIVEN no address WHEN prepareDeposit THEN MissingAddress and prepare not called`() = runTest {
        // Act
        val actual = transactions.prepareDeposit(userWallet, createState(address = null), amount)

        // Assert
        assertThat(actual).isEqualTo(VaultTxError.MissingAddress.left())
        coVerify(exactly = 0) { repository.prepareDeposit(any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN no address WHEN prepareWithdraw THEN MissingAddress and prepare not called`() = runTest {
        // Act
        val actual = transactions.prepareWithdraw(userWallet, createState(address = null), null)

        // Assert
        assertThat(actual).isEqualTo(VaultTxError.MissingAddress.left())
        coVerify(exactly = 0) { repository.prepareWithdraw(any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN queued withdrawal WHEN prepareWithdraw THEN verified with QUEUED_WITHDRAWAL`() = runTest {
        // Arrange
        val preparation = createWithdrawPreparation(EarnVaultMode.QUEUED)
        stubProvisioner()
        coEvery { repository.prepareWithdraw(walletId, market.id, OWNER, null) } returns preparation.right()
        every { verifier.verify(any(), any(), any(), any()) } returns Unit.right()

        // Act
        val actual = transactions.prepareWithdraw(userWallet, state, null)

        // Assert
        val expected = VerifiedVaultBatch.Withdrawal(
            preparation = preparation,
            market = market,
            blockchain = Blockchain.Ethereum,
            owner = OWNER,
        )
        assertThat(actual).isEqualTo(expected.right())
        verify(exactly = 1) {
            verifier.verify(preparation.batch, VaultBatchRule.QUEUED_WITHDRAWAL, market, PROVISIONER)
        }
    }

    @Test
    fun `GIVEN instant withdrawal WHEN prepareWithdraw THEN verified with INSTANT_WITHDRAWAL`() = runTest {
        // Arrange
        val preparation = createWithdrawPreparation(EarnVaultMode.INSTANT)
        stubProvisioner()
        coEvery { repository.prepareWithdraw(any(), any(), any(), any()) } returns preparation.right()
        every { verifier.verify(any(), any(), any(), any()) } returns Unit.right()

        // Act
        transactions.prepareWithdraw(userWallet, state, amount)

        // Assert
        verify(exactly = 1) {
            verifier.verify(preparation.batch, VaultBatchRule.INSTANT_WITHDRAWAL, market, PROVISIONER)
        }
    }

    @Test
    fun `GIVEN verified deposit WHEN build THEN builder gets stored market, blockchain and prepared owner`() {
        // Arrange
        val fee = mockk<Fee.Ethereum>()
        val deposit = VerifiedVaultBatch.Deposit(
            preparation = EarnVaultDepositPreparation(createBatch(emptyList()), amount),
            market = market,
            blockchain = Blockchain.Ethereum,
            owner = OWNER,
        )
        every { builder.deposit(any(), any(), any(), any(), any()) } returns emptyList<VaultStepTransaction>().right()

        // Act
        val actual = transactions.build(deposit, fee)

        // Assert
        assertThat(actual).isEqualTo(emptyList<VaultStepTransaction>().right())
        verify(exactly = 1) { builder.deposit(deposit.preparation, market, Blockchain.Ethereum, OWNER, fee) }
    }

    @Test
    fun `GIVEN verified withdrawal WHEN build THEN builder gets stored market, blockchain and prepared owner`() {
        // Arrange
        val fee = mockk<Fee.Ethereum>()
        val withdrawal = VerifiedVaultBatch.Withdrawal(
            preparation = createWithdrawPreparation(EarnVaultMode.INSTANT),
            market = market,
            blockchain = Blockchain.Ethereum,
            owner = OWNER,
        )
        every { builder.withdraw(any(), any(), any(), any(), any()) } returns emptyList<VaultStepTransaction>().right()

        // Act
        val actual = transactions.build(withdrawal, fee)

        // Assert
        assertThat(actual).isEqualTo(emptyList<VaultStepTransaction>().right())
        verify(exactly = 1) { builder.withdraw(withdrawal.preparation, market, Blockchain.Ethereum, OWNER, fee) }
    }

    private fun stubProvisioner() {
        coEvery { contractReader.getProvisioner(walletId, currency.network, market.vaultAddress) } returns
            PROVISIONER.right()
    }

    private fun createWithdrawPreparation(mode: EarnVaultMode) = EarnVaultWithdrawPreparation(
        batch = createBatch(emptyList(), mode),
        expectedAmount = amount,
        minAmount = amount,
        unwrapAmount = null,
    )

    private fun createState(address: String?) = VaultMarketState(
        currency = currency,
        market = market,
        address = address,
        balance = null,
        fiatRate = null,
        hasPendingTx = false,
        position = VaultPositionState.None,
        source = StatusSource.ACTUAL,
    )

    private companion object {
        const val OWNER = "0x3333333333333333333333333333333333333333"
        const val PROVISIONER = VaultBatchTestFactory.PROVISIONER
    }
}