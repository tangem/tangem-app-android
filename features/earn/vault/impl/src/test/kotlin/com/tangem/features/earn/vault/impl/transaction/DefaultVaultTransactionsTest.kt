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
import com.tangem.features.earn.vault.impl.transaction.VaultBatchTestFactory.createVerifiedDeposit
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.math.BigInteger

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
    private val amountUnits = BigInteger.TEN.pow(18)
    private val depositExpectation = VaultBatchExpectation.Deposit(owner = OWNER, amount = amountUnits)
    private val instantExpectation = VaultBatchExpectation.InstantWithdrawal(owner = OWNER, minAmount = amountUnits)
    private val queuedExpectation = VaultBatchExpectation.QueuedWithdrawal(owner = OWNER)

    private val transactions = DefaultVaultTransactions(repository, contractReader, verifier, builder)

    @BeforeEach
    fun resetMocks() {
        every { userWallet.walletId } returns walletId
        clearMocks(repository, contractReader, verifier, builder)
    }

    @Test
    fun `GIVEN valid deposit WHEN prepareDeposit THEN prepare, provisioner read and verify run in order`() = runTest {
        // Arrange
        val preparation = EarnVaultDepositPreparation(createBatch(emptyList()), amount, amountUnits)
        stubProvisioner()
        coEvery { repository.prepareDeposit(walletId, market.id, OWNER, amount) } returns preparation.right()
        every { verifier.verify(preparation.batch, market, PROVISIONER, depositExpectation) } returns
            Unit.right()

        // Act
        val actual = transactions.prepareDeposit(userWallet, state, amount)

        // Assert
        val expected = createVerifiedDeposit(owner = OWNER, market = market, preparation = preparation)
        assertThat(actual).isEqualTo(expected.right())
        coVerifyOrder {
            repository.prepareDeposit(walletId, market.id, OWNER, amount)
            contractReader.getProvisioner(walletId, currency.network, market.vaultAddress)
            verifier.verify(preparation.batch, market, PROVISIONER, depositExpectation)
        }
    }

    @Test
    fun `GIVEN provisioner read fails WHEN prepareDeposit THEN ProvisionerUnavailable and verifier not called`() =
        runTest {
            // Arrange
            val preparation = EarnVaultDepositPreparation(createBatch(emptyList()), amount, amountUnits)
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
            EarnVaultDepositPreparation(createBatch(emptyList()), amount, amountUnits).right()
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
    fun `GIVEN queued withdrawal WHEN prepareWithdraw THEN verified against a queued expectation`() = runTest {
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
            verifier.verify(
                preparation.batch,
                market,
                PROVISIONER,
                queuedExpectation,
            )
        }
    }

    @Test
    fun `GIVEN instant withdrawal WHEN prepareWithdraw THEN verified against the prepared minimum`() = runTest {
        // Arrange
        val preparation = createWithdrawPreparation(EarnVaultMode.INSTANT)
        stubProvisioner()
        coEvery { repository.prepareWithdraw(any(), any(), any(), any()) } returns preparation.right()
        every { verifier.verify(any(), any(), any(), any()) } returns Unit.right()

        // Act
        transactions.prepareWithdraw(userWallet, state, amount)

        // Assert
        verify(exactly = 1) {
            verifier.verify(
                preparation.batch,
                market,
                PROVISIONER,
                instantExpectation,
            )
        }
    }

    @Test
    fun `GIVEN withdraw min amount in minimal units WHEN prepareWithdraw THEN expectation carries those units`() =
        runTest {
            // Arrange
            val minUnits = BigInteger.valueOf(2_500_000)
            val preparation = createWithdrawPreparation(EarnVaultMode.INSTANT).copy(minAmountUnits = minUnits)
            stubProvisioner()
            coEvery { repository.prepareWithdraw(any(), any(), any(), any()) } returns preparation.right()
            every { verifier.verify(any(), any(), any(), any()) } returns Unit.right()

            // Act
            transactions.prepareWithdraw(userWallet, state, amount)

            // Assert
            val expectation = VaultBatchExpectation.InstantWithdrawal(owner = OWNER, minAmount = minUnits)
            verify(exactly = 1) { verifier.verify(preparation.batch, market, PROVISIONER, expectation) }
        }

    @Test
    fun `GIVEN deposit amount in minimal units WHEN prepareDeposit THEN expectation carries those units`() = runTest {
        // Arrange
        val units = BigInteger.valueOf(2_500_000)
        val preparation = EarnVaultDepositPreparation(createBatch(emptyList()), amount, units)
        stubProvisioner()
        coEvery { repository.prepareDeposit(any(), any(), any(), any()) } returns preparation.right()
        every { verifier.verify(any(), any(), any(), any()) } returns Unit.right()

        // Act
        transactions.prepareDeposit(userWallet, state, amount)

        // Assert
        val expectation = VaultBatchExpectation.Deposit(owner = OWNER, amount = units)
        verify(exactly = 1) { verifier.verify(preparation.batch, market, PROVISIONER, expectation) }
    }

    @Test
    fun `GIVEN verified deposit WHEN build THEN builder gets stored market, blockchain and prepared owner`() {
        // Arrange
        val fee = mockk<Fee.Ethereum>()
        val deposit = createVerifiedDeposit(owner = OWNER, market = market)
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

    @Nested
    inner class PrepareUnwrap {

        private val owed = BigDecimal("0.005")

        @Test
        fun `GIVEN wallet holds less than owed WHEN prepareUnwrap THEN the held balance is unwrapped`() = runTest {
            // Arrange
            stubWrappedBalance(BigDecimal("0.003"))

            // Act
            val actual = transactions.prepareUnwrap(userWallet, state, owed, BATCH_ID)

            // Assert
            assertThat(actual).isEqualTo(unwrap(BigDecimal("0.003")).right())
        }

        @Test
        fun `GIVEN wallet holds more than owed WHEN prepareUnwrap THEN the owed amount is unwrapped`() = runTest {
            // Arrange
            stubWrappedBalance(BigDecimal("0.009"))

            // Act
            val actual = transactions.prepareUnwrap(userWallet, state, owed, BATCH_ID)

            // Assert
            assertThat(actual).isEqualTo(unwrap(owed).right())
        }

        @Test
        fun `GIVEN wallet holds no wrapped coin WHEN prepareUnwrap THEN rejected`() = runTest {
            // Arrange
            stubWrappedBalance(BigDecimal.ZERO)

            // Act
            val actual = transactions.prepareUnwrap(userWallet, state, owed, BATCH_ID)

            // Assert
            assertThat(actual).isEqualTo(Either.Left(VaultTxError.Unverified("nothing to unwrap")))
        }

        @Test
        fun `GIVEN balance read fails WHEN prepareUnwrap THEN BalanceUnavailable`() = runTest {
            // Arrange
            coEvery { contractReader.getTokenBalance(any(), any(), any(), any(), any()) } returns
                EarnVaultError.VaultUnavailable.left()

            // Act
            val actual = transactions.prepareUnwrap(userWallet, state, owed, BATCH_ID)

            // Assert
            assertThat(actual).isEqualTo(Either.Left(VaultTxError.BalanceUnavailable))
        }

        @Test
        fun `GIVEN no address WHEN prepareUnwrap THEN MissingAddress and balance not read`() = runTest {
            // Act
            val actual = transactions.prepareUnwrap(userWallet, createState(address = null), owed, BATCH_ID)

            // Assert
            assertThat(actual).isEqualTo(Either.Left(VaultTxError.MissingAddress))
            coVerify(exactly = 0) { contractReader.getTokenBalance(any(), any(), any(), any(), any()) }
        }

        @Test
        fun `GIVEN market without wrapped token WHEN prepareUnwrap THEN rejected and balance not read`() = runTest {
            // Arrange
            val noWrapping = state.copy(market = createMarket(wrappedTokenAddress = null))

            // Act
            val actual = transactions.prepareUnwrap(userWallet, noWrapping, owed, BATCH_ID)

            // Assert
            assertThat(actual).isEqualTo(Either.Left(VaultTxError.Unverified("missing wrapped token")))
            coVerify(exactly = 0) { contractReader.getTokenBalance(any(), any(), any(), any(), any()) }
        }

        @Test
        fun `GIVEN verified unwrap WHEN build THEN builder gets market, owner and amount`() {
            // Arrange
            val fee = mockk<Fee.Ethereum>()
            val batch = unwrap(owed)
            every { builder.unwrap(any(), any(), any(), any(), any()) } returns
                emptyList<VaultStepTransaction>().right()

            // Act
            val actual = transactions.build(batch, fee)

            // Assert
            assertThat(actual).isEqualTo(emptyList<VaultStepTransaction>().right())
            verify(exactly = 1) { builder.unwrap(market, Blockchain.Ethereum, OWNER, owed, fee) }
        }

        private fun stubWrappedBalance(balance: BigDecimal) {
            coEvery {
                contractReader.getTokenBalance(walletId, currency.network, VaultBatchTestFactory.WETH, OWNER, 18)
            } returns balance.right()
        }

        private fun unwrap(amount: BigDecimal) = VerifiedVaultBatch.Unwrap(
            market = market,
            blockchain = Blockchain.Ethereum,
            owner = OWNER,
            batchId = BATCH_ID,
            amount = amount,
        )
    }

    private fun stubProvisioner() {
        coEvery { contractReader.getProvisioner(walletId, currency.network, market.vaultAddress) } returns
            PROVISIONER.right()
    }

    private fun createWithdrawPreparation(mode: EarnVaultMode) = EarnVaultWithdrawPreparation(
        batch = createBatch(emptyList(), mode),
        expectedAmount = amount,
        minAmount = amount,
        minAmountUnits = amountUnits,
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
        const val BATCH_ID = "0b8f2a4e-unwrap"
    }
}