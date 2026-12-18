package com.tangem.data.txhistory.type

import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Amount
import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchain.yieldsupply.providers.ethereum.yield.EthereumYieldSupplyEnterCallData
import com.tangem.blockchain.yieldsupply.providers.ethereum.yield.EthereumYieldSupplyExitCallData
import com.tangem.blockchain.yieldsupply.providers.ethereum.yield.EthereumYieldSupplyReactivateTokenCallData
import com.tangem.blockchainsdk.utils.ExcludedBlockchains
import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.tangem.data.txhistory.blockbook.BlockBookModelFixtures
import com.tangem.data.txhistory.blockbook.BlockBookModelFixtures.BTC_ADDRESS
import com.tangem.data.txhistory.blockbook.BlockBookModelFixtures.BTC_RECIPIENT
import com.tangem.data.txhistory.blockbook.BlockBookModelFixtures.BTC_SENDER
import com.tangem.data.txhistory.blockbook.BlockBookModelFixtures.TRON_ADDRESS
import com.tangem.data.txhistory.blockbook.BlockBookModelFixtures.TRON_OTHER
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.network.TxInfo
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.transaction.GaslessTransactionRepository
import com.tangem.domain.txhistory.models.BlockBookTransaction
import com.tangem.domain.txhistory.models.type.TxFeeType
import com.tangem.domain.txhistory.models.type.TxStatus
import com.tangem.domain.txhistory.models.type.TxType
import com.tangem.domain.txhistory.repository.TokenInfoRepository
import com.tangem.domain.yield.supply.YieldModuleAddressProvider
import com.tangem.test.core.ProvideTestModels
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import java.math.BigDecimal

internal class TxTypeDetectorBlockBookTest {

    private val factory = MockCryptoCurrencyFactory()
    private val ethereum = factory.createCoin(Blockchain.Ethereum)
    private val bitcoin = factory.createCoin(Blockchain.Bitcoin)
    private val tron = factory.createCoin(Blockchain.Tron)

    private val gaslessTransactionRepository: GaslessTransactionRepository = mockk()
    private val yieldModuleAddressProvider: YieldModuleAddressProvider = mockk()
    private val tokenInfoRepository: TokenInfoRepository = mockk(relaxUnitFun = true)
    private val cachedTokens = MutableStateFlow<Set<CryptoCurrency.Token>>(emptySet())
    private val usdcEthereum = factory.createToken(
        blockchain = Blockchain.Ethereum,
        contractAddress = CONTRACT,
        symbol = "USDC",
        decimals = 6,
    )
    private val usdt = factory.createToken(
        blockchain = Blockchain.Tron,
        contractAddress = TRON_CONTRACT,
        symbol = "USDT",
        decimals = 6,
    )

    init {
        coEvery { gaslessTransactionRepository.getGaslessFeeAddresses() } returns setOf(FEE_COLLECTOR, TRON_COLLECTOR)
        coEvery { yieldModuleAddressProvider.getOrFetch(any(), any()) } returns null
        every { tokenInfoRepository.observeCachedTokensForNetwork(any(), any()) } returns cachedTokens
    }

    private suspend fun TestScope.detectResult(
        transaction: BlockBookTransaction,
        coin: CryptoCurrency.Coin,
        address: String,
    ): TxTypeResult = TxTypeDetector(
        context = TxTypeContext(address = address, coin = coin, userWalletId = USER_WALLET_ID, scope = backgroundScope),
        gaslessTransactionRepository = gaslessTransactionRepository,
        jointRefundReceiverProvider = refundReceiverProvider(RELAYER),
        yieldModuleAddressProvider = yieldModuleAddressProvider,
        tokenInfoRepository = tokenInfoRepository,
        excludedBlockchains = ExcludedBlockchains(),
        networkReserveProvider = networkReserveProvider(),
    ).detect(transaction)

    private suspend fun TestScope.detect(
        transaction: BlockBookTransaction,
        coin: CryptoCurrency.Coin,
        address: String,
    ): Pair<TxType, TxFeeType> = detectResult(transaction, coin, address).typeAndFee

    @Nested
    inner class Ethereum {

        @Test
        fun `GIVEN coin sent with no data WHEN detect THEN transfer paid with the network fee`() = runTest {
            // Arrange
            val transaction = BlockBookModelFixtures.transaction(
                value = "1",
                fee = "0.0002",
                inputs = listOf(BlockBookModelFixtures.input(ETH_ADDRESS)),
                outputs = listOf(BlockBookModelFixtures.output(ETH_OTHER, value = "1")),
                call = BlockBookModelFixtures.call(),
            )

            // Act
            val actual = detect(transaction, ethereum, ETH_ADDRESS)

            // Assert
            assertThat(actual).isEqualTo(
                transferType(coinAmount(ethereum, BigDecimal("1")), isOutgoing = true, counterparty = ETH_OTHER) to
                    TxFeeType.Network(coinAmount(ethereum, BigDecimal("0.0002"))),
            )
        }

        @Test
        fun `GIVEN coin received WHEN detect THEN transfer with no fee`() = runTest {
            // Arrange
            val transaction = BlockBookModelFixtures.transaction(
                value = "1",
                inputs = listOf(BlockBookModelFixtures.input(ETH_OTHER)),
                outputs = listOf(BlockBookModelFixtures.output(ETH_ADDRESS, value = "1")),
                call = BlockBookModelFixtures.call(),
            )

            // Act
            val actual = detect(transaction, ethereum, ETH_ADDRESS)

            // Assert
            assertThat(actual).isEqualTo(
                transferType(coinAmount(ethereum, BigDecimal("1")), isOutgoing = false, counterparty = ETH_OTHER) to
                    TxFeeType.None,
            )
        }

        @Test
        fun `GIVEN coin sent by a call that failed WHEN detect THEN the transfer is the call as it was sent`() =
            runTest {
                // Arrange
                val transaction = BlockBookModelFixtures.transaction(
                    value = "1",
                    inputs = listOf(BlockBookModelFixtures.input(ETH_ADDRESS)),
                    outputs = listOf(BlockBookModelFixtures.output(ETH_OTHER, value = "1")),
                    call = BlockBookModelFixtures.call(status = TxInfo.TransactionStatus.Failed),
                )

                // Act
                val actual = detect(transaction, ethereum, ETH_ADDRESS).first

                // Assert
                assertThat(actual).isEqualTo(
                    transferType(coinAmount(ethereum, BigDecimal("1")), isOutgoing = true, counterparty = ETH_OTHER),
                )
            }

        @Test
        fun `GIVEN a call to an address with no coin and no data WHEN detect THEN transfer of nothing`() = runTest {
            // Arrange
            val transaction = BlockBookModelFixtures.transaction(
                value = "0",
                inputs = listOf(BlockBookModelFixtures.input(ETH_ADDRESS)),
                outputs = listOf(BlockBookModelFixtures.output(ETH_OTHER, value = "0")),
                call = BlockBookModelFixtures.call(),
            )

            // Act
            val actual = detect(transaction, ethereum, ETH_ADDRESS).first

            // Assert
            assertThat(actual).isEqualTo(
                transferType(coinAmount(ethereum, BigDecimal("0")), isOutgoing = true, counterparty = ETH_OTHER),
            )
        }

        @Test
        fun `GIVEN a call of a staking method WHEN detect THEN the staking type of its selector`() = runTest {
            // Arrange
            val transaction = BlockBookModelFixtures.transaction(
                inputs = listOf(BlockBookModelFixtures.input(ETH_ADDRESS)),
                outputs = listOf(BlockBookModelFixtures.output(CONTRACT, value = "0")),
                call = BlockBookModelFixtures.call(methodId = "0xe4457a8a", callData = "0xe4457a8a"),
            )

            // Act
            val actual = detect(transaction, ethereum, ETH_ADDRESS).first

            // Assert
            assertThat(actual).isEqualTo(stakeType(amount = null, validatorAddress = CONTRACT))
        }

        @Test
        fun `GIVEN a call of an unknown selector WHEN detect THEN a contract call without a name`() = runTest {
            // Arrange
            val transaction = BlockBookModelFixtures.transaction(
                inputs = listOf(BlockBookModelFixtures.input(ETH_ADDRESS)),
                outputs = listOf(BlockBookModelFixtures.output(CONTRACT, value = "0")),
                call = BlockBookModelFixtures.call(methodId = "0xa66f42c0"),
            )

            // Act
            val actual = detect(transaction, ethereum, ETH_ADDRESS).first

            // Assert
            assertThat(actual).isEqualTo(TxType.ContractCall(methodId = "0xa66f42c0", methodName = null))
        }

        @Test
        fun `GIVEN a token sent WHEN detect THEN transfer to the recipient of the token and not the contract`() =
            runTest {
                // Arrange
                val transaction = BlockBookModelFixtures.transaction(
                    inputs = listOf(BlockBookModelFixtures.input(ETH_ADDRESS)),
                    outputs = listOf(BlockBookModelFixtures.output(CONTRACT, value = "0")),
                    tokenTransfers = listOf(
                        BlockBookModelFixtures.tokenTransfer(
                            ETH_ADDRESS,
                            ETH_OTHER,
                            amount = "5",
                            address = ETH_ADDRESS,
                        ),
                    ),
                    call = BlockBookModelFixtures.call(methodId = "0xa9059cbb"),
                )

                // Act
                val actual = detect(transaction, ethereum, ETH_ADDRESS).first

                // Assert
                assertThat(actual).isEqualTo(transferType(usdc("5"), isOutgoing = true, counterparty = ETH_OTHER))
            }

        @Test
        fun `GIVEN a token received by a call of someone else WHEN detect THEN transfer from its sender`() =
            runTest {
                // Arrange
                val transaction = BlockBookModelFixtures.transaction(
                    inputs = listOf(BlockBookModelFixtures.input(ETH_OTHER)),
                    outputs = listOf(BlockBookModelFixtures.output(CONTRACT, value = "0")),
                    tokenTransfers = listOf(
                        BlockBookModelFixtures.tokenTransfer(
                            from = ETH_OTHER,
                            to = ETH_ADDRESS,
                            amount = "5",
                            address = ETH_ADDRESS,
                        ),
                    ),
                    call = BlockBookModelFixtures.call(methodId = "0xa9059cbb"),
                )

                // Act
                val actual = detect(transaction, ethereum, ETH_ADDRESS).first

                // Assert
                assertThat(actual).isEqualTo(transferType(usdc("5"), isOutgoing = false, counterparty = ETH_OTHER))
            }

        @Test
        fun `GIVEN a token transfer of the address that failed WHEN detect THEN it is decoded from the call`() =
            runTest {
                // Arrange
                val transaction = BlockBookModelFixtures.transaction(
                    inputs = listOf(BlockBookModelFixtures.input(ETH_ADDRESS)),
                    outputs = listOf(BlockBookModelFixtures.output(CONTRACT, value = "0")),
                    tokenTransfers = listOf(
                        BlockBookModelFixtures.tokenTransfer(
                            from = ETH_ADDRESS,
                            to = ETH_OTHER,
                            amount = "0",
                            address = ETH_ADDRESS,
                        ),
                    ),
                    call = BlockBookModelFixtures.call(
                        status = TxInfo.TransactionStatus.Failed,
                        methodId = "0xa9059cbb",
                        callData = transferCalldata(ETH_OTHER, FIVE_USDT_WORD),
                    ),
                )

                // Act
                val actual = detect(transaction, ethereum, ETH_ADDRESS).first

                // Assert
                assertThat(actual).isEqualTo(
                    transferType(usdc("5.000000"), isOutgoing = true, counterparty = ETH_OTHER.lowercase()),
                )
            }

        @Test
        fun `GIVEN a zero token transfer to the address by someone else WHEN detect THEN incoming from the sender`() =
            runTest {
                // Arrange
                val transaction = BlockBookModelFixtures.transaction(
                    value = "0",
                    inputs = listOf(BlockBookModelFixtures.input(ETH_OTHER)),
                    outputs = listOf(BlockBookModelFixtures.output(CONTRACT, value = "0")),
                    tokenTransfers = listOf(
                        BlockBookModelFixtures.tokenTransfer(
                            from = ETH_OTHER,
                            to = ETH_ADDRESS,
                            amount = "0",
                            address = ETH_ADDRESS,
                        ),
                    ),
                    call = BlockBookModelFixtures.call(
                        methodId = "0xa9059cbb",
                        callData = transferCalldata(ETH_ADDRESS, ZERO_WORD),
                    ),
                )

                // Act
                val actual = detect(transaction, ethereum, ETH_ADDRESS).first

                // Assert
                assertThat(actual).isEqualTo(
                    transferType(usdc("0.000000"), isOutgoing = false, counterparty = ETH_OTHER),
                )
            }

        @Test
        fun `GIVEN a token transfer between others that failed WHEN detect THEN a contract call of the selector`() =
            runTest {
                // Arrange
                val transaction = BlockBookModelFixtures.transaction(
                    inputs = listOf(BlockBookModelFixtures.input(ETH_OTHER)),
                    outputs = listOf(BlockBookModelFixtures.output(CONTRACT, value = "0")),
                    tokenTransfers = listOf(
                        BlockBookModelFixtures.tokenTransfer(
                            from = ETH_OTHER,
                            to = ETH_THIRD,
                            amount = "0",
                            address = ETH_ADDRESS,
                        ),
                    ),
                    call = BlockBookModelFixtures.call(
                        status = TxInfo.TransactionStatus.Failed,
                        methodId = "0xa9059cbb",
                        callData = transferCalldata(ETH_THIRD, FIVE_USDT_WORD),
                    ),
                )

                // Act
                val actual = detect(transaction, ethereum, ETH_ADDRESS).first

                // Assert
                assertThat(actual).isEqualTo(
                    TxType.ContractCall(methodId = "0xa9059cbb", methodName = null, transfer = null),
                )
            }

        @Test
        fun `GIVEN two transfers of one token to two recipients WHEN detect THEN one transfer with no counterparty`() =
            runTest {
                // Arrange
                val transaction = ethereumCall(
                    methodId = "0xa9059cbb",
                    to = CONTRACT,
                    tokenTransfers = listOf(
                        tokenTransfer(from = ETH_ADDRESS, to = ETH_OTHER, amount = "3"),
                        tokenTransfer(from = ETH_ADDRESS, to = ETH_THIRD, amount = "2"),
                    ),
                )

                // Act
                val actual = detect(transaction, ethereum, ETH_ADDRESS).first

                // Assert
                assertThat(actual).isEqualTo(transferType(usdc("5"), isOutgoing = true, counterparty = null))
            }

        @Test
        fun `GIVEN an unknown selector that moved one asset WHEN detect THEN a contract call with its transfer`() =
            runTest {
                // Arrange
                val transaction = ethereumCall(
                    methodId = "0xa66f42c0",
                    to = CONTRACT,
                    tokenTransfers = listOf(tokenTransfer(from = ETH_ADDRESS, to = ETH_OTHER, amount = "5")),
                )

                // Act
                val actual = detect(transaction, ethereum, ETH_ADDRESS).first

                // Assert
                assertThat(actual).isEqualTo(
                    TxType.ContractCall(
                        methodId = "0xa66f42c0",
                        methodName = null,
                        transfer = transferType(usdc("5"), isOutgoing = true, counterparty = ETH_OTHER),
                    ),
                )
            }

        @Test
        fun `GIVEN an unknown selector that moved two assets WHEN detect THEN a contract call with no transfer`() =
            runTest {
                // Arrange
                val transaction = ethereumCall(
                    methodId = "0xa66f42c0",
                    to = CONTRACT,
                    value = "1",
                    tokenTransfers = listOf(tokenTransfer(from = ETH_ADDRESS, to = ETH_OTHER, amount = "5")),
                )

                // Act
                val actual = detect(transaction, ethereum, ETH_ADDRESS).first

                // Assert
                assertThat(actual).isEqualTo(
                    TxType.ContractCall(methodId = "0xa66f42c0", methodName = null, transfer = null),
                )
            }

        @Test
        fun `GIVEN a swap that paid a token and received another WHEN detect THEN a swap of the custom tokens of the transfers`() =
            runTest {
                // Arrange
                val transaction = BlockBookModelFixtures.transaction(
                    inputs = listOf(BlockBookModelFixtures.input(ETH_ADDRESS)),
                    outputs = listOf(BlockBookModelFixtures.output(CONTRACT, value = "0")),
                    tokenTransfers = listOf(
                        BlockBookModelFixtures.tokenTransfer(ETH_ADDRESS, ETH_OTHER, amount = "5", address = ETH_ADDRESS),
                        BlockBookModelFixtures.tokenTransfer(
                            from = ETH_OTHER,
                            to = ETH_ADDRESS,
                            amount = "7",
                            address = ETH_ADDRESS,
                            symbol = "DAI",
                            contract = DAI,
                            decimals = 18,
                        ),
                    ),
                    call = BlockBookModelFixtures.call(methodId = "0x12aa3caf"),
                )

                // Act
                val actual = detect(transaction, ethereum, ETH_ADDRESS).first

                // Assert
                assertThat(actual).isEqualTo(
                    TxType.Swap(
                        from = tokenAmount(ethereum.network, CONTRACT, "USDC", 6, "USD Coin", BigDecimal("5")),
                        to = tokenAmount(ethereum.network, DAI, "DAI", 18, "USD Coin", BigDecimal("7")),
                    ),
                )
                verify(exactly = 0) { tokenInfoRepository.fetchMissing(any()) }
            }

        @Test
        fun `GIVEN a call of a method nobody names that paid a token, got a part back and received a coin WHEN detect THEN swap`() =
            runTest {
                // Arrange
                val transaction = ethereumCall(
                    methodId = "0x2c57e884",
                    to = ETH_OTHER,
                    tokenTransfers = listOf(
                        tokenTransfer(from = ETH_ADDRESS, to = ETH_OTHER, amount = "19.702002"),
                        tokenTransfer(from = ETH_OTHER, to = ETH_ADDRESS, amount = "0.000001"),
                    ),
                    internalTransfers = listOf(
                        BlockBookModelFixtures.internalTransfer(
                            from = ETH_OTHER,
                            to = ETH_ADDRESS,
                            amount = "208.857853982023769857",
                            address = ETH_ADDRESS,
                        ),
                    ),
                )

                // Act
                val actual = detect(transaction, ethereum, ETH_ADDRESS).first

                // Assert
                assertThat(actual).isEqualTo(
                    TxType.Swap(
                        from = usdc("19.702001"),
                        to = coinAmount(ethereum, BigDecimal("208.857853982023769857")),
                        heuristic = TxType.Swap.Heuristic(methodId = "0x2c57e884", methodName = "unknown"),
                    ),
                )
            }

        @Test
        fun `GIVEN a call of a method nobody names whose received token was minted to the account WHEN detect THEN contract call`() =
            runTest {
                // Arrange
                val transaction = ethereumCall(
                    methodId = "0x1249c58b",
                    to = ETH_OTHER,
                    tokenTransfers = listOf(
                        tokenTransfer(from = ETH_ADDRESS, to = ETH_OTHER, amount = "10"),
                        BlockBookModelFixtures.tokenTransfer(
                            from = ZERO_ADDRESS,
                            to = ETH_ADDRESS,
                            amount = "3",
                            address = ETH_ADDRESS,
                            contract = DAI,
                        ),
                    ),
                )

                // Act
                val actual = detect(transaction, ethereum, ETH_ADDRESS).first

                // Assert
                assertThat(actual).isInstanceOf(TxType.ContractCall::class.java)
            }
    }

    @Suppress("LongParameterList")
    private fun ethereumCall(
        methodId: String,
        to: String,
        value: String = "0",
        callData: String = methodId,
        tokenTransfers: List<BlockBookTransaction.TokenTransfer> = emptyList(),
        internalTransfers: List<BlockBookTransaction.InternalTransfer> = emptyList(),
    ) = BlockBookModelFixtures.transaction(
        value = value,
        inputs = listOf(BlockBookModelFixtures.input(ETH_ADDRESS)),
        outputs = listOf(BlockBookModelFixtures.output(to, value = value)),
        tokenTransfers = tokenTransfers,
        internalTransfers = internalTransfers,
        call = BlockBookModelFixtures.call(methodId = methodId, callData = callData),
    )

    private fun tokenTransfer(from: String, to: String, amount: String) =
        BlockBookModelFixtures.tokenTransfer(from, to, amount = amount, address = ETH_ADDRESS)

    private fun usdc(value: String) = tokenAmount(ethereum.network, CONTRACT, "USDC", 6, "USD Coin", BigDecimal(value))

    private fun usdc(coin: CryptoCurrency.Coin, value: String) =
        tokenAmount(coin.network, CONTRACT, "USDC", 6, "USD Coin", BigDecimal(value))

    private fun transferCalldata(recipient: String, amountWord: String) =
        "0xa9059cbb" + recipient.removePrefix("0x").padStart(WORD_HEX_LENGTH, '0') + amountWord

    private fun usdcWithdrawn(value: String, moduleAddress: String?) =
        yieldWithdrawType(tokenContract = CONTRACT, amount = usdc(value), moduleAddress = moduleAddress)

    @Nested
    inner class EthereumStaking {

        @Test
        fun `GIVEN stake paid in coin WHEN detect THEN stake of that coin with the called address`() = runTest {
            // Arrange
            val transaction = ethereumCall(methodId = STAKE, to = POOL, value = "2")

            // Act
            val actual = detect(transaction, ethereum, ETH_ADDRESS).first

            // Assert
            assertThat(actual).isEqualTo(
                stakeType(amount = coinAmount(ethereum, BigDecimal("2")), validatorAddress = POOL),
            )
        }

        @Test
        fun `GIVEN stake paid in a token WHEN detect THEN stake of that token with the called address`() = runTest {
            // Arrange
            val transaction = ethereumCall(
                methodId = STAKE,
                to = POOL,
                tokenTransfers = listOf(tokenTransfer(from = ETH_ADDRESS, to = POOL, amount = "5")),
            )

            // Act
            val actual = detect(transaction, ethereum, ETH_ADDRESS).first

            // Assert
            assertThat(actual).isEqualTo(stakeType(amount = usdc("5"), validatorAddress = POOL))
        }

        @Test
        fun `GIVEN more staked with a validator that paid out the rewards WHEN detect THEN stake with the reward`() =
            runTest {
                // Arrange
                val transaction = ethereumCall(
                    methodId = STAKE,
                    to = POOL,
                    tokenTransfers = listOf(
                        tokenTransfer(from = ETH_ADDRESS, to = VAULT, amount = "5"),
                        tokenTransfer(from = VAULT, to = ETH_ADDRESS, amount = "0.156"),
                    ),
                )

                // Act
                val actual = detect(transaction, ethereum, ETH_ADDRESS).first

                // Assert
                assertThat(actual).isEqualTo(
                    stakeType(amount = usdc("5"), validatorAddress = POOL, reward = usdc("0.156")),
                )
            }

        @Test
        fun `GIVEN stake that paid legs of two assets WHEN detect THEN stake with no amount`() = runTest {
            // Arrange
            val transaction = ethereumCall(
                methodId = STAKE,
                to = POOL,
                value = "2",
                tokenTransfers = listOf(tokenTransfer(from = ETH_ADDRESS, to = POOL, amount = "5")),
            )

            // Act
            val actual = detect(transaction, ethereum, ETH_ADDRESS).first

            // Assert
            assertThat(actual).isEqualTo(stakeType(amount = null, validatorAddress = POOL))
        }

        @Test
        fun `GIVEN stake that paid the gasless fee in the staked token WHEN detect THEN the fee is not staked`() =
            runTest {
                // Arrange
                val transaction = ethereumCall(
                    methodId = STAKE,
                    to = POOL,
                    tokenTransfers = listOf(
                        tokenTransfer(from = ETH_ADDRESS, to = POOL, amount = "5"),
                        tokenTransfer(from = ETH_ADDRESS, to = FEE_COLLECTOR, amount = "0.5"),
                    ),
                )

                // Act
                val actual = detect(transaction, ethereum, ETH_ADDRESS).first

                // Assert
                assertThat(actual).isEqualTo(stakeType(amount = usdc("5"), validatorAddress = POOL))
            }

        @Test
        fun `GIVEN withdrawal that brought a token WHEN detect THEN withdraw of that token from the called address`() =
            runTest {
                // Arrange
                val transaction = ethereumCall(
                    methodId = WITHDRAW_STAKE,
                    to = POOL,
                    tokenTransfers = listOf(tokenTransfer(from = POOL, to = ETH_ADDRESS, amount = "5")),
                )

                // Act
                val actual = detect(transaction, ethereum, ETH_ADDRESS).first

                // Assert
                assertThat(actual).isEqualTo(stakeWithdrawType(amount = usdc("5"), validatorAddress = POOL))
            }

        @Test
        fun `GIVEN claim of rewards that brought a token WHEN detect THEN claim of that token`() = runTest {
            // Arrange
            val transaction = ethereumCall(
                methodId = CLAIM_REWARDS,
                to = POOL,
                tokenTransfers = listOf(tokenTransfer(from = POOL, to = ETH_ADDRESS, amount = "0.25")),
            )

            // Act
            val actual = detect(transaction, ethereum, ETH_ADDRESS).first

            // Assert
            assertThat(actual).isEqualTo(claimRewardsType(amount = usdc("0.25")))
        }

        @Test
        fun `GIVEN unstake that moved assets WHEN detect THEN unstake with no amount from the called address`() =
            runTest {
                // Arrange
                val transaction = ethereumCall(
                    methodId = UNSTAKE,
                    to = POOL,
                    tokenTransfers = listOf(tokenTransfer(from = POOL, to = ETH_ADDRESS, amount = "5")),
                )

                // Act
                val actual = detect(transaction, ethereum, ETH_ADDRESS).first

                // Assert
                assertThat(actual).isEqualTo(unstakeType(amount = null, validatorAddress = POOL))
            }

        @Test
        fun `GIVEN restake that moved assets WHEN detect THEN restake with no amount to the called address`() =
            runTest {
                // Arrange
                val transaction = ethereumCall(
                    methodId = RESTAKE,
                    to = POOL,
                    tokenTransfers = listOf(tokenTransfer(from = POOL, to = ETH_ADDRESS, amount = "5")),
                )

                // Act
                val actual = detect(transaction, ethereum, ETH_ADDRESS).first

                // Assert
                assertThat(actual).isEqualTo(restakeType(amount = null, validatorAddress = POOL))
            }

        @Test
        fun `GIVEN multicall of an exit queue entry WHEN detect THEN unstake from the vault with no amount`() =
            runTest {
                // Arrange
                val transaction = ethereumCall(
                    methodId = MULTICALL,
                    to = VAULT,
                    callData = multicallCalldata(ENTER_EXIT_QUEUE),
                )

                // Act
                val actual = detect(transaction, ethereum, ETH_ADDRESS).first

                // Assert
                assertThat(actual).isEqualTo(unstakeType(amount = null, validatorAddress = VAULT))
            }

        @Test
        fun `GIVEN multicall of exited assets claims that paid coin out WHEN detect THEN withdraw from the vault`() =
            runTest {
                // Arrange
                val transaction = ethereumCall(
                    methodId = MULTICALL,
                    to = VAULT,
                    callData = multicallCalldata(CLAIM_EXITED_ASSETS, CLAIM_EXITED_ASSETS),
                    internalTransfers = listOf(
                        BlockBookModelFixtures.internalTransfer(VAULT, ETH_ADDRESS, "3", address = ETH_ADDRESS),
                    ),
                )

                // Act
                val actual = detect(transaction, ethereum, ETH_ADDRESS).first

                // Assert
                assertThat(actual).isEqualTo(
                    stakeWithdrawType(amount = coinAmount(ethereum, BigDecimal("3")), validatorAddress = VAULT),
                )
            }
    }

    @Nested
    inner class EthereumIncentiveClaims {

        @Test
        fun `GIVEN Merkl claim that brought a token WHEN detect THEN claim with that token as the reward`() = runTest {
            // Arrange
            val transaction = merklClaim(tokenTransfers = listOf(tokenTransfer(DISTRIBUTOR, ETH_ADDRESS, "0.25")))

            // Act
            val actual = detect(transaction, ethereum, ETH_ADDRESS).first

            // Assert
            assertThat(actual).isEqualTo(incentiveClaimType(reward = usdc("0.25")))
        }

        @Test
        fun `GIVEN Merkl claim that brought a token in two legs WHEN detect THEN the reward is their sum`() = runTest {
            // Arrange
            val transaction = merklClaim(
                tokenTransfers = listOf(
                    tokenTransfer(DISTRIBUTOR, ETH_ADDRESS, "0.25"),
                    tokenTransfer(DISTRIBUTOR, ETH_ADDRESS, "0.5"),
                ),
            )

            // Act
            val actual = detect(transaction, ethereum, ETH_ADDRESS).first

            // Assert
            assertThat(actual).isEqualTo(incentiveClaimType(reward = usdc("0.75")))
        }

        @Test
        fun `GIVEN Merkl claim that brought coin WHEN detect THEN claim with that coin as the reward`() = runTest {
            // Arrange
            val transaction = merklClaim(
                internalTransfers = listOf(
                    BlockBookModelFixtures.internalTransfer(DISTRIBUTOR, ETH_ADDRESS, "0.1", address = ETH_ADDRESS),
                ),
            )

            // Act
            val actual = detect(transaction, ethereum, ETH_ADDRESS).first

            // Assert
            assertThat(actual).isEqualTo(incentiveClaimType(reward = coinAmount(ethereum, BigDecimal("0.1"))))
        }

        @Test
        fun `GIVEN Merkl claim that brought a token and coin WHEN detect THEN claim with no reward`() = runTest {
            // Arrange
            val transaction = merklClaim(
                tokenTransfers = listOf(tokenTransfer(DISTRIBUTOR, ETH_ADDRESS, "0.25")),
                internalTransfers = listOf(
                    BlockBookModelFixtures.internalTransfer(DISTRIBUTOR, ETH_ADDRESS, "0.1", address = ETH_ADDRESS),
                ),
            )

            // Act
            val actual = detect(transaction, ethereum, ETH_ADDRESS).first

            // Assert
            assertThat(actual).isEqualTo(incentiveClaimType(reward = null))
        }

        @Test
        fun `GIVEN Merkl claim that brought two tokens WHEN detect THEN claim with no reward`() = runTest {
            // Arrange
            val transaction = merklClaim(
                tokenTransfers = listOf(
                    tokenTransfer(DISTRIBUTOR, ETH_ADDRESS, "0.25"),
                    BlockBookModelFixtures.tokenTransfer(
                        from = DISTRIBUTOR,
                        to = ETH_ADDRESS,
                        amount = "7",
                        address = ETH_ADDRESS,
                        symbol = "DAI",
                        contract = DAI,
                        decimals = 18,
                    ),
                ),
            )

            // Act
            val actual = detect(transaction, ethereum, ETH_ADDRESS).first

            // Assert
            assertThat(actual).isEqualTo(incentiveClaimType(reward = null))
        }

        @Test
        fun `GIVEN Merkl claim that only sent a token out WHEN detect THEN claim with no reward`() = runTest {
            // Arrange
            val transaction = merklClaim(tokenTransfers = listOf(tokenTransfer(ETH_ADDRESS, DISTRIBUTOR, "5")))

            // Act
            val actual = detect(transaction, ethereum, ETH_ADDRESS).first

            // Assert
            assertThat(actual).isEqualTo(incentiveClaimType(reward = null))
        }

        @Test
        fun `GIVEN Merkl claim that paid the gasless fee in another token WHEN detect THEN fee is not the reward`() =
            runTest {
                // Arrange
                val transaction = merklClaim(
                    tokenTransfers = listOf(
                        tokenTransfer(DISTRIBUTOR, ETH_ADDRESS, "0.25"),
                        BlockBookModelFixtures.tokenTransfer(
                            from = ETH_ADDRESS,
                            to = FEE_COLLECTOR,
                            amount = "0.5",
                            address = ETH_ADDRESS,
                            symbol = "DAI",
                            contract = DAI,
                            decimals = 18,
                        ),
                    ),
                )

                // Act
                val actual = detect(transaction, ethereum, ETH_ADDRESS).first

                // Assert
                assertThat(actual).isEqualTo(incentiveClaimType(reward = usdc("0.25")))
            }

        @Test
        fun `GIVEN Merkl claim that only paid the gasless fee WHEN detect THEN claim with no reward`() = runTest {
            // Arrange
            val transaction = merklClaim(tokenTransfers = listOf(tokenTransfer(ETH_ADDRESS, FEE_COLLECTOR, "0.5")))

            // Act
            val actual = detect(transaction, ethereum, ETH_ADDRESS).first

            // Assert
            assertThat(actual).isEqualTo(incentiveClaimType(reward = null))
        }

        private fun merklClaim(
            tokenTransfers: List<BlockBookTransaction.TokenTransfer> = emptyList(),
            internalTransfers: List<BlockBookTransaction.InternalTransfer> = emptyList(),
        ) = ethereumCall(
            methodId = CLAIM_MERKL,
            to = DISTRIBUTOR,
            tokenTransfers = tokenTransfers,
            internalTransfers = internalTransfers,
        )
    }

    @Nested
    inner class EthereumYield {

        init {
            coEvery { yieldModuleAddressProvider.getOrFetch(any(), any()) } returns YIELD_MODULE
        }

        @Test
        fun `GIVEN enter of a token with the token sent to the module WHEN detect THEN deposit of the amount sent`() =
            runTest {
                // Arrange
                val transaction = ethereumCall(
                    methodId = YIELD_ENTER,
                    to = YIELD_MODULE,
                    callData = EthereumYieldSupplyEnterCallData(tokenContractAddress = CONTRACT).dataHex,
                    tokenTransfers = listOf(tokenTransfer(from = ETH_ADDRESS, to = YIELD_MODULE, amount = "5")),
                )

                // Act
                val actual = detect(transaction, ethereum, ETH_ADDRESS).first

                // Assert
                assertThat(actual).isEqualTo(
                    yieldDepositType(
                        tokenContract = CONTRACT.lowercase(),
                        amount = usdc("5"),
                        moduleAddress = YIELD_MODULE,
                    ),
                )
            }

        @Test
        fun `GIVEN native enter with the coin sent to the module WHEN detect THEN deposit of that coin`() = runTest {
            // Arrange
            val transaction = ethereumCall(methodId = YIELD_ENTER_NATIVE, to = YIELD_MODULE, value = "2")

            // Act
            val actual = detect(transaction, ethereum, ETH_ADDRESS).first

            // Assert
            assertThat(actual).isEqualTo(
                yieldDepositType(amount = coinAmount(ethereum, BigDecimal("2")), moduleAddress = YIELD_MODULE),
            )
        }

        @Test
        fun `GIVEN top up a relayer called on the service contract WHEN detect THEN top up of the account's module`() =
            runTest {
                // Arrange
                val transaction = relayedTopUp(
                    tokenTransfers = listOf(tokenTransfer(from = ETH_ADDRESS, to = YIELD_MODULE, amount = "3")),
                )

                // Act
                val actual = detect(transaction, ethereum, ETH_ADDRESS)

                // Assert
                assertThat(actual).isEqualTo(
                    yieldTopUpType(amount = usdc("3"), moduleAddress = YIELD_MODULE.lowercase()) to TxFeeType.None,
                )
            }

        @Test
        fun `GIVEN account with no module WHEN top up of somebody's contract THEN the contract is not its module`() =
            runTest {
                // Arrange
                coEvery { yieldModuleAddressProvider.getOrFetch(any(), any()) } returns null
                val transaction = relayedTopUp(
                    tokenTransfers = listOf(tokenTransfer(from = ETH_ADDRESS, to = TOP_UP_CONTRACT, amount = "3")),
                )

                // Act
                val actual = detect(transaction, ethereum, ETH_ADDRESS).first

                // Assert
                assertThat(actual).isEqualTo(yieldTopUpType(amount = usdc("3"), moduleAddress = null))
            }

        @Test
        fun `GIVEN top up that sent two assets to the module WHEN detect THEN the first one is taken`() = runTest {
            // Arrange
            val transaction = relayedTopUp(
                tokenTransfers = listOf(
                    tokenTransfer(from = ETH_ADDRESS, to = YIELD_MODULE, amount = "3"),
                    BlockBookModelFixtures.tokenTransfer(
                        from = ETH_ADDRESS,
                        to = YIELD_MODULE,
                        amount = "2",
                        address = ETH_ADDRESS,
                        symbol = "DAI",
                        contract = DAI,
                        decimals = 18,
                    ),
                ),
            )

            // Act
            val actual = detect(transaction, ethereum, ETH_ADDRESS).first

            // Assert
            assertThat(actual).isEqualTo(
                yieldTopUpType(amount = usdc("3"), moduleAddress = YIELD_MODULE.lowercase()),
            )
        }

        private fun relayedTopUp(tokenTransfers: List<BlockBookTransaction.TokenTransfer>) =
            BlockBookModelFixtures.transaction(
                inputs = listOf(BlockBookModelFixtures.input(RELAYER)),
                outputs = listOf(BlockBookModelFixtures.output(TOP_UP_CONTRACT, value = "0")),
                tokenTransfers = tokenTransfers,
                call = BlockBookModelFixtures.call(methodId = YIELD_TOP_UP, callData = YIELD_TOP_UP),
            )

        @Test
        fun `GIVEN exit with the token coming from the module WHEN detect THEN exit of the amount`() =
            runTest {
                // Arrange
                val transaction = ethereumCall(
                    methodId = YIELD_EXIT,
                    to = YIELD_MODULE,
                    callData = EthereumYieldSupplyExitCallData(tokenContractAddress = CONTRACT).dataHex,
                    tokenTransfers = listOf(tokenTransfer(from = YIELD_MODULE, to = ETH_ADDRESS, amount = "12")),
                )

                // Act
                val actual = detect(transaction, ethereum, ETH_ADDRESS).first

                // Assert
                assertThat(actual).isEqualTo(
                    yieldExitType(
                        tokenContract = CONTRACT.lowercase(),
                        amount = usdc("12"),
                        moduleAddress = YIELD_MODULE,
                    ),
                )
            }

        @Test
        fun `GIVEN native exit with the coin coming from the module WHEN detect THEN exit of the coin`() =
            runTest {
                // Arrange
                val transaction = ethereumCall(
                    methodId = YIELD_EXIT_NATIVE,
                    to = YIELD_MODULE,
                    internalTransfers = listOf(
                        BlockBookModelFixtures.internalTransfer(YIELD_MODULE, ETH_ADDRESS, "3", address = ETH_ADDRESS),
                    ),
                )

                // Act
                val actual = detect(transaction, ethereum, ETH_ADDRESS).first

                // Assert
                assertThat(actual).isEqualTo(
                    yieldExitType(
                        amount = coinAmount(ethereum, BigDecimal("3")),
                        moduleAddress = YIELD_MODULE,
                    ),
                )
            }

        @Test
        fun `GIVEN yield send paid out by the module and sent on WHEN detect THEN transfer with the withdrawal`() =
            runTest {
                // Arrange
                val transaction = ethereumCall(
                    methodId = YIELD_SEND,
                    to = YIELD_MODULE,
                    tokenTransfers = listOf(
                        tokenTransfer(from = YIELD_MODULE, to = ETH_ADDRESS, amount = "10"),
                        tokenTransfer(from = ETH_ADDRESS, to = ETH_OTHER, amount = "8"),
                    ),
                )

                // Act
                val actual = detect(transaction, ethereum, ETH_ADDRESS).first

                // Assert
                assertThat(actual).isEqualTo(
                    transferType(
                        amount = usdc("8"),
                        isOutgoing = true,
                        counterparty = ETH_OTHER,
                        yieldWithdrawal = usdcWithdrawn("10", moduleAddress = YIELD_MODULE),
                    ),
                )
            }

        @Test
        fun `GIVEN yield send that moved nothing WHEN detect THEN a contract call of the selector`() = runTest {
            // Arrange
            val transaction = ethereumCall(methodId = YIELD_SEND, to = YIELD_MODULE)

            // Act
            val actual = detect(transaction, ethereum, ETH_ADDRESS).first

            // Assert
            assertThat(actual).isEqualTo(TxType.ContractCall(methodId = YIELD_SEND, methodName = null, transfer = null))
        }

        @Test
        fun `GIVEN yield send that only brought a token from the module WHEN detect THEN withdrawal of that token`() =
            runTest {
                // Arrange
                val transaction = ethereumCall(
                    methodId = YIELD_SEND,
                    to = YIELD_MODULE,
                    tokenTransfers = listOf(tokenTransfer(from = YIELD_MODULE, to = ETH_ADDRESS, amount = "10")),
                )

                // Act
                val actual = detect(transaction, ethereum, ETH_ADDRESS).first

                // Assert
                assertThat(actual).isEqualTo(
                    yieldWithdrawType(tokenContract = CONTRACT, amount = usdc("10"), moduleAddress = YIELD_MODULE),
                )
            }

        @Test
        fun `GIVEN exit with the token coming from the pool WHEN detect THEN exit of that amount`() =
            runTest {
                // Arrange
                val transaction = ethereumCall(
                    methodId = YIELD_EXIT,
                    to = YIELD_MODULE,
                    callData = EthereumYieldSupplyExitCallData(tokenContractAddress = CONTRACT).dataHex,
                    tokenTransfers = listOf(tokenTransfer(from = YIELD_POOL, to = ETH_ADDRESS, amount = "12")),
                )

                // Act
                val actual = detect(transaction, ethereum, ETH_ADDRESS).first

                // Assert
                assertThat(actual).isEqualTo(
                    yieldExitType(
                        tokenContract = CONTRACT.lowercase(),
                        amount = usdc("12"),
                        moduleAddress = YIELD_MODULE,
                    ),
                )
            }

        @Test
        fun `GIVEN account with no yield module WHEN exit with the token from the pool THEN the pool is still split`() =
            runTest {
                // Arrange
                coEvery { yieldModuleAddressProvider.getOrFetch(any(), any()) } returns null
                val transaction = ethereumCall(
                    methodId = YIELD_EXIT,
                    to = YIELD_MODULE,
                    callData = EthereumYieldSupplyExitCallData(tokenContractAddress = CONTRACT).dataHex,
                    tokenTransfers = listOf(tokenTransfer(from = YIELD_POOL, to = ETH_ADDRESS, amount = "12")),
                )

                // Act
                val actual = detect(transaction, ethereum, ETH_ADDRESS).first

                // Assert
                assertThat(actual).isEqualTo(
                    yieldExitType(
                        tokenContract = CONTRACT.lowercase(),
                        amount = usdc("12"),
                        moduleAddress = YIELD_MODULE,
                    ),
                )
            }

        @Test
        fun `GIVEN exit with the token from an address the list lacks WHEN detect THEN that token is paid out`() =
            runTest {
                // Arrange
                val transaction = ethereumCall(
                    methodId = YIELD_EXIT,
                    to = YIELD_MODULE,
                    callData = EthereumYieldSupplyExitCallData(tokenContractAddress = CONTRACT).dataHex,
                    tokenTransfers = listOf(tokenTransfer(from = ETH_OTHER, to = ETH_ADDRESS, amount = "12")),
                )

                // Act
                val actual = detect(transaction, ethereum, ETH_ADDRESS).first

                // Assert
                assertThat(actual).isEqualTo(
                    yieldExitType(
                        tokenContract = CONTRACT.lowercase(),
                        amount = usdc("12"),
                        moduleAddress = YIELD_MODULE,
                    ),
                )
            }

        @Test
        fun `GIVEN yield send that only brought a token from the pool WHEN detect THEN withdrawal of the target`() =
            runTest {
                // Arrange
                val transaction = ethereumCall(
                    methodId = YIELD_SEND,
                    to = YIELD_MODULE,
                    tokenTransfers = listOf(tokenTransfer(from = YIELD_POOL, to = ETH_ADDRESS, amount = "10")),
                )

                // Act
                val actual = detect(transaction, ethereum, ETH_ADDRESS).first

                // Assert
                assertThat(actual).isEqualTo(
                    yieldWithdrawType(tokenContract = CONTRACT, amount = usdc("10"), moduleAddress = YIELD_MODULE),
                )
            }

        @Test
        fun `GIVEN yield send that brought two assets from the module WHEN detect THEN the first one is taken`() =
            runTest {
                // Arrange
                val transaction = ethereumCall(
                    methodId = YIELD_SEND,
                    to = YIELD_MODULE,
                    tokenTransfers = listOf(
                        tokenTransfer(from = YIELD_MODULE, to = ETH_ADDRESS, amount = "10"),
                        BlockBookModelFixtures.tokenTransfer(
                            from = YIELD_MODULE,
                            to = ETH_ADDRESS,
                            amount = "7",
                            address = ETH_ADDRESS,
                            symbol = "DAI",
                            contract = DAI,
                            decimals = 18,
                        ),
                    ),
                )

                // Act
                val actual = detect(transaction, ethereum, ETH_ADDRESS).first

                // Assert
                assertThat(actual).isEqualTo(usdcWithdrawn("10", moduleAddress = YIELD_MODULE))
            }

        @Test
        fun `GIVEN yield send that sent a token on and got the pool payout WHEN detect THEN transfer with it`() =
            runTest {
                // Arrange
                val transaction = ethereumCall(
                    methodId = YIELD_SEND,
                    to = YIELD_MODULE,
                    tokenTransfers = listOf(
                        tokenTransfer(from = ETH_ADDRESS, to = ETH_OTHER, amount = "1.5"),
                        tokenTransfer(from = YIELD_POOL, to = ETH_ADDRESS, amount = "1.475956"),
                    ),
                )

                // Act
                val actual = detect(transaction, ethereum, ETH_ADDRESS).first

                // Assert
                assertThat(actual).isEqualTo(
                    transferType(
                        amount = usdc("1.5"),
                        isOutgoing = true,
                        counterparty = ETH_OTHER,
                        yieldWithdrawal = usdcWithdrawn("1.475956", moduleAddress = YIELD_MODULE),
                    ),
                )
            }

        @Test
        fun `GIVEN known swap of a supplied token paid out by the pool WHEN detect THEN the pool is carried`() =
            runTest {
                // Arrange
                val transaction = ethereumCall(
                    methodId = SWAP,
                    to = ETH_OTHER,
                    tokenTransfers = listOf(
                        tokenTransfer(from = YIELD_POOL, to = ETH_ADDRESS, amount = "10"),
                        tokenTransfer(from = ETH_ADDRESS, to = ETH_OTHER, amount = "10"),
                        BlockBookModelFixtures.tokenTransfer(
                            from = ETH_OTHER,
                            to = ETH_ADDRESS,
                            amount = "7",
                            address = ETH_ADDRESS,
                            symbol = "DAI",
                            contract = DAI,
                            decimals = 18,
                        ),
                    ),
                )

                // Act
                val actual = detect(transaction, ethereum, ETH_ADDRESS).first

                // Assert
                assertThat(actual).isEqualTo(
                    TxType.Swap(
                        from = usdc("10"),
                        to = tokenAmount(ethereum.network, DAI, "DAI", 18, "USD Coin", BigDecimal("7")),
                        yieldWithdrawal = usdcWithdrawn("10", moduleAddress = YIELD_MODULE.lowercase()),
                    ),
                )
            }

        @Test
        fun `GIVEN call of somebody else that only paid the account from the pool WHEN detect THEN no withdrawal`() =
            runTest {
                // Arrange
                val transaction = callOfSomebodyElse(
                    methodId = "0x69328dec",
                    methodName = "withdraw",
                    tokenTransfers = listOf(tokenTransfer(from = YIELD_POOL, to = ETH_ADDRESS, amount = "10")),
                )

                // Act
                val actual = detect(transaction, ethereum, ETH_ADDRESS).first

                // Assert
                assertThat(actual).isEqualTo(
                    TxType.ContractCall(methodId = "0x69328dec", methodName = "withdraw", yieldWithdrawal = null),
                )
            }

        @Test
        fun `GIVEN known swap of somebody else with only incoming legs WHEN detect THEN no withdrawal`() = runTest {
            // Arrange
            val transaction = callOfSomebodyElse(
                methodId = SWAP,
                tokenTransfers = listOf(
                    tokenTransfer(from = YIELD_POOL, to = ETH_ADDRESS, amount = "10"),
                    BlockBookModelFixtures.tokenTransfer(
                        from = ETH_OTHER,
                        to = ETH_ADDRESS,
                        amount = "7",
                        address = ETH_ADDRESS,
                        symbol = "DAI",
                        contract = DAI,
                        decimals = 18,
                    ),
                ),
            )

            // Act
            val actual = detect(transaction, ethereum, ETH_ADDRESS).first

            // Assert
            assertThat(actual).isEqualTo(
                TxType.Swap(
                    from = null,
                    to = tokenAmount(ethereum.network, DAI, "DAI", 18, "USD Coin", BigDecimal("7")),
                    yieldWithdrawal = null,
                ),
            )
        }

        @Test
        fun `GIVEN account with no yield module WHEN known swap paid out by the pool THEN the pool is no payout`() =
            runTest {
                // Arrange
                coEvery { yieldModuleAddressProvider.getOrFetch(any(), any()) } returns null
                val transaction = ethereumCall(
                    methodId = SWAP,
                    to = ETH_OTHER,
                    tokenTransfers = listOf(
                        tokenTransfer(from = YIELD_POOL, to = ETH_ADDRESS, amount = "10"),
                        tokenTransfer(from = ETH_ADDRESS, to = ETH_OTHER, amount = "10"),
                        BlockBookModelFixtures.tokenTransfer(
                            from = ETH_OTHER,
                            to = ETH_ADDRESS,
                            amount = "7",
                            address = ETH_ADDRESS,
                            symbol = "DAI",
                            contract = DAI,
                            decimals = 18,
                        ),
                    ),
                )

                // Act
                val actual = detect(transaction, ethereum, ETH_ADDRESS).first

                // Assert
                assertThat(actual).isEqualTo(TxType.Swap(from = usdc("10"), to = null))
            }

        @Test
        fun `GIVEN account with no yield module WHEN withdraw from Aave paid out by a pool THEN contract call`() =
            runTest {
                // Arrange
                coEvery { yieldModuleAddressProvider.getOrFetch(any(), any()) } returns null
                val transaction = aaveWithdraw(
                    tokenTransfers = listOf(tokenTransfer(from = YIELD_POOL, to = ETH_ADDRESS, amount = "10")),
                )

                // Act
                val actual = detect(transaction, ethereum, ETH_ADDRESS).first

                // Assert
                assertThat(actual).isEqualTo(
                    TxType.ContractCall(
                        methodId = "0x69328dec",
                        methodName = "withdraw",
                        yieldWithdrawal = null,
                        transfer = transferType(usdc("10"), isOutgoing = false, counterparty = YIELD_POOL),
                    ),
                )
            }

        @Test
        fun `GIVEN account with no yield module WHEN Aave call sent a token and got a payout THEN none carried`() =
            runTest {
                // Arrange
                coEvery { yieldModuleAddressProvider.getOrFetch(any(), any()) } returns null
                val transaction = aaveWithdraw(
                    tokenTransfers = listOf(
                        tokenTransfer(from = ETH_ADDRESS, to = POOL, amount = "5"),
                        tokenTransfer(from = YIELD_POOL, to = ETH_ADDRESS, amount = "10"),
                    ),
                )

                // Act
                val actual = detect(transaction, ethereum, ETH_ADDRESS).first

                // Assert
                assertThat(actual).isEqualTo(
                    TxType.ContractCall(
                        methodId = "0x69328dec",
                        methodName = "withdraw",
                        yieldWithdrawal = null,
                        transfer = transferType(usdc("5"), isOutgoing = false, counterparty = YIELD_POOL),
                    ),
                )
            }

        private fun aaveWithdraw(tokenTransfers: List<BlockBookTransaction.TokenTransfer>) =
            BlockBookModelFixtures.transaction(
                inputs = listOf(BlockBookModelFixtures.input(ETH_ADDRESS)),
                outputs = listOf(BlockBookModelFixtures.output(POOL, value = "0")),
                tokenTransfers = tokenTransfers,
                call = BlockBookModelFixtures.call(
                    methodId = "0x69328dec",
                    methodName = "withdraw",
                    callData = "0x69328dec",
                ),
            )

        private fun callOfSomebodyElse(
            methodId: String,
            methodName: String? = null,
            tokenTransfers: List<BlockBookTransaction.TokenTransfer>,
        ) = BlockBookModelFixtures.transaction(
            inputs = listOf(BlockBookModelFixtures.input(ETH_OTHER)),
            outputs = listOf(BlockBookModelFixtures.output(CONTRACT, value = "0")),
            tokenTransfers = tokenTransfers,
            call = BlockBookModelFixtures.call(methodId = methodId, methodName = methodName, callData = methodId),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class EthereumYieldSendByCallData {

        init {
            coEvery { yieldModuleAddressProvider.getOrFetch(any(), any()) } returns YIELD_MODULE
        }

        @Test
        fun `GIVEN a failed send of the account WHEN detect THEN transfer read from the call data`() = runTest {
            // Arrange
            val transaction = failedSend(
                callData = moduleSendCalldata(CONTRACT, ETH_OTHER, amountHex = "4c4b40"),
                tokenTransfers = listOf(tokenTransfer(from = ETH_ADDRESS, to = ETH_OTHER, amount = "0")),
            )

            // Act
            val actual = detect(transaction, ethereum, ETH_ADDRESS)

            // Assert
            assertThat(actual).isEqualTo(
                transferType(usdc("5.000000"), isOutgoing = true, counterparty = ETH_OTHER.lowercase()) to
                    TxFeeType.Network(coinAmount(ethereum, BigDecimal("0.0001"))),
            )
        }

        @Test
        fun `GIVEN a failed send to the address in a call of someone else WHEN detect THEN incoming from the sender`() =
            runTest {
                // Arrange
                val transaction = failedSend(
                    callData = moduleSendCalldata(CONTRACT, ETH_ADDRESS, amountHex = "4c4b40"),
                    sender = ETH_OTHER,
                    tokenTransfers = listOf(tokenTransfer(from = ETH_OTHER, to = ETH_ADDRESS, amount = "0")),
                )

                // Act
                val actual = detect(transaction, ethereum, ETH_ADDRESS).first

                // Assert
                assertThat(actual).isEqualTo(
                    transferType(usdc("5.000000"), isOutgoing = false, counterparty = ETH_OTHER),
                )
            }

        @Test
        fun `GIVEN a failed send of the account with an unknown token WHEN detect THEN a contract call`() = runTest {
            // Arrange
            val transaction = failedSend(callData = moduleSendCalldata(CONTRACT, ETH_OTHER, amountHex = "4c4b40"))

            // Act
            val actual = detect(transaction, ethereum, ETH_ADDRESS).first

            // Assert
            assertThat(actual).isEqualTo(TxType.ContractCall(methodId = YIELD_SEND, methodName = null, transfer = null))
        }

        @Test
        fun `GIVEN a failed send between others WHEN detect THEN a contract call`() = runTest {
            // Arrange
            val transaction = failedSend(
                callData = moduleSendCalldata(CONTRACT, ETH_THIRD, amountHex = "4c4b40"),
                sender = ETH_OTHER,
                tokenTransfers = listOf(tokenTransfer(from = ETH_OTHER, to = ETH_THIRD, amount = "0")),
            )

            // Act
            val actual = detect(transaction, ethereum, ETH_ADDRESS).first

            // Assert
            assertThat(actual).isEqualTo(TxType.ContractCall(methodId = YIELD_SEND, methodName = null, transfer = null))
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a failed send whose call data does not decode WHEN detect THEN a contract call`(callData: String) =
            runTest {
                // Arrange
                val transaction = failedSend(
                    callData = callData,
                    tokenTransfers = listOf(tokenTransfer(from = ETH_ADDRESS, to = ETH_OTHER, amount = "0")),
                )

                // Act
                val actual = detect(transaction, ethereum, ETH_ADDRESS).first

                // Assert
                assertThat(actual).isEqualTo(
                    TxType.ContractCall(methodId = YIELD_SEND, methodName = null, transfer = null),
                )
            }

        private fun provideTestModels() = listOf(
            moduleSendCalldata(CONTRACT, ETH_OTHER, amountHex = "4c4b40").take(SEND_CUT_LENGTH),
            moduleSendCalldata(ZERO_ADDRESS, ETH_OTHER, amountHex = "4c4b40"),
            moduleSendCalldata(CONTRACT, ZERO_ADDRESS, amountHex = "4c4b40"),
            moduleSendCalldata(CONTRACT, ETH_OTHER, amountHex = "4c4b40") + "00",
        )

        private fun failedSend(
            callData: String,
            sender: String = ETH_ADDRESS,
            tokenTransfers: List<BlockBookTransaction.TokenTransfer> = emptyList(),
        ) = BlockBookModelFixtures.transaction(
            inputs = listOf(BlockBookModelFixtures.input(sender)),
            outputs = listOf(BlockBookModelFixtures.output(YIELD_MODULE, value = "0")),
            tokenTransfers = tokenTransfers,
            call = BlockBookModelFixtures.call(
                status = TxInfo.TransactionStatus.Failed,
                methodId = YIELD_SEND,
                callData = callData,
            ),
        )

        private fun moduleSendCalldata(token: String, destination: String, amountHex: String): String {
            val addressWords = listOf(token, destination)
                .joinToString("") { it.removePrefix("0x").padStart(WORD_HEX_LENGTH, '0') }

            return YIELD_SEND + addressWords + amountHex.padStart(WORD_HEX_LENGTH, '0')
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Statuses {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN an Ethereum call WHEN detect THEN the status of the call`(model: StatusModel) = runTest {
            // Arrange
            val transaction = BlockBookModelFixtures.transaction(
                value = "1",
                inputs = listOf(BlockBookModelFixtures.input(ETH_ADDRESS)),
                outputs = listOf(BlockBookModelFixtures.output(ETH_OTHER, value = "1")),
                call = BlockBookModelFixtures.call(status = model.callStatus),
            )

            // Act
            val actual = detectResult(transaction, ethereum, ETH_ADDRESS).status

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a Tron call WHEN detect THEN the status of the call`(model: StatusModel) = runTest {
            // Arrange
            val transaction = BlockBookModelFixtures.transaction(
                value = "3",
                inputs = listOf(BlockBookModelFixtures.input(TRON_ADDRESS)),
                outputs = listOf(BlockBookModelFixtures.output(TRON_OTHER, value = "3")),
                call = BlockBookModelFixtures.call(status = model.callStatus),
                tron = BlockBookModelFixtures.tron(contractType = "TransferContract"),
            )

            // Act
            val actual = detectResult(transaction, tron, TRON_ADDRESS).status

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        @ParameterizedTest
        @MethodSource("provideUtxoModels")
        fun `GIVEN a UTXO transaction WHEN detect THEN it is confirmed once it has a confirmation`(
            model: ConfirmationsModel,
        ) = runTest {
            // Arrange
            val transaction = BlockBookModelFixtures.transaction(
                fee = "0.0001",
                inputs = listOf(BlockBookModelFixtures.input(BTC_ADDRESS, value = "1", isOwn = true)),
                outputs = listOf(BlockBookModelFixtures.output(BTC_RECIPIENT, value = "0.9999")),
            ).copy(confirmations = model.confirmations)

            // Act
            val actual = detectResult(transaction, bitcoin, BTC_ADDRESS).status

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            StatusModel(callStatus = TxInfo.TransactionStatus.Failed, expected = TxStatus.Failed),
            StatusModel(callStatus = TxInfo.TransactionStatus.Unconfirmed, expected = TxStatus.Unconfirmed),
            StatusModel(callStatus = TxInfo.TransactionStatus.Confirmed, expected = TxStatus.Confirmed),
        )

        private fun provideUtxoModels() = listOf(
            ConfirmationsModel(confirmations = 0, expected = TxStatus.Unconfirmed),
            ConfirmationsModel(confirmations = 1, expected = TxStatus.Confirmed),
            ConfirmationsModel(confirmations = 7, expected = TxStatus.Confirmed),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class EthereumFailedCalls {

        init {
            coEvery { yieldModuleAddressProvider.getOrFetch(any(), any()) } returns YIELD_MODULE
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a failed call WHEN detect THEN the type the call names with nothing read from what moved`(
            model: FailedCallModel,
        ) = runTest {
            // Arrange
            cachedTokens.value = setOf(usdcEthereum)
            val transaction = BlockBookModelFixtures.transaction(
                value = model.value,
                inputs = listOf(BlockBookModelFixtures.input(ETH_ADDRESS)),
                outputs = listOf(BlockBookModelFixtures.output(model.to, value = model.value)),
                call = BlockBookModelFixtures.call(
                    status = TxInfo.TransactionStatus.Failed,
                    methodId = model.methodId,
                    methodName = model.methodName,
                    callData = model.callData,
                ),
            )

            // Act
            val actual = detectResult(transaction, ethereum, ETH_ADDRESS)

            // Assert
            assertThat(actual).isEqualTo(
                result(
                    type = model.expected,
                    feeType = TxFeeType.Network(coinAmount(ethereum, BigDecimal("0.0001"))),
                    status = TxStatus.Failed,
                ),
            )
        }

        private fun provideTestModels() = listOf(
            FailedCallModel(
                methodId = "0x12aa3caf",
                to = CONTRACT,
                expected = TxType.Swap(from = null, to = null),
            ),
            FailedCallModel(
                methodId = "0x9fbf10fc",
                methodName = "swap",
                to = CONTRACT,
                expected = TxType.ContractCall(methodId = "0x9fbf10fc", methodName = "swap", transfer = null),
            ),
            FailedCallModel(
                methodId = "0x095ea7b3",
                callData = "0x095ea7b3" + EVM_WORD_PREFIX + SPENDER_BODY + FIVE_USDT_WORD,
                to = CONTRACT,
                expected = TxType.Approve(
                    spender = "0x$SPENDER_BODY",
                    tokenContract = CONTRACT,
                    allowance = tokenAmount(usdcEthereum, BigDecimal("5.000000")),
                ),
            ),
            FailedCallModel(
                methodId = STAKE,
                to = POOL,
                expected = stakeType(amount = null, validatorAddress = POOL),
            ),
            FailedCallModel(
                methodId = UNSTAKE,
                to = POOL,
                expected = unstakeType(amount = null, validatorAddress = POOL),
            ),
            FailedCallModel(
                methodId = CLAIM_MERKL,
                to = DISTRIBUTOR,
                expected = incentiveClaimType(reward = null),
            ),
            FailedCallModel(
                methodId = YIELD_ENTER,
                callData = EthereumYieldSupplyEnterCallData(tokenContractAddress = CONTRACT).dataHex,
                to = YIELD_MODULE,
                expected = yieldDepositType(
                    tokenContract = CONTRACT.lowercase(),
                    amount = null,
                    moduleAddress = YIELD_MODULE,
                ),
            ),
            FailedCallModel(
                methodId = YIELD_EXIT,
                callData = EthereumYieldSupplyExitCallData(tokenContractAddress = CONTRACT).dataHex,
                to = YIELD_MODULE,
                expected = yieldExitType(
                    tokenContract = CONTRACT.lowercase(),
                    amount = null,
                    moduleAddress = YIELD_MODULE,
                ),
            ),
            FailedCallModel(
                methodId = null,
                to = ETH_OTHER,
                value = "1",
                expected = transferType(
                    amount = coinAmount(ethereum, BigDecimal("1")),
                    isOutgoing = true,
                    counterparty = ETH_OTHER,
                ),
            ),
            FailedCallModel(
                methodId = "0xa9059cbb",
                callData = transferCalldata(ETH_OTHER, FIVE_USDT_WORD),
                to = CONTRACT,
                expected = transferType(
                    amount = tokenAmount(usdcEthereum, BigDecimal("5.000000")),
                    isOutgoing = true,
                    counterparty = ETH_OTHER.lowercase(),
                ),
            ),
            FailedCallModel(
                methodId = "0xa66f42c0",
                to = CONTRACT,
                expected = TxType.ContractCall(methodId = "0xa66f42c0", methodName = null, transfer = null),
            ),
        )
    }

    @Nested
    inner class EthereumGaslessCalls {

        init {
            coEvery { yieldModuleAddressProvider.getOrFetch(any(), any()) } returns YIELD_MODULE
        }

        @Test
        fun `GIVEN gasless approve of a token WHEN detect THEN approval paid with the gasless fee`() = runTest {
            // Arrange
            val approve = "0x095ea7b3" + EVM_WORD_PREFIX + SPENDER_BODY + FIVE_USDT_WORD
            val transaction = gaslessTransaction(
                callData = gaslessCallData(listOf(CONTRACT.lowercase() to approve)),
                tokenTransfers = listOf(gaslessFee()),
            )

            // Act
            val actual = detect(transaction, ethereum, ETH_ADDRESS)

            // Assert
            assertThat(actual).isEqualTo(
                TxType.Approve(
                    spender = "0x$SPENDER_BODY",
                    tokenContract = CONTRACT.lowercase(),
                    allowance = usdc("5.000000"),
                ) to TxFeeType.Gasless(fee = usdc("0.5")),
            )
        }

        @Test
        fun `GIVEN gasless exit of the module with a pool payout WHEN detect THEN exit of the target module`() =
            runTest {
                // Arrange
                val exit = EthereumYieldSupplyExitCallData(tokenContractAddress = CONTRACT).dataHex
                val transaction = gaslessTransaction(
                    callData = gaslessCallData(listOf(YIELD_MODULE.lowercase() to exit)),
                    tokenTransfers = listOf(
                        tokenTransfer(from = YIELD_POOL, to = ETH_ADDRESS, amount = "12"),
                        gaslessFee(),
                    ),
                )

                // Act
                val actual = detect(transaction, ethereum, ETH_ADDRESS)

                // Assert
                val expected = yieldExitType(
                    tokenContract = CONTRACT.lowercase(),
                    amount = usdc("12"),
                    moduleAddress = YIELD_MODULE.lowercase(),
                )
                assertThat(actual).isEqualTo(expected to TxFeeType.Gasless(fee = usdc("0.5")))
            }

        @Test
        fun `GIVEN gasless batch of a token reactivation and an enter WHEN detect THEN deposit`() = runTest {
            // Arrange
            val module = YIELD_MODULE.lowercase()
            val reactivate = EthereumYieldSupplyReactivateTokenCallData(
                tokenContractAddress = CONTRACT,
                maxNetworkFee = Amount(value = BigDecimal("0.1"), blockchain = Blockchain.Ethereum),
            ).dataHex
            val enter = EthereumYieldSupplyEnterCallData(tokenContractAddress = CONTRACT).dataHex
            val transaction = gaslessTransaction(
                callData = gaslessCallData(listOf(module to reactivate, module to enter)),
                tokenTransfers = listOf(
                    tokenTransfer(from = ETH_ADDRESS, to = YIELD_MODULE, amount = "5"),
                    gaslessFee(),
                ),
            )

            // Act
            val actual = detect(transaction, ethereum, ETH_ADDRESS)

            // Assert
            val expected = yieldDepositType(
                tokenContract = CONTRACT.lowercase(),
                amount = usdc("5"),
                moduleAddress = module,
            )
            assertThat(actual).isEqualTo(expected to TxFeeType.Gasless(fee = usdc("0.5")))
        }

        @Test
        fun `GIVEN gasless swap of a known selector WHEN detect THEN swap of what was paid and received`() = runTest {
            // Arrange
            val transaction = gaslessTransaction(
                callData = gaslessCallData(listOf(ETH_OTHER.lowercase() to SWAP + "0".repeat(WORD_HEX_LENGTH))),
                tokenTransfers = listOf(
                    tokenTransfer(from = ETH_ADDRESS, to = ETH_OTHER, amount = "10"),
                    BlockBookModelFixtures.tokenTransfer(
                        from = ETH_OTHER,
                        to = ETH_ADDRESS,
                        amount = "7",
                        address = ETH_ADDRESS,
                        symbol = "DAI",
                        contract = DAI,
                        decimals = 18,
                    ),
                    gaslessFee(),
                ),
            )

            // Act
            val actual = detect(transaction, ethereum, ETH_ADDRESS)

            // Assert
            assertThat(actual).isEqualTo(
                TxType.Swap(
                    from = usdc("10"),
                    to = tokenAmount(ethereum.network, DAI, "DAI", 18, "USD Coin", BigDecimal("7")),
                ) to TxFeeType.Gasless(fee = usdc("0.5")),
            )
        }

        @Test
        fun `GIVEN gasless swap of an unknown selector that paid in two legs WHEN detect THEN guessed swap`() = runTest {
            // Arrange
            val transaction = gaslessTransaction(
                callData = gaslessCallData(listOf(ETH_OTHER.lowercase() to UNKNOWN_SWAP + "0".repeat(WORD_HEX_LENGTH))),
                tokenTransfers = listOf(
                    tokenTransfer(from = ETH_ADDRESS, to = ETH_OTHER, amount = "9.8"),
                    tokenTransfer(from = ETH_ADDRESS, to = POOL, amount = "0.2"),
                    BlockBookModelFixtures.tokenTransfer(
                        from = ETH_OTHER,
                        to = ETH_ADDRESS,
                        amount = "7",
                        address = ETH_ADDRESS,
                        symbol = "DAI",
                        contract = DAI,
                        decimals = 18,
                    ),
                    gaslessFee(),
                ),
            )

            // Act
            val actual = detect(transaction, ethereum, ETH_ADDRESS)

            // Assert
            assertThat(actual).isEqualTo(
                TxType.Swap(
                    from = usdc("10.0"),
                    to = tokenAmount(ethereum.network, DAI, "DAI", 18, "USD Coin", BigDecimal("7")),
                    heuristic = TxType.Swap.Heuristic(methodId = UNKNOWN_SWAP, methodName = "unknown"),
                ) to TxFeeType.Gasless(fee = usdc("0.5")),
            )
        }

        private fun gaslessFee() = tokenTransfer(from = ETH_ADDRESS, to = FEE_COLLECTOR, amount = "0.5")

        private fun gaslessTransaction(callData: String, tokenTransfers: List<BlockBookTransaction.TokenTransfer>) =
            BlockBookModelFixtures.transaction(
                inputs = listOf(BlockBookModelFixtures.input(RELAYER)),
                outputs = listOf(BlockBookModelFixtures.output(VAULT, value = "0")),
                tokenTransfers = tokenTransfers,
                call = BlockBookModelFixtures.call(methodId = callData.take(SELECTOR_LENGTH), callData = callData),
            )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class TronContracts {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a Tron contract WHEN detect THEN the type of the contract`(model: ContractModel) = runTest {
            // Arrange
            val transaction = BlockBookModelFixtures.transaction(
                inputs = listOf(BlockBookModelFixtures.input(TRON_ADDRESS)),
                outputs = listOf(BlockBookModelFixtures.output(null, value = "0")),
                call = BlockBookModelFixtures.call(),
                tron = BlockBookModelFixtures.tron(contractType = model.contractType, votes = model.votes),
            )

            // Act
            val actual = detect(transaction, tron, TRON_ADDRESS).first

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            ContractModel("FreezeBalanceContract", stakeType()),
            ContractModel("FreezeBalanceV2Contract", stakeType()),
            ContractModel("UnfreezeBalanceContract", unstakeType()),
            ContractModel("UnfreezeBalanceV2Contract", unstakeType()),
            ContractModel("WithdrawExpireUnfreezeContract", stakeWithdrawType()),
            ContractModel("WithdrawBalanceContract", claimRewardsType()),
            ContractModel(
                contractType = "VoteWitnessContract",
                votes = listOf(
                    BlockBookTransaction.Tron.Vote("TValidator1", 160),
                    BlockBookTransaction.Tron.Vote("TValidator2", 5),
                ),
                expected = voteType(
                    listOf(
                        TxType.Staking.Vote.Ballot(validatorAddress = "TValidator1", count = 160),
                        TxType.Staking.Vote.Ballot(validatorAddress = "TValidator2", count = 5),
                    ),
                ),
            ),
            ContractModel("VoteWitnessContract", voteType()),
            ContractModel("DelegateResourceContract", TxType.ContractCall(null, "DelegateResourceContract")),
            ContractModel("UnDelegateResourceContract", TxType.ContractCall(null, "UnDelegateResourceContract")),
            ContractModel("TransferAssetContract", TxType.ContractCall(null, "TransferAssetContract")),
            ContractModel("SomeNewContract", TxType.ContractCall(null, "SomeNewContract")),
            ContractModel("TransferContract", emptyTronTransfer()),
            ContractModel(null, emptyTronTransfer()),
        )

        private fun emptyTronTransfer() =
            transferType(coinAmount(tron, BigDecimal.ZERO), isOutgoing = true, counterparty = null)
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class TronStaking {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a Tron staking contract with amounts WHEN detect THEN the type carries the coin amount`(
            model: AmountModel,
        ) = runTest {
            // Arrange
            val transaction = tronTransaction(
                BlockBookModelFixtures.tron(
                    contractType = model.contractType,
                    stakeAmount = model.stakeAmount,
                    unstakeAmount = model.unstakeAmount,
                    withdrawnUnfreeze = model.withdrawnUnfreeze,
                    claimedVoteReward = model.claimedVoteReward,
                ),
            )

            // Act
            val actual = detect(transaction, tron, TRON_ADDRESS).first

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            AmountModel("FreezeBalanceContract", stakeAmount = "100", expected = stakeType(trx("100"))),
            AmountModel("FreezeBalanceV2Contract", stakeAmount = "1500.5", expected = stakeType(trx("1500.5"))),
            AmountModel(
                contractType = "FreezeBalanceV2Contract",
                unstakeAmount = "7",
                claimedVoteReward = "1",
                expected = stakeType(amount = null),
            ),
            AmountModel("UnfreezeBalanceContract", unstakeAmount = "40", expected = unstakeType(trx("40"))),
            AmountModel("UnfreezeBalanceV2Contract", unstakeAmount = "40.25", expected = unstakeType(trx("40.25"))),
            AmountModel(
                contractType = "WithdrawExpireUnfreezeContract",
                unstakeAmount = "41",
                withdrawnUnfreeze = "40",
                expected = stakeWithdrawType(trx("40")),
            ),
            AmountModel(
                contractType = "WithdrawExpireUnfreezeContract",
                unstakeAmount = "41",
                expected = stakeWithdrawType(trx("41")),
            ),
            AmountModel("WithdrawExpireUnfreezeContract", expected = stakeWithdrawType(amount = null)),
            AmountModel(
                contractType = "WithdrawBalanceContract",
                claimedVoteReward = "0.173534",
                expected = claimRewardsType(trx("0.173534")),
            ),
            AmountModel(
                contractType = "WithdrawBalanceContract",
                stakeAmount = "100",
                expected = claimRewardsType(amount = null),
            ),
        )

        @Test
        fun `GIVEN a vote for two validators WHEN detect THEN the ballots are in the order of the transaction`() =
            runTest {
                // Arrange
                val transaction = tronTransaction(
                    BlockBookModelFixtures.tron(
                        contractType = "VoteWitnessContract",
                        votes = listOf(
                            BlockBookTransaction.Tron.Vote("TValidator2", 5),
                            BlockBookTransaction.Tron.Vote("TValidator1", 160),
                        ),
                    ),
                )

                // Act
                val actual = detect(transaction, tron, TRON_ADDRESS).first

                // Assert
                assertThat(actual).isEqualTo(
                    voteType(
                        listOf(
                            TxType.Staking.Vote.Ballot(validatorAddress = "TValidator2", count = 5),
                            TxType.Staking.Vote.Ballot(validatorAddress = "TValidator1", count = 160),
                        ),
                    ),
                )
            }

        @Test
        fun `GIVEN a vote with entries that name no validator WHEN detect THEN those entries are dropped`() =
            runTest {
                // Arrange
                val transaction = tronTransaction(
                    BlockBookModelFixtures.tron(
                        contractType = "VoteWitnessContract",
                        votes = listOf(
                            BlockBookTransaction.Tron.Vote(null, 3),
                            BlockBookTransaction.Tron.Vote("TValidator1", 160),
                            BlockBookTransaction.Tron.Vote("", 2),
                            BlockBookTransaction.Tron.Vote("TValidator2", null),
                        ),
                    ),
                )

                // Act
                val actual = detect(transaction, tron, TRON_ADDRESS).first

                // Assert
                assertThat(actual).isEqualTo(
                    voteType(
                        listOf(
                            TxType.Staking.Vote.Ballot(validatorAddress = "TValidator1", count = 160),
                            TxType.Staking.Vote.Ballot(validatorAddress = "TValidator2", count = null),
                        ),
                    ),
                )
            }

        @Test
        fun `GIVEN a vote whose entries all name no validator WHEN detect THEN a vote with no ballots`() = runTest {
            // Arrange
            val transaction = tronTransaction(
                BlockBookModelFixtures.tron(
                    contractType = "VoteWitnessContract",
                    votes = listOf(BlockBookTransaction.Tron.Vote(null, 3)),
                ),
            )

            // Act
            val actual = detect(transaction, tron, TRON_ADDRESS).first

            // Assert
            assertThat(actual).isEqualTo(voteType(votes = emptyList()))
        }

        private fun tronTransaction(payload: BlockBookTransaction.Tron) = BlockBookModelFixtures.transaction(
            inputs = listOf(BlockBookModelFixtures.input(TRON_ADDRESS)),
            outputs = listOf(BlockBookModelFixtures.output(null, value = "0")),
            call = BlockBookModelFixtures.call(),
            tron = payload,
        )

        private fun trx(value: String) = coinAmount(tron, BigDecimal(value))
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class TronCalls {

        @Test
        fun `GIVEN a TRC-20 transfer by a smart contract WHEN detect THEN transfer of the token to its recipient`() =
            runTest {
                // Arrange
                val transaction = BlockBookModelFixtures.transaction(
                    inputs = listOf(BlockBookModelFixtures.input(TRON_ADDRESS)),
                    outputs = listOf(BlockBookModelFixtures.output(TRON_CONTRACT, value = "0")),
                    tokenTransfers = listOf(
                        BlockBookModelFixtures.tokenTransfer(
                            from = TRON_ADDRESS,
                            to = TRON_OTHER,
                            amount = "5",
                            address = TRON_ADDRESS,
                        ),
                    ),
                    call = BlockBookModelFixtures.call(methodId = "0xa9059cbb"),
                    tron = BlockBookModelFixtures.tron(contractType = "TriggerSmartContract", totalFee = "6.7735"),
                )

                // Act
                val actual = detect(transaction, tron, TRON_ADDRESS)

                // Assert
                assertThat(actual).isEqualTo(
                    transferType(usdc(tron, "5"), isOutgoing = true, counterparty = TRON_OTHER) to
                        TxFeeType.Network(coinAmount(tron, BigDecimal("6.7735"))),
                )
            }

        @Test
        fun `GIVEN a TRC-20 transfer to the gasless fee collector WHEN detect THEN a fee payment in that token`() =
            runTest {
                // Arrange
                val transaction = tronTransfer(from = TRON_ADDRESS, to = TRON_COLLECTOR, sender = TRON_ADDRESS)

                // Act
                val actual = detect(transaction, tron, TRON_ADDRESS)

                // Assert
                assertThat(actual).isEqualTo(TxType.FeePayment to TxFeeType.Gasless(fee = usdc(tron, "3.920872")))
            }

        @Test
        fun `GIVEN a TRC-20 transfer to the collector in a call of someone else WHEN detect THEN no fee payment`() =
            runTest {
                // Arrange
                val transaction = tronTransfer(from = TRON_ADDRESS, to = TRON_COLLECTOR, sender = TRON_OTHER)

                // Act
                val actual = detect(transaction, tron, TRON_ADDRESS)

                // Assert
                assertThat(actual.first).isNotEqualTo(TxType.FeePayment)
                assertThat(actual.second).isNotInstanceOf(TxFeeType.Gasless::class.java)
            }

        @Test
        fun `GIVEN a TRC-20 transfer to the collector and to someone else WHEN detect THEN no fee payment`() = runTest {
            // Arrange
            val transaction = BlockBookModelFixtures.transaction(
                inputs = listOf(BlockBookModelFixtures.input(TRON_ADDRESS)),
                outputs = listOf(BlockBookModelFixtures.output(TRON_CONTRACT, value = "0")),
                tokenTransfers = listOf(
                    BlockBookModelFixtures.tokenTransfer(TRON_ADDRESS, TRON_COLLECTOR, "1", address = TRON_ADDRESS),
                    BlockBookModelFixtures.tokenTransfer(TRON_ADDRESS, TRON_OTHER, "5", address = TRON_ADDRESS),
                ),
                call = BlockBookModelFixtures.call(methodId = "0xa9059cbb"),
                tron = BlockBookModelFixtures.tron(contractType = "TriggerSmartContract"),
            )

            // Act
            val actual = detect(transaction, tron, TRON_ADDRESS).first

            // Assert
            assertThat(actual).isNotEqualTo(TxType.FeePayment)
        }

        @Test
        fun `GIVEN a Tron call of a method nobody names that paid TRX, got a speck back and received a token WHEN detect THEN swap`() =
            runTest {
                // Arrange
                val transaction = BlockBookModelFixtures.transaction(
                    value = "5",
                    inputs = listOf(BlockBookModelFixtures.input(TRON_ADDRESS)),
                    outputs = listOf(BlockBookModelFixtures.output(TRON_SPENDER, value = "5")),
                    tokenTransfers = listOf(
                        BlockBookModelFixtures.tokenTransfer(
                            from = TRON_SPENDER,
                            to = TRON_ADDRESS,
                            amount = "1.559331",
                            address = TRON_ADDRESS,
                        ),
                    ),
                    internalTransfers = listOf(
                        BlockBookModelFixtures.internalTransfer(
                            from = TRON_SPENDER,
                            to = TRON_ADDRESS,
                            amount = "0.000005",
                            address = TRON_ADDRESS,
                        ),
                    ),
                    call = BlockBookModelFixtures.call(methodId = "0x736eac0b"),
                    tron = BlockBookModelFixtures.tron(contractType = "TriggerSmartContract", totalFee = "40.6473"),
                )

                // Act
                val actual = detect(transaction, tron, TRON_ADDRESS)

                // Assert
                assertThat(actual).isEqualTo(
                    TxType.Swap(
                        from = coinAmount(tron, BigDecimal("4.999995")),
                        to = usdc(tron, "1.559331"),
                        heuristic = TxType.Swap.Heuristic(methodId = "0x736eac0b", methodName = "unknown"),
                    ) to TxFeeType.Network(coinAmount(tron, BigDecimal("40.6473"))),
                )
            }

        @Test
        fun `GIVEN a TRC-20 transfer received by a call of someone else WHEN detect THEN transfer from the sender`() =
            runTest {
                // Arrange
                val transaction = BlockBookModelFixtures.transaction(
                    inputs = listOf(BlockBookModelFixtures.input(TRON_OTHER)),
                    outputs = listOf(BlockBookModelFixtures.output(TRON_CONTRACT, value = "0")),
                    tokenTransfers = listOf(
                        BlockBookModelFixtures.tokenTransfer(
                            from = TRON_OTHER,
                            to = TRON_ADDRESS,
                            amount = "5",
                            address = TRON_ADDRESS,
                        ),
                    ),
                    call = BlockBookModelFixtures.call(methodId = "0xa9059cbb"),
                    tron = BlockBookModelFixtures.tron(contractType = "TriggerSmartContract", totalFee = "6.7735"),
                )

                // Act
                val actual = detect(transaction, tron, TRON_ADDRESS)

                // Assert
                assertThat(actual).isEqualTo(
                    transferType(usdc(tron, "5"), isOutgoing = false, counterparty = TRON_OTHER) to TxFeeType.None,
                )
            }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a TRC-20 approval WHEN detect THEN the spender is a Tron address and the allowance is read`(
            model: ApprovalModel,
        ) = runTest {
            // Arrange
            cachedTokens.value = model.cachedTokens(usdt)
            val transaction = tronApproval(model.callData)

            // Act
            val actual = detect(transaction, tron, TRON_ADDRESS).first

            // Assert
            assertThat(actual).isEqualTo(
                TxType.Approve(
                    spender = TRON_SPENDER,
                    tokenContract = TRON_CONTRACT,
                    allowance = model.allowance(usdt),
                ),
            )
        }

        private fun provideTestModels() = listOf(
            ApprovalModel(approveCalldata(TRON_WORD_PREFIX, FIVE_USDT_WORD), amount = BigDecimal("5.000000")),
            ApprovalModel(approveCalldata(EVM_WORD_PREFIX, FIVE_USDT_WORD), amount = BigDecimal("5.000000")),
            ApprovalModel(approveCalldata(TRON_WORD_PREFIX, UNLIMITED_WORD), amount = null),
            ApprovalModel(approveCalldata(TRON_WORD_PREFIX, ZERO_WORD), amount = BigDecimal("0.000000")),
            ApprovalModel(
                callData = approveCalldata(TRON_WORD_PREFIX, FIVE_USDT_WORD),
                amount = BigDecimal("5.000000"),
                isTokenKnown = false,
            ),
        )

        @Test
        fun `GIVEN a TRC-20 approval with calldata that is no approval WHEN detect THEN a contract call`() = runTest {
            // Arrange
            val transaction = tronApproval("0x095ea7b3" + "0".repeat(10))

            // Act
            val actual = detect(transaction, tron, TRON_ADDRESS).first

            // Assert
            assertThat(actual).isEqualTo(TxType.ContractCall(methodId = "0x095ea7b3", methodName = null))
        }

        private fun tronTransfer(from: String, to: String, sender: String) = BlockBookModelFixtures.transaction(
            inputs = listOf(BlockBookModelFixtures.input(sender)),
            outputs = listOf(BlockBookModelFixtures.output(TRON_CONTRACT, value = "0")),
            tokenTransfers = listOf(
                BlockBookModelFixtures.tokenTransfer(from = from, to = to, amount = "3.920872", address = TRON_ADDRESS),
            ),
            call = BlockBookModelFixtures.call(methodId = "0xa9059cbb"),
            tron = BlockBookModelFixtures.tron(contractType = "TriggerSmartContract"),
        )

        private fun tronApproval(callData: String) = BlockBookModelFixtures.transaction(
            inputs = listOf(BlockBookModelFixtures.input(TRON_ADDRESS)),
            outputs = listOf(BlockBookModelFixtures.output(TRON_CONTRACT, value = "0")),
            call = BlockBookModelFixtures.call(methodId = "0x095ea7b3", callData = callData),
            tron = BlockBookModelFixtures.tron(contractType = "TriggerSmartContract", totalFee = "6.7735"),
        )

        private fun approveCalldata(spenderWordPrefix: String, amountWord: String) =
            "0x095ea7b3" + spenderWordPrefix + SPENDER_BODY + amountWord

        @Test
        fun `GIVEN an outgoing Tron transfer that cost no fee WHEN detect THEN the network fee is zero`() = runTest {
            // Arrange
            val transaction = BlockBookModelFixtures.transaction(
                value = "3",
                fee = "0",
                inputs = listOf(BlockBookModelFixtures.input(TRON_ADDRESS)),
                outputs = listOf(BlockBookModelFixtures.output(TRON_OTHER, value = "3")),
                call = BlockBookModelFixtures.call(),
                tron = BlockBookModelFixtures.tron(contractType = "TransferContract"),
            )

            // Act
            val actual = detect(transaction, tron, TRON_ADDRESS)

            // Assert
            assertThat(actual).isEqualTo(
                transferType(coinAmount(tron, BigDecimal("3")), isOutgoing = true, counterparty = TRON_OTHER) to
                    TxFeeType.Network(coinAmount(tron, BigDecimal("0"))),
            )
        }

        @Test
        fun `GIVEN a Tron transfer received WHEN detect THEN there is no fee`() = runTest {
            // Arrange
            val transaction = BlockBookModelFixtures.transaction(
                value = "3",
                inputs = listOf(BlockBookModelFixtures.input(TRON_OTHER)),
                outputs = listOf(BlockBookModelFixtures.output(TRON_ADDRESS, value = "3")),
                call = BlockBookModelFixtures.call(),
                tron = BlockBookModelFixtures.tron(contractType = "TransferContract"),
            )

            // Act
            val actual = detect(transaction, tron, TRON_ADDRESS)

            // Assert
            assertThat(actual).isEqualTo(
                transferType(coinAmount(tron, BigDecimal("3")), isOutgoing = false, counterparty = TRON_OTHER) to
                    TxFeeType.None,
            )
        }
    }

    @Nested
    inner class Utxo {

        @Test
        fun `GIVEN bitcoin sent with change WHEN detect THEN transfer of what went out and the network fee`() =
            runTest {
                // Arrange
                val transaction = BlockBookModelFixtures.transaction(
                    fee = "0.0001",
                    inputs = listOf(BlockBookModelFixtures.input(BTC_ADDRESS, value = "1", isOwn = true)),
                    outputs = listOf(
                        BlockBookModelFixtures.output(BTC_RECIPIENT, value = "0.3", n = 0),
                        BlockBookModelFixtures.output(BTC_ADDRESS, value = "0.6999", isOwn = true, n = 1),
                    ),
                )

                // Act
                val actual = detect(transaction, bitcoin, BTC_ADDRESS)

                // Assert
                assertThat(actual).isEqualTo(
                    transferType(
                        amount = coinAmount(bitcoin, BigDecimal("0.3000")),
                        isOutgoing = true,
                        counterparty = BTC_RECIPIENT,
                    ) to TxFeeType.Network(coinAmount(bitcoin, BigDecimal("0.0001"))),
                )
            }

        @Test
        fun `GIVEN bitcoin received WHEN detect THEN transfer from its one sender with no fee`() = runTest {
            // Arrange
            val transaction = BlockBookModelFixtures.transaction(
                inputs = listOf(BlockBookModelFixtures.input(BTC_SENDER, value = "1")),
                outputs = listOf(BlockBookModelFixtures.output(BTC_ADDRESS, value = "0.9999", isOwn = true)),
            )

            // Act
            val actual = detect(transaction, bitcoin, BTC_ADDRESS)

            // Assert
            assertThat(actual).isEqualTo(
                transferType(
                    amount = coinAmount(bitcoin, BigDecimal("0.9999")),
                    isOutgoing = false,
                    counterparty = BTC_SENDER,
                ) to TxFeeType.None,
            )
        }

        @Test
        fun `GIVEN bitcoin sent to two addresses WHEN detect THEN transfer of both with no counterparty`() = runTest {
            // Arrange
            val transaction = BlockBookModelFixtures.transaction(
                fee = "0.0001",
                inputs = listOf(BlockBookModelFixtures.input(BTC_ADDRESS, value = "1", isOwn = true)),
                outputs = listOf(
                    BlockBookModelFixtures.output(BTC_RECIPIENT, value = "0.3", n = 0),
                    BlockBookModelFixtures.output(BTC_SECOND_RECIPIENT, value = "0.2", n = 1),
                    BlockBookModelFixtures.output(BTC_ADDRESS, value = "0.4999", isOwn = true, n = 2),
                ),
            )

            // Act
            val actual = detect(transaction, bitcoin, BTC_ADDRESS).first

            // Assert
            assertThat(actual).isEqualTo(
                transferType(coinAmount(bitcoin, BigDecimal("0.5000")), isOutgoing = true, counterparty = null),
            )
        }

        @Test
        fun `GIVEN bitcoin received from two addresses WHEN detect THEN transfer with no counterparty`() = runTest {
            // Arrange
            val transaction = BlockBookModelFixtures.transaction(
                inputs = listOf(
                    BlockBookModelFixtures.input(BTC_SENDER, value = "0.6", n = 0),
                    BlockBookModelFixtures.input(BTC_SECOND_SENDER, value = "0.4", n = 1),
                ),
                outputs = listOf(BlockBookModelFixtures.output(BTC_ADDRESS, value = "0.9999", isOwn = true)),
            )

            // Act
            val actual = detect(transaction, bitcoin, BTC_ADDRESS).first

            // Assert
            assertThat(actual).isEqualTo(
                transferType(coinAmount(bitcoin, BigDecimal("0.9999")), isOutgoing = false, counterparty = null),
            )
        }

        @Test
        fun `GIVEN bitcoin that came from no input WHEN detect THEN transfer with no counterparty`() = runTest {
            // Arrange
            val transaction = BlockBookModelFixtures.transaction(
                outputs = listOf(BlockBookModelFixtures.output(BTC_ADDRESS, value = "6.25", isOwn = true)),
            )

            // Act
            val actual = detect(transaction, bitcoin, BTC_ADDRESS).first

            // Assert
            assertThat(actual).isEqualTo(
                transferType(coinAmount(bitcoin, BigDecimal("6.25")), isOutgoing = false, counterparty = null),
            )
        }

        @Test
        fun `GIVEN bitcoin funded with others and sent to two addresses WHEN detect THEN our share goes out`() =
            runTest {
                // Arrange
                val transaction = BlockBookModelFixtures.transaction(
                    fee = "0.00000558",
                    inputs = listOf(
                        BlockBookModelFixtures.input(BTC_ADDRESS, value = "0.00003831", isOwn = true, n = 0),
                        BlockBookModelFixtures.input(BTC_SENDER, value = "0.00028412", n = 1),
                    ),
                    outputs = listOf(
                        BlockBookModelFixtures.output(BTC_RECIPIENT, value = "0.00030000", n = 0),
                        BlockBookModelFixtures.output(BTC_SECOND_RECIPIENT, value = "0.00001685", n = 1),
                    ),
                )

                // Act
                val actual = detect(transaction, bitcoin, BTC_ADDRESS)

                // Assert
                assertThat(actual).isEqualTo(
                    transferType(
                        amount = coinAmount(bitcoin, BigDecimal("0.00003831")),
                        isOutgoing = true,
                        counterparty = null,
                    ) to TxFeeType.None,
                )
            }

        @Test
        fun `GIVEN bitcoin funded together with others where the address got back more WHEN detect THEN it gained`() =
            runTest {
                // Arrange
                val transaction = BlockBookModelFixtures.transaction(
                    fee = "0.00000578",
                    inputs = listOf(
                        BlockBookModelFixtures.input(BTC_ADDRESS, value = "0.00001007", isOwn = true, n = 0),
                        BlockBookModelFixtures.input(BTC_SENDER, value = "0.00062643", n = 1),
                    ),
                    outputs = listOf(
                        BlockBookModelFixtures.output(BTC_ADDRESS, value = "0.00001072", isOwn = true, n = 0),
                        BlockBookModelFixtures.output(BTC_RECIPIENT, value = "0.00062000", n = 1),
                    ),
                )

                // Act
                val actual = detect(transaction, bitcoin, BTC_ADDRESS)

                // Assert
                assertThat(actual).isEqualTo(
                    transferType(
                        amount = coinAmount(bitcoin, BigDecimal("0.00000065")),
                        isOutgoing = false,
                        counterparty = BTC_SENDER,
                    ) to TxFeeType.None,
                )
            }

        @Test
        fun `GIVEN bitcoin where the own input came back exactly in a shared transaction WHEN detect THEN net zero`() =
            runTest {
                // Arrange
                val transaction = BlockBookModelFixtures.transaction(
                    fee = "0.00010000",
                    inputs = listOf(
                        BlockBookModelFixtures.input(BTC_ADDRESS, value = "0.00100000", isOwn = true, n = 0),
                        BlockBookModelFixtures.input(BTC_SENDER, value = "0.00200000", n = 1),
                    ),
                    outputs = listOf(
                        BlockBookModelFixtures.output(BTC_ADDRESS, value = "0.00100000", isOwn = true, n = 0),
                        BlockBookModelFixtures.output(BTC_RECIPIENT, value = "0.00190000", n = 1),
                    ),
                )

                // Act
                val actual = detect(transaction, bitcoin, BTC_ADDRESS)

                // Assert
                assertThat(actual).isEqualTo(
                    transferType(
                        amount = coinAmount(bitcoin, BigDecimal("0.00000000")),
                        isOutgoing = true,
                        counterparty = BTC_RECIPIENT,
                    ) to TxFeeType.None,
                )
            }

        @Test
        fun `GIVEN bitcoin that all went back to the address WHEN detect THEN transfer of nothing to the address`() =
            runTest {
                // Arrange
                val transaction = BlockBookModelFixtures.transaction(
                    fee = "0.0001",
                    inputs = listOf(BlockBookModelFixtures.input(BTC_ADDRESS, value = "1", isOwn = true)),
                    outputs = listOf(BlockBookModelFixtures.output(BTC_ADDRESS, value = "0.9999", isOwn = true)),
                )

                // Act
                val actual = detect(transaction, bitcoin, BTC_ADDRESS).first

                // Assert
                assertThat(actual).isEqualTo(
                    transferType(
                        amount = coinAmount(bitcoin, BigDecimal("0.0000")),
                        isOutgoing = true,
                        counterparty = BTC_ADDRESS,
                    ),
                )
            }
    }

    data class StatusModel(val callStatus: TxInfo.TransactionStatus, val expected: TxStatus)

    data class ConfirmationsModel(val confirmations: Int, val expected: TxStatus)

    data class FailedCallModel(
        val methodId: String?,
        val to: String,
        val expected: TxType,
        val methodName: String? = null,
        val callData: String? = null,
        val value: String = "0",
    )

    data class ContractModel(
        val contractType: String?,
        val expected: TxType,
        val votes: List<BlockBookTransaction.Tron.Vote> = emptyList(),
    )

    data class AmountModel(
        val contractType: String,
        val expected: TxType,
        val stakeAmount: String? = null,
        val unstakeAmount: String? = null,
        val withdrawnUnfreeze: String? = null,
        val claimedVoteReward: String? = null,
    )

    /** The allowance read in USDT when the token is cached, `null` when nobody knows it */
    data class ApprovalModel(
        val callData: String,
        val amount: BigDecimal?,
        val isTokenKnown: Boolean = true,
    ) {

        fun cachedTokens(token: CryptoCurrency.Token): Set<CryptoCurrency.Token> =
            if (isTokenKnown) setOf(token) else emptySet()

        fun allowance(token: CryptoCurrency.Token) = if (isTokenKnown) tokenAmount(token, amount) else null
    }

    private companion object {
        const val TRON_CONTRACT = "TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t"
        const val SPENDER_BODY = "c6594cd50c39ba5f23538fdc3b8492c95edb6fe1"
        const val TRON_SPENDER = "TU3ymitEKCWQFtASkEeHaPb8NfZcJtCHLt"
        val TRON_WORD_PREFIX = "0".repeat(22) + "41"
        val EVM_WORD_PREFIX = "0".repeat(24)
        val FIVE_USDT_WORD = "0".repeat(58) + "4c4b40"
        val UNLIMITED_WORD = "f".repeat(64)
        val ZERO_WORD = "0".repeat(64)
        const val ETH_ADDRESS = "0x35D71a34c30f618B333786Af4316c19161b261d2"
        const val BTC_SECOND_RECIPIENT = "bc1qsecondrecipient0000000000000000000"
        const val BTC_SECOND_SENDER = "bc1qsecondsender00000000000000000000000"
        const val ETH_THIRD = "0x3333333333333333333333333333333333333333"
        const val ETH_OTHER = "0x91Df2cFD281f523CB2e95D3617C2705E5EA0aFD7"
        const val CONTRACT = "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48"
        const val DAI = "0x6B175474E89094C44Da98b954EedeAC495271d0F"
        const val POOL = "0x5E8422345238F34275888049021821E8E08CAa1f"
        const val VAULT = "0xe6d8d8aC54461b1C5eD15740EEe322043F696C08"
        const val DISTRIBUTOR = "0x3Ef3D8bA38EBe18DB133cEc108f4D14CE00Dd9Ae"
        const val STAKE = "0xe4457a8a"
        const val UNSTAKE = "0xe570b78b"
        const val WITHDRAW_STAKE = "0xaad3ec96"
        const val CLAIM_REWARDS = "0xc7b8981c"
        const val RESTAKE = "0x59491871"
        const val CLAIM_MERKL = "0xb4701e3e"
        const val MULTICALL = "0xac9650d8"
        const val ENTER_EXIT_QUEUE = "0x8ceab9aa"
        const val CLAIM_EXITED_ASSETS = "0x8697d2c2"
        const val YIELD_MODULE = "0x45A1169E6b80153B3606C23a3E9515A2dE7976b3"
        const val SELECTOR_LENGTH = 10
        const val ZERO_ADDRESS = "0x0000000000000000000000000000000000000000"
        const val WORD_HEX_LENGTH = 64
        const val SEND_CUT_LENGTH = SELECTOR_LENGTH + WORD_HEX_LENGTH * 2 + 10
        const val YIELD_POOL = "0xA4D94019934D8333Ef880ABFFbF2FDd611C762BD"
        const val SWAP = "0x12aa3caf"
        const val YIELD_ENTER = "0x79be55f7"
        const val YIELD_ENTER_NATIVE = "0x0921ecd4"
        const val YIELD_TOP_UP = "0xb9de6a93"
        const val YIELD_EXIT = "0xc65e6dcf"
        const val YIELD_EXIT_NATIVE = "0x4423380d"
        const val YIELD_SEND = "0x0779afe6"
        const val FEE_COLLECTOR = "0x1111111111111111111111111111111111111111"
        const val TRON_COLLECTOR = "TSWsmaEDgWaE2VsP9tCBGh5GbBRbrdHSuZ"
        const val RELAYER = "0x2222222222222222222222222222222222222222"
        const val TOP_UP_CONTRACT = "0x4fF6178B58a51Cb74E50254ED1e9ebd4F28Eb2C0"
        const val UNKNOWN_SWAP = "0x9be111d1"
        val USER_WALLET_ID = UserWalletId("0123456789abcdef")
    }
}