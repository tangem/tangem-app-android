package com.tangem.domain.transaction.usecase.gasless

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Amount
import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchain.common.Token
import com.tangem.blockchain.common.TransactionData
import com.tangem.blockchain.common.transaction.Fee
import com.tangem.blockchain.common.transaction.TransactionFee
import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.transaction.error.GaslessSendFailure
import com.tangem.domain.transaction.error.SendTransactionError
import com.tangem.domain.transaction.models.GaslessProtocolData
import com.tangem.domain.transaction.models.GaslessSignedMessage
import com.tangem.domain.transaction.models.TransactionFeeExtended
import com.tangem.domain.transaction.models.tron.TronGaslessQuote
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.math.BigInteger

/** Whichever resolver produced the fee must also send it. */
internal class CreateAndSendGaslessTransactionUseCaseTest {

    private val evmUseCase: CreateAndSendEvmGaslessTransactionUseCase = mockk()
    private val tronUseCase: CreateAndSendTronGaslessTransactionUseCase = mockk()
    private val solanaUseCase: CreateAndSendSolanaGaslessTransactionUseCase = mockk()

    private val useCase = CreateAndSendGaslessTransactionUseCase(
        createAndSendEvmGaslessTransactionUseCase = evmUseCase,
        createAndSendTronGaslessTransactionUseCase = tronUseCase,
        createAndSendSolanaGaslessTransactionUseCase = solanaUseCase,
    )

    private val userWallet: UserWallet = mockk()
    private val transactionData: TransactionData = mockk()
    private val usdtContract = "TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t"
    private val solCurrency = MockCryptoCurrencyFactory().createCoin(Blockchain.Solana)
    private val usdtCurrency = MockCryptoCurrencyFactory().createToken(
        blockchain = Blockchain.Tron,
        contractAddress = usdtContract,
    )

    @Test
    fun `GIVEN fee carrying a Tron gasless quote WHEN invoke THEN the Tron flow sends it`() = runTest {
        // Arrange
        val fee = TransactionFeeExtended(
            transactionFee = TransactionFee.Single(
                normal = Fee.Common(
                    amount = Amount(
                        token = Token(symbol = "USDT", contractAddress = usdtContract, decimals = 6),
                        value = BigDecimal("2.75"),
                    ),
                ),
            ),
            feeTokenId = usdtCurrency.id,
            gaslessProtocolData = GaslessProtocolData.Tron(
                quote = TronGaslessQuote(
                    quoteId = "q_1",
                    quotedAmountRaw = BigInteger("50000000"),
                    quotedToAddress = "TRecipient",
                    feeRecipient = "TFee",
                    compensationToken = usdtContract,
                    compensationAmountRaw = BigInteger("2750000"),
                    compensationAmountDecimal = BigDecimal("2.75"),
                    energy = 1,
                    bandwidth = 1,
                    trxCost = BigDecimal("1"),
                    expiresAtEpochMs = 1,
                ),
            ),
        )
        coEvery { tronUseCase(userWallet, transactionData, fee) } returns TX_HASH.right()

        // Act
        val actual = useCase(userWallet = userWallet, transactionData = transactionData, fee = fee)

        // Assert
        assertThat(actual).isEqualTo(TX_HASH.right())
        coVerify(exactly = 0) { evmUseCase(any(), any<TransactionData>(), any()) }
    }

    @Test
    fun `GIVEN an EVM gasless fee WHEN invoke THEN the EVM flow sends it`() = runTest {
        // Arrange
        val fee = TransactionFeeExtended(
            transactionFee = TransactionFee.Single(normal = mockk<Fee.Ethereum.TokenCurrency>()),
            feeTokenId = usdtCurrency.id,
            gaslessProtocolData = GaslessProtocolData.Evm,
        )
        coEvery { evmUseCase(userWallet, transactionData, fee) } returns TX_HASH.right()

        // Act
        val actual = useCase(userWallet = userWallet, transactionData = transactionData, fee = fee)

        // Assert
        assertThat(actual).isEqualTo(TX_HASH.right())
        coVerify(exactly = 0) { tronUseCase(any(), any(), any()) }
    }

    @Test
    fun `GIVEN a Solana sponsored fee WHEN invoke THEN the Solana flow sends it`() = runTest {
        // Arrange
        val fee = TransactionFeeExtended(
            transactionFee = TransactionFee.Single(
                normal = Fee.Common(amount = Amount(blockchain = Blockchain.Solana, value = BigDecimal.ZERO)),
            ),
            feeTokenId = solCurrency.id,
            gaslessProtocolData = GaslessProtocolData.Solana(
                feePayer = "FeePayer",
                network = mockk(),
                isRentSponsored = false,
            ),
        )
        coEvery { solanaUseCase(userWallet, transactionData, fee) } returns TX_HASH.right()

        // Act
        val actual = useCase(userWallet = userWallet, transactionData = transactionData, fee = fee)

        // Assert
        assertThat(actual).isEqualTo(TX_HASH.right())
        coVerify(exactly = 0) { evmUseCase(any(), any<TransactionData>(), any()) }
        coVerify(exactly = 0) { tronUseCase(any(), any(), any()) }
    }

    @Test
    fun `GIVEN a native fee WHEN invoke THEN neither flow runs`() = runTest {
        // Arrange — a native fee belongs to SendTransactionUseCase, not here.
        val fee = TransactionFeeExtended(
            transactionFee = TransactionFee.Single(
                normal = Fee.Common(amount = Amount(blockchain = Blockchain.Ethereum, value = BigDecimal.ONE)),
            ),
            feeTokenId = usdtCurrency.id,
        )

        // Act
        val actual = useCase(userWallet = userWallet, transactionData = transactionData, fee = fee)

        // Assert
        assertThat(actual).isEqualTo(SendTransactionError.DataError("Gasless send called with a native fee").left())
        coVerify(exactly = 0) { evmUseCase(any(), any<TransactionData>(), any()) }
        coVerify(exactly = 0) { tronUseCase(any(), any(), any()) }
        coVerify(exactly = 0) { solanaUseCase(any(), any(), any()) }
    }

    @Test
    fun `GIVEN upgrade-wrapped yield send and EVM gasless fee WHEN invoke THEN EVM flow gets bare yield send`() =
        runTest {
            // Arrange
            val fee = TransactionFeeExtended(
                transactionFee = TransactionFee.Single(normal = mockk<Fee.Ethereum.TokenCurrency>()),
                feeTokenId = usdtCurrency.id,
                gaslessProtocolData = GaslessProtocolData.Evm,
            )
            coEvery { evmUseCase(userWallet, bareYieldSendTransaction(), fee) } returns TX_HASH.right()

            // Act
            val actual = useCase(userWallet = userWallet, transactionData = wrappedYieldSendTransaction(), fee = fee)

            // Assert
            assertThat(actual).isEqualTo(TX_HASH.right())
        }

    @Test
    fun `GIVEN an EVM gasless fee WHEN sendTracked THEN the EVM flow sends it with the nonce and the listener`() =
        runTest {
            // Arrange
            val fee = TransactionFeeExtended(
                transactionFee = TransactionFee.Single(normal = mockk<Fee.Ethereum.TokenCurrency>()),
                feeTokenId = usdtCurrency.id,
                gaslessProtocolData = GaslessProtocolData.Evm,
            )
            val onSigned: suspend (GaslessSignedMessage) -> Unit = {}
            coEvery {
                evmUseCase.sendTracked(userWallet, bareYieldSendTransaction(), fee, EXECUTOR_NONCE, onSigned)
            } returns TX_HASH.right()

            // Act
            val actual = useCase.sendTracked(
                userWallet = userWallet,
                transactionData = wrappedYieldSendTransaction(),
                fee = fee,
                executorNonce = EXECUTOR_NONCE,
                onSigned = onSigned,
            )

            // Assert
            assertThat(actual).isEqualTo(TX_HASH.right())
        }

    @Test
    fun `GIVEN a fee of another protocol WHEN sendTracked THEN not sent and no flow runs`() = runTest {
        // Arrange
        val fee = TransactionFeeExtended(
            transactionFee = TransactionFee.Single(
                normal = Fee.Common(amount = Amount(blockchain = Blockchain.Solana, value = BigDecimal.ZERO)),
            ),
            feeTokenId = solCurrency.id,
            gaslessProtocolData = GaslessProtocolData.Solana(
                feePayer = "FeePayer",
                network = mockk(),
                isRentSponsored = false,
            ),
        )

        // Act
        val actual = useCase.sendTracked(
            userWallet = userWallet,
            transactionData = transactionData,
            fee = fee,
            executorNonce = null,
        ) {}

        // Assert
        assertThat(actual).isEqualTo(
            GaslessSendFailure.NotSent(
                SendTransactionError.DataError("Tracked gasless send supports the EVM protocol only"),
            ).left(),
        )
        coVerify(exactly = 0) { evmUseCase.sendTracked(any(), any(), any(), any(), any()) }
        coVerify(exactly = 0) { solanaUseCase(any(), any(), any()) }
    }

    private companion object {
        const val TX_HASH = "0xhash"
        val EXECUTOR_NONCE: BigInteger = BigInteger.valueOf(7)
    }
}