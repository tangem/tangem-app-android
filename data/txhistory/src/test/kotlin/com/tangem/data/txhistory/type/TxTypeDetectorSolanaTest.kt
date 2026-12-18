package com.tangem.data.txhistory.type

import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchainsdk.utils.ExcludedBlockchains
import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.tangem.data.txhistory.solana.SolanaModelFixtures
import com.tangem.data.txhistory.solana.SolanaModelFixtures.BSOL_MINT
import com.tangem.data.txhistory.solana.SolanaModelFixtures.JUPITER
import com.tangem.data.txhistory.solana.SolanaModelFixtures.OTHER
import com.tangem.data.txhistory.solana.SolanaModelFixtures.OTHER_STAKE_ACCOUNT
import com.tangem.data.txhistory.solana.SolanaModelFixtures.OTHER_USDC
import com.tangem.data.txhistory.solana.SolanaModelFixtures.RENT
import com.tangem.data.txhistory.solana.SolanaModelFixtures.STAKE_ACCOUNT
import com.tangem.data.txhistory.solana.SolanaModelFixtures.UNKNOWN_PROGRAM
import com.tangem.data.txhistory.solana.SolanaModelFixtures.USDC_MINT
import com.tangem.data.txhistory.solana.SolanaModelFixtures.VOTE_ACCOUNT
import com.tangem.data.txhistory.solana.SolanaModelFixtures.WALLET
import com.tangem.data.txhistory.solana.SolanaModelFixtures.WALLET_BSOL
import com.tangem.data.txhistory.solana.SolanaModelFixtures.WALLET_USDC
import com.tangem.data.txhistory.solana.SolanaModelFixtures.account
import com.tangem.data.txhistory.solana.SolanaModelFixtures.instruction
import com.tangem.data.txhistory.solana.SolanaModelFixtures.sol
import com.tangem.data.txhistory.solana.SolanaModelFixtures.stake
import com.tangem.data.txhistory.solana.SolanaModelFixtures.tokenBalance
import com.tangem.data.txhistory.solana.SolanaModelFixtures.transaction
import com.tangem.data.txhistory.solana.converter.SolanaPrograms
import com.tangem.domain.express.models.ExpressAsset
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.transaction.GaslessTransactionRepository
import com.tangem.domain.txhistory.models.SolanaTransaction
import com.tangem.domain.txhistory.models.type.TxFeeType
import com.tangem.domain.txhistory.models.type.TxStatus
import com.tangem.domain.txhistory.models.type.TxType
import com.tangem.domain.txhistory.repository.TokenInfoRepository
import com.tangem.domain.yield.supply.YieldModuleAddressProvider
import com.tangem.test.core.ProvideTestModels
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal

internal class TxTypeDetectorSolanaTest {

    private val factory = MockCryptoCurrencyFactory()
    private val solana = factory.createCoin(Blockchain.Solana)
    private val usdc = factory.createToken(Blockchain.Solana, contractAddress = USDC_MINT, symbol = "USDC", decimals = 6)

    private val gaslessTransactionRepository: GaslessTransactionRepository = mockk()
    private val yieldModuleAddressProvider: YieldModuleAddressProvider = mockk()
    private val tokenInfoRepository: TokenInfoRepository = mockk(relaxUnitFun = true)

    init {
        every { tokenInfoRepository.observeCachedTokensForNetwork(any(), any()) } returns
            MutableStateFlow<Set<CryptoCurrency.Token>>(setOf(usdc))
    }

    private suspend fun TestScope.detect(transaction: SolanaTransaction): Pair<TxType, TxFeeType> =
        detectResult(transaction).typeAndFee

    private suspend fun TestScope.detectResult(transaction: SolanaTransaction): TxTypeResult {
        val detector = TxTypeDetector(
            context = TxTypeContext(address = WALLET, coin = solana, userWalletId = USER_WALLET_ID, scope = backgroundScope),
            gaslessTransactionRepository = gaslessTransactionRepository,
            jointRefundReceiverProvider = refundReceiverProvider(OTHER),
            yieldModuleAddressProvider = yieldModuleAddressProvider,
            tokenInfoRepository = tokenInfoRepository,
            excludedBlockchains = ExcludedBlockchains(),
            networkReserveProvider = networkReserveProvider(),
        )
        runCurrent()

        return detector.detect(transaction)
    }

    @Nested
    inner class Transfers {

        @Test
        fun `GIVEN SOL sent WHEN detect THEN transfer paid with the network fee`() = runTest {
            // Act
            val actual = detect(SolanaModelFixtures.solSent())

            // Assert
            assertThat(actual).isEqualTo(
                transferType(coinAmount(sol("0.5")), isOutgoing = true, counterparty = OTHER) to
                    TxFeeType.Network(coinAmount(sol("0.000005"))),
            )
        }

        @Test
        fun `GIVEN SOL received in a transaction of someone else WHEN detect THEN transfer with no fee`() = runTest {
            // Arrange
            val tx = transaction(
                accounts = listOf(
                    account(0, OTHER, pre = "2", post = "1.499995", isSigner = true),
                    account(1, WALLET, pre = "1", post = "1.5"),
                ),
                instructions = listOf(SolanaModelFixtures.systemTransfer(OTHER, WALLET, 500_000_000)),
            )

            // Act
            val actual = detect(tx)

            // Assert
            assertThat(actual).isEqualTo(
                transferType(coinAmount(sol("0.5")), isOutgoing = false, counterparty = OTHER) to TxFeeType.None,
            )
        }

        @Test
        fun `GIVEN a token sent WHEN detect THEN transfer paid with the network fee`() = runTest {
            // Arrange
            val tx = transaction(
                accounts = listOf(
                    account(0, WALLET, pre = "1", post = "0.999995", isSigner = true),
                    account(1, WALLET_USDC, pre = RENT, post = RENT),
                    account(2, OTHER_USDC, pre = RENT, post = RENT),
                ),
                instructions = listOf(
                    SolanaModelFixtures.computeBudget(),
                    SolanaModelFixtures.tokenTransfer(WALLET_USDC, OTHER_USDC, WALLET),
                ),
                pre = listOf(tokenBalance(1, USDC_MINT, WALLET, "10.000000")),
                post = listOf(tokenBalance(1, USDC_MINT, WALLET, "4.000000")),
            )

            // Act
            val actual = detect(tx)

            // Assert
            assertThat(actual).isEqualTo(
                transferType(tokenAmount(usdc, BigDecimal("6.000000")), isOutgoing = true, counterparty = OTHER_USDC) to
                    TxFeeType.Network(coinAmount(sol("0.000005"))),
            )
        }

        @Test
        fun `GIVEN a token received into an account the transaction does not name the wallet of WHEN detect THEN transfer with no fee`() =
            runTest {
                // Arrange
                val tx = transaction(
                    accounts = listOf(
                        account(0, OTHER, pre = "1", post = "0.999995", isSigner = true),
                        account(1, WALLET_USDC, pre = RENT, post = RENT),
                    ),
                    instructions = listOf(SolanaModelFixtures.tokenTransfer(OTHER_USDC, WALLET_USDC, OTHER)),
                    pre = listOf(tokenBalance(1, USDC_MINT, WALLET, "1.000000")),
                    post = listOf(tokenBalance(1, USDC_MINT, WALLET, "22.000000")),
                )

                // Act
                val actual = detect(tx)

                // Assert
                assertThat(actual).isEqualTo(
                    transferType(
                        amount = tokenAmount(usdc, BigDecimal("21.000000")),
                        isOutgoing = false,
                        counterparty = OTHER_USDC,
                    ) to TxFeeType.None,
                )
            }

        @Test
        fun `GIVEN a transfer of the wallet that someone else paid the fee of WHEN detect THEN transfer with no fee`() =
            runTest {
                // Arrange
                val tx = transaction(
                    accounts = listOf(
                        account(0, OTHER, pre = "2", post = "1.999995", isSigner = true),
                        account(1, WALLET, pre = "1", post = "0.5", isSigner = true),
                        account(2, OTHER_USDC, pre = "0", post = "0.5"),
                    ),
                    instructions = listOf(SolanaModelFixtures.systemTransfer(WALLET, OTHER_USDC, 500_000_000)),
                )

                // Act
                val actual = detect(tx)

                // Assert
                assertThat(actual).isEqualTo(
                    transferType(coinAmount(sol("0.5")), isOutgoing = true, counterparty = OTHER_USDC) to
                        TxFeeType.None,
                )
            }

        @Test
        fun `GIVEN a transaction of someone else that moved nothing for the wallet WHEN detect THEN a contract call named after the program`() =
            runTest {
                // Arrange
                val tx = transaction(
                    accounts = listOf(account(0, OTHER, pre = "2", post = "1.999995", isSigner = true)),
                    instructions = listOf(instruction(JUPITER)),
                )

                // Act
                val actual = detect(tx)

                // Assert
                assertThat(actual).isEqualTo(TxType.ContractCall(methodId = null, methodName = "Jupiter") to TxFeeType.None)
            }

        @Test
        fun `GIVEN SOL sent to two addresses WHEN detect THEN transfer of both with no counterparty`() = runTest {
            // Arrange
            val tx = transaction(
                accounts = listOf(
                    account(0, WALLET, pre = "1", post = "0.299995", isSigner = true),
                    account(1, OTHER, pre = "0", post = "0.5"),
                    account(2, OTHER_USDC, pre = "0", post = "0.2"),
                ),
                instructions = listOf(
                    SolanaModelFixtures.systemTransfer(WALLET, OTHER, 500_000_000),
                    SolanaModelFixtures.systemTransfer(WALLET, OTHER_USDC, 200_000_000),
                ),
            )

            // Act
            val actual = detect(tx)

            // Assert
            assertThat(actual).isEqualTo(
                transferType(coinAmount(sol("0.7")), isOutgoing = true, counterparty = null) to
                    TxFeeType.Network(coinAmount(sol("0.000005"))),
            )
        }

        @Test
        fun `GIVEN a SOL transfer that failed WHEN detect THEN a contract call named after the instruction`() =
            runTest {
                // Arrange
                val tx = transaction(
                    accounts = listOf(account(0, WALLET, pre = "1", post = "0.999995", isSigner = true)),
                    instructions = listOf(SolanaModelFixtures.systemTransfer(WALLET, OTHER, 500_000_000)),
                    error = """{"InstructionError":[0,"Custom"]}""",
                )

                // Act
                val actual = detect(tx)

                // Assert
                assertThat(actual).isEqualTo(
                    TxType.ContractCall(methodId = null, methodName = "system:transfer", transfer = null) to
                        TxFeeType.Network(coinAmount(sol("0.000005"))),
                )
            }

        @Test
        fun `GIVEN SOL sent and a token received by transfers WHEN detect THEN a contract call and no transfer`() =
            runTest {
                // Arrange
                val tx = transaction(
                    accounts = listOf(
                        account(0, WALLET, pre = "1", post = "0.499995", isSigner = true),
                        account(1, OTHER, pre = "0", post = "0.5"),
                        account(2, WALLET_USDC, pre = RENT, post = RENT),
                    ),
                    instructions = listOf(
                        SolanaModelFixtures.systemTransfer(WALLET, OTHER, 500_000_000),
                        SolanaModelFixtures.tokenTransfer(OTHER_USDC, WALLET_USDC, OTHER),
                    ),
                    pre = listOf(tokenBalance(2, USDC_MINT, WALLET, "0.000000")),
                    post = listOf(tokenBalance(2, USDC_MINT, WALLET, "5.000000")),
                )

                // Act
                val actual = detect(tx).first

                // Assert
                assertThat(actual).isEqualTo(
                    TxType.ContractCall(methodId = null, methodName = "system:transfer", transfer = null),
                )
            }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Statuses {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a transaction WHEN detect THEN it is failed when it carries an error`(model: StatusModel) =
            runTest {
                // Act
                val actual = detectResult(model.transaction).status

                // Assert
                assertThat(actual).isEqualTo(model.expected)
            }

        private fun provideTestModels() = listOf(
            StatusModel(transaction = SolanaModelFixtures.solSent(), expected = TxStatus.Confirmed),
            StatusModel(transaction = failedTransfer(), expected = TxStatus.Failed),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class FailedTransactions {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a failed transaction WHEN detect THEN the type it names and the failed status`(
            model: FailedModel,
        ) = runTest {
            // Act
            val actual = detectResult(model.transaction)

            // Assert
            assertThat(actual).isEqualTo(
                result(model.expected, TxFeeType.Network(coinAmount(sol("0.000005"))), TxStatus.Failed),
            )
        }

        private fun provideTestModels() = listOf(
            FailedModel(
                transaction = failedTransfer(),
                expected = TxType.ContractCall(methodId = null, methodName = "system:transfer", transfer = null),
            ),
            FailedModel(
                transaction = failedCall(UNKNOWN_PROGRAM),
                expected = TxType.ContractCall(methodId = null, methodName = UNKNOWN_PROGRAM, transfer = null),
            ),
            FailedModel(
                transaction = failedCall(JUPITER),
                expected = TxType.Swap(from = null, to = null),
            ),
        )
    }

    @Nested
    inner class Staking {

        @Test
        fun `GIVEN a stake account created and delegated WHEN detect THEN stake of its balance and the vote account`() =
            runTest {
                // Arrange
                val tx = stakeTransaction(
                    stake("initialize", stakeAccount = STAKE_ACCOUNT),
                    stake("delegate", stakeAccount = STAKE_ACCOUNT, voteAccount = VOTE_ACCOUNT),
                )

                // Act
                val actual = detect(tx)

                // Assert
                assertThat(actual.first).isEqualTo(
                    stakeType(amount = coinAmount(sol(STAKE_BALANCE)), validatorAddress = VOTE_ACCOUNT),
                )
            }

        @Test
        fun `GIVEN a delegation of an account the transaction does not list WHEN detect THEN stake with no amount`() =
            runTest {
                // Arrange
                val tx = stakeTransaction(
                    stake("delegate", stakeAccount = STAKE_ACCOUNT, voteAccount = VOTE_ACCOUNT),
                    accounts = listOf(account(0, WALLET, pre = "1", post = "0.999995", isSigner = true)),
                )

                // Act
                val actual = detect(tx)

                // Assert
                assertThat(actual.first).isEqualTo(stakeType(amount = null, validatorAddress = VOTE_ACCOUNT))
            }

        @Test
        fun `GIVEN a delegation that names no accounts WHEN detect THEN stake with no amount and no validator`() =
            runTest {
                // Act
                val actual = detect(stakeTransaction(stake("delegate")))

                // Assert
                assertThat(actual.first).isEqualTo(stakeType(amount = null, validatorAddress = null))
            }

        @Test
        fun `GIVEN a delegation among several accounts WHEN detect THEN the delegated account's balance counts`() =
            runTest {
                // Arrange
                val tx = stakeTransaction(
                    stake("delegate", stakeAccount = OTHER_STAKE_ACCOUNT, voteAccount = VOTE_ACCOUNT),
                    accounts = listOf(
                        account(0, WALLET, pre = "1", post = "0.999995", isSigner = true),
                        account(1, STAKE_ACCOUNT, pre = "0", post = STAKE_BALANCE),
                        account(2, OTHER_STAKE_ACCOUNT, pre = "0", post = "2.5"),
                    ),
                )

                // Act
                val actual = detect(tx)

                // Assert
                assertThat(actual.first).isEqualTo(
                    stakeType(amount = coinAmount(sol("2.5")), validatorAddress = VOTE_ACCOUNT),
                )
            }

        @Test
        fun `GIVEN a deactivation with a split and a merge WHEN detect THEN unstake of its account's balance`() =
            runTest {
                // Act
                val actual = detect(
                    stakeTransaction(
                        stake("deactivate", stakeAccount = STAKE_ACCOUNT),
                        stake("merge"),
                        stake("split"),
                    ),
                )

                // Assert
                assertThat(actual.first).isEqualTo(
                    unstakeType(amount = coinAmount(sol(STAKE_BALANCE)), validatorAddress = null),
                )
            }

        @Test
        fun `GIVEN a deactivation among several accounts WHEN detect THEN the deactivated account's balance counts`() =
            runTest {
                // Arrange
                val tx = stakeTransaction(
                    stake("deactivate", stakeAccount = OTHER_STAKE_ACCOUNT),
                    accounts = listOf(
                        account(0, WALLET, pre = "1", post = "0.999995", isSigner = true),
                        account(1, STAKE_ACCOUNT, pre = "0", post = STAKE_BALANCE),
                        account(2, OTHER_STAKE_ACCOUNT, pre = "3", post = "3"),
                    ),
                )

                // Act
                val actual = detect(tx)

                // Assert
                assertThat(actual.first).isEqualTo(
                    unstakeType(amount = coinAmount(sol("3")), validatorAddress = null),
                )
            }

        @Test
        fun `GIVEN a deactivation that names no account WHEN detect THEN unstake with no amount`() = runTest {
            // Act
            val actual = detect(stakeTransaction(stake("deactivate")))

            // Assert
            assertThat(actual.first).isEqualTo(unstakeType(amount = null, validatorAddress = null))
        }

        @Test
        fun `GIVEN a withdrawal from a stake account WHEN detect THEN staking withdraw of the lamports as SOL`() =
            runTest {
                // Act
                val actual = detect(
                    stakeTransaction(stake("withdraw", stakeAccount = STAKE_ACCOUNT, lamports = 1_500_000_000)),
                )

                // Assert
                assertThat(actual.first).isEqualTo(
                    stakeWithdrawType(amount = coinAmount(BigDecimal("1.500000000")), validatorAddress = null),
                )
            }

        @Test
        fun `GIVEN a withdrawal that names no lamports WHEN detect THEN staking withdraw with no amount`() = runTest {
            // Act
            val actual = detect(stakeTransaction(stake("withdraw", stakeAccount = STAKE_ACCOUNT)))

            // Assert
            assertThat(actual.first).isEqualTo(stakeWithdrawType(amount = null, validatorAddress = null))
        }

        @Test
        fun `GIVEN a delegation and a deactivation together WHEN detect THEN the deactivation decides, as the history always did`() =
            runTest {
                // Act
                val actual = detect(
                    stakeTransaction(
                        stake("delegate", stakeAccount = STAKE_ACCOUNT, voteAccount = VOTE_ACCOUNT),
                        stake("deactivate", stakeAccount = STAKE_ACCOUNT),
                    ),
                )

                // Assert
                assertThat(actual.first).isEqualTo(
                    unstakeType(amount = coinAmount(sol(STAKE_BALANCE)), validatorAddress = null),
                )
            }

        @Test
        fun `GIVEN only a split WHEN detect THEN a contract call named after the stake instruction`() = runTest {
            // Act
            val actual = detect(stakeTransaction(stake("split")))

            // Assert
            assertThat(actual.first).isEqualTo(TxType.ContractCall(methodId = null, methodName = "stake:split"))
        }

        @Test
        fun `GIVEN a stake withdrawal a swap route called in turn WHEN detect THEN a guessed swap and no staking`() =
            runTest {
                // Arrange
                val tx = transaction(
                    accounts = listOf(
                        account(0, WALLET, pre = "1", post = "1.260889", isSigner = true),
                        account(1, WALLET_BSOL, pre = RENT, post = RENT),
                    ),
                    instructions = listOf(instruction(UNKNOWN_PROGRAM, inner = listOf(stake("withdraw")))),
                    pre = listOf(tokenBalance(1, BSOL_MINT, WALLET, "1.000000000", decimals = 9)),
                    post = listOf(tokenBalance(1, BSOL_MINT, WALLET, "0.800000000", decimals = 9)),
                )

                // Act
                val actual = detect(tx)

                // Assert
                assertThat(actual.first).isInstanceOf(TxType.Swap::class.java)
                assertThat((actual.first as TxType.Swap).isHeuristic).isTrue()
            }
    }

    @Nested
    inner class Swaps {

        @Test
        fun `GIVEN a call to Jupiter that exchanged SOL for a token WHEN detect THEN a swap of the two assets`() =
            runTest {
                // Arrange
                val tx = transaction(
                    accounts = listOf(
                        account(0, WALLET, pre = "1", post = "0.669995", isSigner = true),
                        account(1, WALLET_USDC, pre = RENT, post = RENT),
                    ),
                    instructions = listOf(SolanaModelFixtures.computeBudget(), instruction(JUPITER)),
                    pre = listOf(tokenBalance(1, USDC_MINT, WALLET, "0.000000")),
                    post = listOf(tokenBalance(1, USDC_MINT, WALLET, "23.500000")),
                )

                // Act
                val actual = detect(tx)

                // Assert
                val swap = TxType.Swap(
                    from = coinAmount(sol("0.33")),
                    to = tokenAmount(usdc, BigDecimal("23.500000")),
                )
                assertThat(actual).isEqualTo(swap to TxFeeType.Network(coinAmount(sol("0.000005"))))
            }

        @Test
        fun `GIVEN a swap that opened a token account WHEN detect THEN the rent of the account is not part of a side`() =
            runTest {
                // Arrange
                val tx = transaction(
                    accounts = listOf(
                        account(0, WALLET, pre = "1", post = "0.997955720", isSigner = true),
                        account(1, WALLET_USDC, pre = RENT, post = RENT),
                        account(2, WALLET_BSOL, pre = "0", post = RENT),
                    ),
                    instructions = listOf(
                        SolanaModelFixtures.openAccount(payer = WALLET, newAccount = WALLET_BSOL),
                        instruction(JUPITER),
                    ),
                    pre = listOf(tokenBalance(1, USDC_MINT, WALLET, "30.000000")),
                    post = listOf(
                        tokenBalance(1, USDC_MINT, WALLET, "9.000000"),
                        tokenBalance(2, BSOL_MINT, WALLET, "0.215263000", decimals = 9),
                    ),
                )

                // Act
                val actual = detect(tx).first

                // Assert
                val swap = actual as TxType.Swap
                assertThat(swap.from).isEqualTo(tokenAmount(usdc, BigDecimal("21.000000")))
                assertThat(swap.to?.value).isEqualTo(BigDecimal("0.215263000"))
                assertThat(swap.isHeuristic).isFalse()
            }

        @Test
        fun `GIVEN a swap into a token nobody cached WHEN detect THEN a custom token of that mint is asked for`() =
            runTest {
                // Arrange
                val tx = transaction(
                    accounts = listOf(
                        account(0, WALLET, pre = "1", post = "0.669995", isSigner = true),
                        account(1, WALLET_BSOL, pre = RENT, post = RENT),
                    ),
                    instructions = listOf(instruction(JUPITER)),
                    pre = listOf(tokenBalance(1, BSOL_MINT, WALLET, "0.000000000", decimals = 9)),
                    post = listOf(tokenBalance(1, BSOL_MINT, WALLET, "0.215263000", decimals = 9)),
                )

                // Act
                val actual = detect(tx).first

                // Assert
                val bsol = customToken(solana.network, contractAddress = BSOL_MINT, symbol = BSOL_MINT, decimals = 9)
                assertThat(actual).isEqualTo(
                    TxType.Swap(from = coinAmount(sol("0.33")), to = tokenAmount(bsol, BigDecimal("0.215263000"))),
                )
                verify(exactly = 1) {
                    tokenInfoRepository.fetchMissing(
                        setOf(ExpressAsset.ID(networkId = solana.network.rawId, contractAddress = BSOL_MINT)),
                    )
                }
            }

        @Test
        fun `GIVEN a swap into a cached token WHEN detect THEN the cached currency is in the side and nothing is asked`() =
            runTest {
                // Arrange
                val tx = transaction(
                    accounts = listOf(
                        account(0, WALLET, pre = "1", post = "0.669995", isSigner = true),
                        account(1, WALLET_USDC, pre = RENT, post = RENT),
                    ),
                    instructions = listOf(instruction(JUPITER)),
                    pre = listOf(tokenBalance(1, USDC_MINT, WALLET, "0.000000")),
                    post = listOf(tokenBalance(1, USDC_MINT, WALLET, "23.500000")),
                )

                // Act
                val actual = detect(tx).first as TxType.Swap

                // Assert
                assertThat(actual.to).isEqualTo(tokenAmount(usdc, BigDecimal("23.500000")))
                verify(exactly = 0) { tokenInfoRepository.fetchMissing(any()) }
            }

        @Test
        fun `GIVEN a call to Jupiter that failed WHEN detect THEN a swap with no sides`() = runTest {
            // Arrange
            val tx = transaction(
                accounts = listOf(account(0, WALLET, pre = "1", post = "0.999995", isSigner = true)),
                instructions = listOf(instruction(JUPITER)),
                error = """{"InstructionError":[0,"Custom"]}""",
            )

            // Act
            val actual = detect(tx)

            // Assert
            assertThat(actual).isEqualTo(
                TxType.Swap(from = null, to = null) to TxFeeType.Network(coinAmount(sol("0.000005"))),
            )
        }

        @Test
        fun `GIVEN a call to Jupiter that gave two assets WHEN detect THEN the side with two assets is not guessed at`() =
            runTest {
                // Arrange
                val tx = transaction(
                    accounts = listOf(
                        account(0, WALLET, pre = "1", post = "0.399995", isSigner = true),
                        account(1, WALLET_USDC, pre = RENT, post = RENT),
                        account(2, WALLET_BSOL, pre = RENT, post = RENT),
                    ),
                    instructions = listOf(instruction(JUPITER)),
                    pre = listOf(
                        tokenBalance(1, USDC_MINT, WALLET, "0.000000"),
                        tokenBalance(2, BSOL_MINT, WALLET, "1.000000000", decimals = 9),
                    ),
                    post = listOf(
                        tokenBalance(1, USDC_MINT, WALLET, "5.000000"),
                        tokenBalance(2, BSOL_MINT, WALLET, "0.900000000", decimals = 9),
                    ),
                )

                // Act
                val actual = detect(tx).first as TxType.Swap

                // Assert
                assertThat(actual.from).isNull()
                assertThat(actual.to).isEqualTo(tokenAmount(usdc, BigDecimal("5.000000")))
            }

        @Test
        fun `GIVEN a call to an unknown program that gave one asset and received another WHEN detect THEN a guessed swap`() =
            runTest {
                // Arrange
                val tx = transaction(
                    accounts = listOf(
                        account(0, WALLET, pre = "1", post = "0.679995", isSigner = true),
                        account(1, WALLET_USDC, pre = RENT, post = RENT),
                    ),
                    instructions = listOf(instruction(UNKNOWN_PROGRAM)),
                    pre = listOf(tokenBalance(1, USDC_MINT, WALLET, "0.000000")),
                    post = listOf(tokenBalance(1, USDC_MINT, WALLET, "22.760728")),
                )

                // Act
                val actual = detect(tx).first

                // Assert
                assertThat(actual).isEqualTo(
                    TxType.Swap(
                        from = coinAmount(sol("0.32")),
                        to = tokenAmount(usdc, BigDecimal("22.760728")),
                        heuristic = TxType.Swap.Heuristic(methodId = null, methodName = UNKNOWN_PROGRAM),
                    ),
                )
            }

        @Test
        fun `GIVEN a call to an unknown program that paid SOL for an NFT WHEN detect THEN a contract call that sent SOL`() =
            runTest {
                // Arrange
                val tx = transaction(
                    accounts = listOf(
                        account(0, WALLET, pre = "1", post = "0.399995", isSigner = true),
                        account(1, WALLET_BSOL, pre = RENT, post = RENT),
                    ),
                    instructions = listOf(instruction(UNKNOWN_PROGRAM)),
                    pre = listOf(tokenBalance(1, BSOL_MINT, WALLET, "0", decimals = 0)),
                    post = listOf(tokenBalance(1, BSOL_MINT, WALLET, "1", decimals = 0)),
                )

                // Act
                val actual = detect(tx).first

                // Assert
                assertThat(actual).isEqualTo(
                    TxType.ContractCall(
                        methodId = null,
                        methodName = UNKNOWN_PROGRAM,
                        transfer = transferType(coinAmount(sol("0.6")), isOutgoing = true, counterparty = null),
                    ),
                )
            }

        @Test
        fun `GIVEN an NFT sent away WHEN detect THEN a contract call that moved nothing but cost the fee`() = runTest {
            // Arrange
            val tx = transaction(
                accounts = listOf(
                    account(0, WALLET, pre = "1", post = "0.999995", isSigner = true),
                    account(1, WALLET_BSOL, pre = RENT, post = RENT),
                ),
                instructions = listOf(SolanaModelFixtures.tokenTransfer(WALLET_BSOL, OTHER_USDC, WALLET)),
                pre = listOf(tokenBalance(1, BSOL_MINT, WALLET, "1", decimals = 0)),
                post = listOf(tokenBalance(1, BSOL_MINT, WALLET, "0", decimals = 0)),
            )

            // Act
            val actual = detect(tx)

            // Assert
            assertThat(actual).isEqualTo(
                TxType.ContractCall(methodId = null, methodName = "spl-token:transfer") to
                    TxFeeType.Network(coinAmount(sol("0.000005"))),
            )
        }

        @Test
        fun `GIVEN a call to an unknown program that only gave a token away WHEN detect THEN a contract call`() =
            runTest {
                // Arrange
                val tx = transaction(
                    accounts = listOf(
                        account(0, WALLET, pre = "1", post = "0.999995", isSigner = true),
                        account(1, WALLET_USDC, pre = RENT, post = RENT),
                    ),
                    instructions = listOf(instruction(UNKNOWN_PROGRAM)),
                    pre = listOf(tokenBalance(1, USDC_MINT, WALLET, "10.000000")),
                    post = listOf(tokenBalance(1, USDC_MINT, WALLET, "4.000000")),
                )

                // Act
                val actual = detect(tx).first

                // Assert
                assertThat(actual).isEqualTo(
                    TxType.ContractCall(
                        methodId = null,
                        methodName = UNKNOWN_PROGRAM,
                        transfer = transferType(
                            tokenAmount(usdc, BigDecimal("6.000000")),
                            isOutgoing = true,
                            counterparty = null,
                        ),
                    ),
                )
            }

        @Test
        fun `GIVEN a failed call to an unknown program WHEN detect THEN a contract call, a failure is no swap`() =
            runTest {
                // Arrange
                val tx = transaction(
                    accounts = listOf(account(0, WALLET, pre = "1", post = "0.999995", isSigner = true)),
                    instructions = listOf(instruction(UNKNOWN_PROGRAM)),
                    error = """{"InstructionError":[0,"Custom"]}""",
                )

                // Act
                val actual = detect(tx).first

                // Assert
                assertThat(actual).isEqualTo(TxType.ContractCall(methodId = null, methodName = UNKNOWN_PROGRAM))
            }
    }

    @Nested
    inner class AccountKeeping {

        @Test
        fun `GIVEN only the closing of a token account WHEN detect THEN a contract call named after the closing`() =
            runTest {
                // Arrange
                val tx = transaction(
                    accounts = listOf(
                        account(0, WALLET, pre = "1", post = "1.002034280", isSigner = true),
                        account(1, WALLET_USDC, pre = RENT, post = "0"),
                    ),
                    instructions = listOf(
                        SolanaModelFixtures.computeBudget(),
                        SolanaModelFixtures.closeAccount(account = WALLET_USDC, destination = WALLET),
                    ),
                    pre = listOf(tokenBalance(1, USDC_MINT, WALLET, "0.000000")),
                )

                // Act
                val actual = detect(tx)

                // Assert
                assertThat(actual).isEqualTo(
                    TxType.ContractCall(methodId = null, methodName = "spl-token:closeAccount") to
                        TxFeeType.Network(coinAmount(sol("0.000005"))),
                )
            }

        @Test
        fun `GIVEN a token account created for a transfer WHEN detect THEN transfer`() = runTest {
            // Arrange
            val tx = transaction(
                accounts = listOf(
                    account(0, WALLET, pre = "1", post = "0.997955720", isSigner = true),
                    account(1, WALLET_USDC, pre = RENT, post = RENT),
                    account(2, OTHER_USDC, pre = "0", post = RENT),
                ),
                instructions = listOf(
                    SolanaModelFixtures.openAccount(payer = WALLET, newAccount = OTHER_USDC),
                    SolanaModelFixtures.tokenTransfer(WALLET_USDC, OTHER_USDC, WALLET),
                ),
                pre = listOf(tokenBalance(1, USDC_MINT, WALLET, "10.000000")),
                post = listOf(
                    tokenBalance(1, USDC_MINT, WALLET, "4.000000"),
                    tokenBalance(2, USDC_MINT, OTHER, "6.000000"),
                ),
            )

            // Act
            val actual = detect(tx).first

            // Assert
            assertThat(actual).isEqualTo(
                transferType(tokenAmount(usdc, BigDecimal("6.000000")), isOutgoing = true, counterparty = OTHER),
            )
        }

        @Test
        fun `GIVEN only a memo WHEN detect THEN a contract call named after the memo program`() = runTest {
            // Arrange
            val tx = transaction(
                accounts = listOf(account(0, WALLET, pre = "1", post = "0.999995", isSigner = true)),
                instructions = listOf(
                    instruction(SolanaPrograms.MEMO, program = "spl-memo", parsed = "\"hello\""),
                ),
            )

            // Act
            val actual = detect(tx).first

            // Assert
            assertThat(actual).isEqualTo(TxType.ContractCall(methodId = null, methodName = "spl-memo"))
        }
    }

    @Test
    fun `GIVEN a Solana transaction WHEN detect THEN what the other providers need is never read`() = runTest {
        // Act
        detect(SolanaModelFixtures.solSent())

        // Assert
        coVerify(exactly = 0) { gaslessTransactionRepository.getGaslessFeeAddresses() }
        coVerify(exactly = 0) { yieldModuleAddressProvider.getOrFetch(any(), any()) }
    }

    private fun failedTransfer() = transaction(
        accounts = listOf(account(0, WALLET, pre = "1", post = "0.999995", isSigner = true)),
        instructions = listOf(SolanaModelFixtures.systemTransfer(WALLET, OTHER, 500_000_000)),
        error = """{"InstructionError":[0,"Custom"]}""",
    )

    private fun failedCall(programId: String) = transaction(
        accounts = listOf(account(0, WALLET, pre = "1", post = "0.999995", isSigner = true)),
        instructions = listOf(instruction(programId)),
        error = """{"InstructionError":[0,"Custom"]}""",
    )

    data class StatusModel(val transaction: SolanaTransaction, val expected: TxStatus)

    data class FailedModel(val transaction: SolanaTransaction, val expected: TxType)

    private fun stakeTransaction(
        vararg instructions: SolanaTransaction.Instruction,
        accounts: List<SolanaTransaction.Account> = listOf(
            account(0, WALLET, pre = "1", post = "0.999995", isSigner = true),
            account(1, STAKE_ACCOUNT, pre = "0", post = STAKE_BALANCE),
        ),
    ) = transaction(
        accounts = accounts,
        instructions = listOf(SolanaModelFixtures.computeBudget()) + instructions,
    )

    private fun coinAmount(value: BigDecimal) = coinAmount(solana, value)

    private companion object {
        const val STAKE_BALANCE = "1.00228288"
        val USER_WALLET_ID = UserWalletId("0123456789abcdef")
    }
}