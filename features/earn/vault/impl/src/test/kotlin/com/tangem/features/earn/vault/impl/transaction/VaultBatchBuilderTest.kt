package com.tangem.features.earn.vault.impl.transaction

import arrow.core.Either
import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.blockchains.ethereum.EthereumTransactionExtras
import com.tangem.blockchain.blockchains.ethereum.tokenmethods.WrappedNativeDepositCallData
import com.tangem.blockchain.common.Amount
import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchain.common.transaction.Fee
import com.tangem.common.extensions.hexToBytes
import com.tangem.domain.earn.vault.models.EarnVaultDepositPreparation
import com.tangem.domain.earn.vault.models.EarnVaultMarket
import com.tangem.domain.earn.vault.models.EarnVaultMode
import com.tangem.domain.earn.vault.models.EarnVaultStep
import com.tangem.domain.earn.vault.models.EarnVaultStepType
import com.tangem.domain.earn.vault.models.EarnVaultWithdrawPreparation
import com.tangem.features.earn.vault.impl.transaction.VaultBatchTestFactory.VAULT
import com.tangem.features.earn.vault.impl.transaction.VaultBatchTestFactory.WETH
import com.tangem.features.earn.vault.impl.transaction.VaultBatchTestFactory.createBatch
import com.tangem.features.earn.vault.impl.transaction.VaultBatchTestFactory.createMarket
import com.tangem.features.earn.vault.impl.transaction.VaultBatchTestFactory.createStep
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal
import java.math.BigInteger

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class VaultBatchBuilderTest {

    private val builder = VaultBatchBuilder()
    private val blockchain = Blockchain.Ethereum

    private val approveStep = createStep(
        type = EarnVaultStepType.APPROVE,
        to = VAULT,
        data = "095ea7b3".hexToBytes(),
        gasLimit = BigInteger.valueOf(180_000),
    )
    private val depositStep = createStep(
        type = EarnVaultStepType.DEPOSIT,
        to = VAULT,
        data = "6e553f65".hexToBytes(),
        gasLimit = BigInteger.valueOf(220_000),
    )
    private val redeemStep = createStep(
        type = EarnVaultStepType.REDEEM,
        to = VAULT,
        data = "ba087652".hexToBytes(),
        gasLimit = BigInteger.valueOf(250_000),
    )

    private val eip1559Fee = Fee.Ethereum.EIP1559(
        amount = coin(BigDecimal.ZERO),
        gasLimit = BigInteger.valueOf(21_000),
        maxFeePerGas = BigInteger.valueOf(30_000_000_000),
        priorityFee = BigInteger.valueOf(1_000_000_000),
    )

    @Test
    fun `GIVEN wrapping market WHEN deposit THEN wrap of deposit amount goes first`() {
        // Arrange
        val preparation = deposit(listOf(approveStep, depositStep))

        // Act
        val actual = builder.deposit(preparation, createMarket(), blockchain, OWNER, eip1559Fee)

        // Assert
        val transactions = actual.getOrNull().orEmpty()
        assertThat(transactions.map { Summary(it) }).containsExactly(
            Summary(EarnVaultStepType.WRAP, WETH, WrappedNativeDepositCallData.data, BigDecimal.ONE, 60_000),
            Summary(EarnVaultStepType.APPROVE, VAULT, approveStep.data, BigDecimal.ZERO, 180_000),
            Summary(EarnVaultStepType.DEPOSIT, VAULT, depositStep.data, BigDecimal.ZERO, 220_000),
        ).inOrder()
    }

    @Test
    fun `GIVEN market taking coin as is WHEN deposit THEN only backend steps are built`() {
        // Arrange
        val preparation = deposit(listOf(approveStep, depositStep))
        val market = createMarket(isWrapNative = false, wrappedTokenAddress = null)

        // Act
        val actual = builder.deposit(preparation, market, blockchain, OWNER, eip1559Fee)

        // Assert
        assertThat(actual.getOrNull().orEmpty().map { it.type })
            .containsExactly(EarnVaultStepType.APPROVE, EarnVaultStepType.DEPOSIT).inOrder()
    }

    @Test
    fun `GIVEN instant withdrawal from wrapping market WHEN withdraw THEN unwrap of unwrap amount goes last`() {
        // Arrange
        val preparation = withdrawal(EarnVaultMode.INSTANT, unwrapAmount = BigDecimal("0.5"))
        val unwrapCalldata = ("2e1a7d4d" + "00000000000000000000000000000000000000000000000006f05b59d3b20000").hexToBytes()

        // Act
        val actual = builder.withdraw(preparation, createMarket(), blockchain, OWNER, eip1559Fee)

        // Assert
        assertThat(actual.getOrNull().orEmpty().map { Summary(it) }).containsExactly(
            Summary(EarnVaultStepType.REDEEM, VAULT, redeemStep.data, BigDecimal.ZERO, 250_000),
            Summary(EarnVaultStepType.UNWRAP, WETH, unwrapCalldata, BigDecimal.ZERO, 45_000),
        ).inOrder()
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN queued withdrawal or non-wrapping market WHEN withdraw THEN no unwrap`(model: NoUnwrapModel) {
        // Arrange
        val preparation = withdrawal(model.mode, unwrapAmount = null)
        val market = createMarket(isWrapNative = model.isWrapNative)

        // Act
        val actual = builder.withdraw(preparation, market, blockchain, OWNER, eip1559Fee)

        // Assert
        assertThat(actual.getOrNull().orEmpty().map { it.type }).containsExactly(EarnVaultStepType.REDEEM)
    }

    @Test
    fun `GIVEN instant withdrawal from wrapping market without unwrap amount WHEN withdraw THEN rejected`() {
        // Arrange
        val preparation = withdrawal(EarnVaultMode.INSTANT, unwrapAmount = null)

        // Act
        val actual = builder.withdraw(preparation, createMarket(), blockchain, OWNER, eip1559Fee)

        // Assert
        assertThat(actual).isEqualTo(Either.Left(VaultTxError.Unverified("missing unwrap amount")))
    }

    @Test
    fun `GIVEN instant withdrawal from wrapping market with zero unwrap amount WHEN withdraw THEN rejected`() {
        // Arrange
        val preparation = withdrawal(EarnVaultMode.INSTANT, unwrapAmount = BigDecimal.ZERO)

        // Act
        val actual = builder.withdraw(preparation, createMarket(), blockchain, OWNER, eip1559Fee)

        // Assert
        assertThat(actual).isEqualTo(Either.Left(VaultTxError.Unverified("unwrap amount is not positive")))
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class NotNativeWrappedToken {

        private val expected = Either.Left(VaultTxError.Unverified("wrapped token is not the native coin"))

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN wrapping market whose token is not the native coin WHEN deposit THEN rejected`(
            model: NotNativeModel,
        ) {
            // Arrange
            val market = createMarket(contractAddress = model.contractAddress, decimals = model.decimals)

            // Act
            val actual = builder.deposit(deposit(listOf(depositStep)), market, blockchain, OWNER, eip1559Fee)

            // Assert
            assertThat(actual).isEqualTo(expected)
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN wrapping market whose token is not the native coin WHEN withdraw THEN rejected`(
            model: NotNativeModel,
        ) {
            // Arrange
            val market = createMarket(contractAddress = model.contractAddress, decimals = model.decimals)
            val preparation = withdrawal(EarnVaultMode.INSTANT, unwrapAmount = BigDecimal.ONE)

            // Act
            val actual = builder.withdraw(preparation, market, blockchain, OWNER, eip1559Fee)

            // Assert
            assertThat(actual).isEqualTo(expected)
        }

        private fun provideTestModels() = listOf(
            NotNativeModel(contractAddress = WETH, decimals = 18),
            NotNativeModel(contractAddress = null, decimals = 17),
        )
    }

    @Test
    fun `GIVEN EIP-1559 fee WHEN deposit THEN each step pays max fee for its own gas limit`() {
        // Arrange
        val preparation = deposit(listOf(approveStep))
        val market = createMarket(isWrapNative = false, wrappedTokenAddress = null)

        // Act
        val actual = builder.deposit(preparation, market, blockchain, OWNER, eip1559Fee)

        // Assert
        val expected = Fee.Ethereum.EIP1559(
            amount = coin(BigDecimal("0.005400000000000000")),
            gasLimit = BigInteger.valueOf(180_000),
            maxFeePerGas = eip1559Fee.maxFeePerGas,
            priorityFee = eip1559Fee.priorityFee,
        )
        assertThat(actual.getOrNull()?.single()?.transaction?.fee).isEqualTo(expected)
    }

    @Test
    fun `GIVEN legacy fee WHEN deposit THEN each step pays gas price for its own gas limit`() {
        // Arrange
        val legacyFee = Fee.Ethereum.Legacy(
            amount = coin(BigDecimal.ZERO),
            gasLimit = BigInteger.valueOf(21_000),
            gasPrice = BigInteger.valueOf(20_000_000_000),
        )
        val preparation = deposit(listOf(approveStep))
        val market = createMarket(isWrapNative = false, wrappedTokenAddress = null)

        // Act
        val actual = builder.deposit(preparation, market, blockchain, OWNER, legacyFee)

        // Assert
        val expected = Fee.Ethereum.Legacy(
            amount = coin(BigDecimal("0.003600000000000000")),
            gasLimit = BigInteger.valueOf(180_000),
            gasPrice = legacyFee.gasPrice,
        )
        assertThat(actual.getOrNull()?.single()?.transaction?.fee).isEqualTo(expected)
    }

    @Test
    fun `GIVEN token currency fee WHEN deposit THEN rejected`() {
        // Arrange
        val tokenFee = Fee.Ethereum.TokenCurrency(
            amount = coin(BigDecimal.ZERO),
            gasLimit = BigInteger.valueOf(21_000),
            coinPriceInToken = BigInteger.ONE,
            feeTransferGasLimit = BigInteger.ONE,
            baseGas = BigInteger.ONE,
        )

        // Act
        val actual = builder.deposit(deposit(listOf(approveStep)), createMarket(), blockchain, OWNER, tokenFee)

        // Assert
        assertThat(actual).isEqualTo(Either.Left(VaultTxError.Unverified("unsupported fee")))
    }

    @Test
    fun `GIVEN step for another chain WHEN deposit THEN rejected`() {
        // Arrange
        val otherChain = approveStep.copy(chainId = 137)
        val market = createMarket(isWrapNative = false, wrappedTokenAddress = null)

        // Act
        val actual = builder.deposit(deposit(listOf(otherChain)), market, blockchain, OWNER, eip1559Fee)

        // Assert
        assertThat(actual).isEqualTo(Either.Left(VaultTxError.Unverified("unexpected chain 137")))
    }

    @Test
    fun `GIVEN built batch WHEN deposit THEN no nonce is set and owner is the source`() {
        // Arrange
        val preparation = deposit(listOf(approveStep, depositStep))

        // Act
        val actual = builder.deposit(preparation, createMarket(), blockchain, OWNER, eip1559Fee)

        // Assert
        val transactions = actual.getOrNull().orEmpty().map { it.transaction }
        assertThat(transactions).hasSize(3)
        assertThat(transactions.map { (it.extras as EthereumTransactionExtras).nonce }).containsExactly(null, null, null)
        assertThat(transactions.map { it.sourceAddress }).containsExactly(OWNER, OWNER, OWNER)
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Unwrap {

        @Test
        fun `GIVEN wrapping market WHEN unwrap THEN single unwrap of the amount to the wrapped token`() {
            // Arrange
            val unwrapCalldata =
                ("2e1a7d4d" + "000000000000000000000000000000000000000000000000001c6bf526340000").hexToBytes()

            // Act
            val actual = builder.unwrap(createMarket(), blockchain, OWNER, BigDecimal("0.008"), eip1559Fee)

            // Assert
            assertThat(actual.getOrNull().orEmpty().map { Summary(it) }).containsExactly(
                Summary(EarnVaultStepType.UNWRAP, WETH, unwrapCalldata, BigDecimal.ZERO, 45_000),
            )
        }

        @Test
        fun `GIVEN wrapping market WHEN unwrap THEN owner is the source and no nonce is set`() {
            // Act
            val actual = builder.unwrap(createMarket(), blockchain, OWNER, BigDecimal.ONE, eip1559Fee)

            // Assert
            val transaction = actual.getOrNull()?.single()?.transaction
            assertThat(transaction?.sourceAddress).isEqualTo(OWNER)
            assertThat((transaction?.extras as EthereumTransactionExtras).nonce).isNull()
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN market or amount that cannot be unwrapped WHEN unwrap THEN rejected`(model: RejectedUnwrapModel) {
            // Act
            val actual = builder.unwrap(model.market, blockchain, OWNER, model.amount, model.fee)

            // Assert
            assertThat(actual).isEqualTo(Either.Left(VaultTxError.Unverified(model.reason)))
        }

        private fun provideTestModels() = listOf(
            RejectedUnwrapModel(
                market = createMarket(isWrapNative = false),
                reason = "market does not wrap native",
            ),
            RejectedUnwrapModel(
                market = createMarket(wrappedTokenAddress = null),
                reason = "missing wrapped token",
            ),
            RejectedUnwrapModel(
                market = createMarket().copy(unwrapGasLimit = null),
                reason = "missing unwrap gas limit",
            ),
            RejectedUnwrapModel(
                market = createMarket(),
                amount = BigDecimal.ZERO,
                reason = "unwrap amount is not positive",
            ),
            RejectedUnwrapModel(
                market = createMarket(),
                fee = Fee.Ethereum.TokenCurrency(
                    amount = coin(BigDecimal.ZERO),
                    gasLimit = BigInteger.valueOf(21_000),
                    coinPriceInToken = BigInteger.ONE,
                    feeTransferGasLimit = BigInteger.ONE,
                    baseGas = BigInteger.ONE,
                ),
                reason = "unsupported fee",
            ),
        )
    }

    inner class RejectedUnwrapModel(
        val market: EarnVaultMarket,
        val reason: String,
        val amount: BigDecimal = BigDecimal.ONE,
        val fee: Fee.Ethereum = eip1559Fee,
    ) {
        override fun toString(): String = reason
    }

    private fun deposit(steps: List<EarnVaultStep>) =
        EarnVaultDepositPreparation(
            batch = createBatch(steps),
            amount = BigDecimal.ONE,
            amountUnits = BigInteger.TEN.pow(18),
        )

    private fun withdrawal(mode: EarnVaultMode, unwrapAmount: BigDecimal?) = EarnVaultWithdrawPreparation(
        batch = createBatch(listOf(redeemStep), mode),
        expectedAmount = BigDecimal("0.499"),
        minAmount = BigDecimal("0.495"),
        minAmountUnits = BigInteger("495000000000000000"),
        unwrapAmount = unwrapAmount,
    )

    private fun coin(value: BigDecimal) = Amount(value, blockchain)

    private data class Summary(
        val type: EarnVaultStepType,
        val to: String,
        val data: List<Byte>,
        val value: BigDecimal,
        val gasLimit: Long,
    ) {
        constructor(type: EarnVaultStepType, to: String, data: ByteArray, value: BigDecimal, gasLimit: Long) :
            this(type, to, data.toList(), value, gasLimit)

        constructor(stepTransaction: VaultStepTransaction) : this(
            type = stepTransaction.type,
            to = stepTransaction.transaction.destinationAddress,
            data = (stepTransaction.transaction.extras as EthereumTransactionExtras).callData!!.data,
            value = stepTransaction.transaction.amount.value ?: BigDecimal.ZERO,
            gasLimit = stepTransaction.transaction.fee!!.let { (it as Fee.Ethereum).gasLimit.toLong() },
        )
    }

    data class NoUnwrapModel(val mode: EarnVaultMode, val isWrapNative: Boolean)

    data class NotNativeModel(val contractAddress: String?, val decimals: Int)

    private fun provideTestModels() = listOf(
        NoUnwrapModel(mode = EarnVaultMode.QUEUED, isWrapNative = true),
        NoUnwrapModel(mode = EarnVaultMode.INSTANT, isWrapNative = false),
    )

    private companion object {
        const val OWNER = "0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48"
    }
}