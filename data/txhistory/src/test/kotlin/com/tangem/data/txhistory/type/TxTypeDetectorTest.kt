package com.tangem.data.txhistory.type

import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Amount
import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchain.common.smartcontract.CompiledSmartContractCallData
import com.tangem.blockchain.extensions.hexToBytesOrNull
import com.tangem.blockchain.yieldsupply.providers.ethereum.yield.EthereumYieldSupplyEnterCallData
import com.tangem.blockchain.yieldsupply.providers.ethereum.yield.EthereumYieldSupplyExitCallData
import com.tangem.blockchain.yieldsupply.providers.ethereum.yield.EthereumYieldSupplyInitTokenCallData
import com.tangem.blockchain.yieldsupply.providers.ethereum.yield.EthereumYieldSupplyReactivateTokenCallData
import com.tangem.blockchain.yieldsupply.providers.ethereum.yield.EthereumYieldSupplyUpgradeToAndCallCallData
import com.tangem.blockchain.yieldsupply.providers.ethereum.yield.EthereumYieldSupplyWithdrawNativeCallData
import com.tangem.blockchainsdk.utils.ExcludedBlockchains
import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.tangem.domain.express.models.ExpressAsset
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.network.SdkToken
import com.tangem.domain.models.network.TxInfo
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.transaction.GaslessTransactionRepository
import com.tangem.domain.txhistory.models.EtherscanTransaction
import com.tangem.domain.txhistory.models.type.TxFeeType
import com.tangem.domain.txhistory.models.type.TxStatus
import com.tangem.domain.txhistory.models.type.TxType
import com.tangem.domain.txhistory.repository.TokenInfoRepository
import com.tangem.domain.yield.supply.YieldModuleAddressProvider
import com.tangem.test.core.ProvideTestModels
import io.mockk.coEvery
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
import com.tangem.data.txhistory.retry.LoadGaveUpException
import com.tangem.data.txhistory.retry.LoadRetry
import kotlin.random.Random

internal class TxTypeDetectorTest {

    private val factory = MockCryptoCurrencyFactory()
    private val coin = factory.createCoin(Blockchain.Polygon)
    private val usdcToken = factory.createToken(
        blockchain = Blockchain.Polygon,
        id = "usd-coin",
        contractAddress = USDC,
        symbol = "USDC",
        decimals = 6,
    )

    private val gaslessTransactionRepository: GaslessTransactionRepository = mockk()
    private val yieldModuleAddressProvider: YieldModuleAddressProvider = mockk()
    private val tokenInfoRepository: TokenInfoRepository = mockk(relaxUnitFun = true)
    private val cachedTokens = MutableStateFlow<Set<CryptoCurrency.Token>>(emptySet())

    init {
        coEvery { gaslessTransactionRepository.getGaslessFeeAddresses() } returns setOf(FEE_COLLECTOR)
        coEvery { yieldModuleAddressProvider.getOrFetch(any(), any()) } returns YIELD_MODULE
        every { tokenInfoRepository.observeCachedTokensForNetwork(any(), any()) } returns cachedTokens
    }

    private fun TestScope.detector(
        coin: CryptoCurrency.Coin = this@TxTypeDetectorTest.coin,
        tokens: List<CryptoCurrency.Token> = emptyList(),
    ) = TxTypeDetector(
        context = TxTypeContext(
            address = ADDRESS,
            coin = coin,
            userWalletId = USER_WALLET_ID,
            scope = backgroundScope,
            tokens = tokens,
        ),
        gaslessTransactionRepository = gaslessTransactionRepository,
        jointRefundReceiverProvider = refundReceiverProvider(RELAYER),
        yieldModuleAddressProvider = yieldModuleAddressProvider,
        tokenInfoRepository = tokenInfoRepository,
        excludedBlockchains = ExcludedBlockchains(),
        networkReserveProvider = networkReserveProvider(),
    )

    private suspend fun TestScope.detectResult(
        transaction: EtherscanTransaction,
        coin: CryptoCurrency.Coin = this@TxTypeDetectorTest.coin,
    ): TxTypeResult = detector(coin).detect(transaction)

    private suspend fun TestScope.detect(
        transaction: EtherscanTransaction,
        coin: CryptoCurrency.Coin = this@TxTypeDetectorTest.coin,
    ): Pair<TxType, TxFeeType> = detectResult(transaction, coin).typeAndFee

    private suspend fun TestScope.typeOf(
        transaction: EtherscanTransaction,
        coin: CryptoCurrency.Coin = this@TxTypeDetectorTest.coin,
    ) = detect(transaction, coin).first

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class TokenNames {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN tokens of the account and cached ones WHEN symbolOf THEN the account names the token first`(
            model: SymbolModel,
        ) = runTest {
            // Arrange
            cachedTokens.value = setOfNotNull(model.cachedSymbol?.let { named(it) })
            val detector = detector(tokens = listOfNotNull(model.ownSymbol?.let { named(it) }))
            runCurrent()

            // Act
            val actual = detector.symbolOf(model.contract, isCaseSensitive = model.isCaseSensitive)

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            SymbolModel(ownSymbol = "OWN", cachedSymbol = "CACHED", expected = "OWN"),
            SymbolModel(ownSymbol = "OWN", cachedSymbol = null, expected = "OWN"),
            SymbolModel(ownSymbol = null, cachedSymbol = "CACHED", expected = "CACHED"),
            SymbolModel(ownSymbol = null, cachedSymbol = null, expected = null),
            SymbolModel(ownSymbol = "OWN", cachedSymbol = null, contract = USDC.uppercase(), expected = "OWN"),
            SymbolModel(
                ownSymbol = "OWN",
                cachedSymbol = "CACHED",
                contract = USDC.uppercase(),
                isCaseSensitive = true,
                expected = null,
            ),
        )

        @Test
        fun `GIVEN the cache has not answered WHEN symbolOf THEN the tokens of the account are known already`() =
            runTest {
                // Arrange
                cachedTokens.value = setOf(named("CACHED"))

                // Act
                val actual = detector(tokens = listOf(named("OWN"))).symbolOf(USDC)

                // Assert
                assertThat(actual).isEqualTo("OWN")
            }

        @Test
        fun `GIVEN a record, the cache and the account name a token apart WHEN detect THEN the token of the account`() =
            runTest {
                // Arrange
                val own = named("OWN")
                cachedTokens.value = setOf(named("CACHED"))
                val transaction = transaction(
                    tokenTransfers = listOf(tokenTransfer(methodId = TRANSFER, name = "transfer")),
                )

                // Act
                val actual = detector(tokens = listOf(own)).detect(transaction).type as TxType.Transfer

                // Assert
                assertThat(actual.amount.currency).isEqualTo(own)
            }

        private fun named(symbol: String) = cachedToken(
            network = coin.network,
            id = "usd-coin",
            contractAddress = USDC,
            symbol = symbol,
        )
    }

    data class SymbolModel(
        val ownSymbol: String?,
        val cachedSymbol: String?,
        val contract: String = USDC,
        val isCaseSensitive: Boolean = false,
        val expected: String?,
    )

    @Nested
    inner class NotAContractCall {

        @Test
        fun `GIVEN coin sent with no data WHEN detect THEN transfer`() = runTest {
            // Arrange
            val transaction = transaction(call = call(value = BigDecimal.ONE))

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(
                transferType(coinAmount(BigDecimal.ONE), isOutgoing = true, counterparty = ROUTER),
            )
        }

        @Test
        fun `GIVEN incoming coin with a memo that looks like a selector WHEN detect THEN transfer`() = runTest {
            // Arrange
            val transaction = transaction(
                call = call(methodId = "0x519e7c45", value = BigDecimal.ONE, isOutgoing = false),
            )

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(
                transferType(coinAmount(BigDecimal.ONE), isOutgoing = false, counterparty = COUNTERPARTY),
            )
        }

        @Test
        fun `GIVEN token received with no call WHEN detect THEN transfer`() = runTest {
            // Arrange
            val transaction = transaction(tokenTransfers = listOf(tokenTransfer(methodId = TRANSFER, name = "transfer")))

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(
                transferType(usdc(BigDecimal.TEN), isOutgoing = false, counterparty = COUNTERPARTY),
            )
        }

        @Test
        fun `GIVEN token received by a call the explorer gives no selector WHEN detect THEN transfer`() = runTest {
            // Arrange
            val transaction = transaction(tokenTransfers = listOf(tokenTransfer()))

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(
                transferType(usdc(BigDecimal.TEN), isOutgoing = false, counterparty = COUNTERPARTY),
            )
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Statuses {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a call or none WHEN detect THEN the status of the call`(model: StatusModel) = runTest {
            // Arrange
            val transaction = transaction(
                call = model.callStatus?.let { call(value = BigDecimal.ONE, status = it) },
                tokenTransfers = if (model.callStatus == null) listOf(tokenTransfer()) else emptyList(),
            )

            // Act
            val actual = detectResult(transaction).status

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            StatusModel(callStatus = TxInfo.TransactionStatus.Failed, expected = TxStatus.Failed),
            StatusModel(callStatus = TxInfo.TransactionStatus.Unconfirmed, expected = TxStatus.Unconfirmed),
            StatusModel(callStatus = TxInfo.TransactionStatus.Confirmed, expected = TxStatus.Confirmed),
            StatusModel(callStatus = null, expected = TxStatus.Confirmed),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class FailedCalls {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a failed call WHEN detect THEN the type the call names with nothing read from what moved`(
            model: FailedCallModel,
        ) = runTest {
            // Arrange
            cachedTokens.value = setOf(usdcToken)
            val transaction = transaction(call = model.call)

            // Act
            val actual = detectResult(transaction)

            // Assert
            assertThat(actual).isEqualTo(
                result(model.expected, TxFeeType.Network(fee = coinAmount(BigDecimal("0.001"))), TxStatus.Failed),
            )
        }

        private fun failed(
            methodId: String? = null,
            functionName: String? = null,
            callData: String? = null,
            value: BigDecimal = BigDecimal.ZERO,
            to: String = ROUTER,
        ) = call(
            methodId = methodId,
            functionName = functionName,
            callData = callData,
            value = value,
            to = to,
            status = TxInfo.TransactionStatus.Failed,
        )

        private fun provideTestModels() = listOf(
            FailedCallModel(
                call = failed(methodId = SWAP),
                expected = TxType.Swap(from = null, to = null),
            ),
            FailedCallModel(
                call = failed(methodId = "0x9fbf10fc", functionName = "swap(address,tuple,bytes)"),
                expected = contractCall("0x9fbf10fc", "swap"),
            ),
            FailedCallModel(
                call = failed(methodId = APPROVE, callData = approveCalldata("4c4b40"), to = USDC),
                expected = TxType.Approve(
                    spender = SPENDER,
                    tokenContract = USDC,
                    allowance = tokenAmount(usdcToken, BigDecimal("5.000000")),
                ),
            ),
            FailedCallModel(
                call = failed(methodId = STAKE),
                expected = stakeType(amount = null, validatorAddress = ROUTER),
            ),
            FailedCallModel(
                call = failed(methodId = UNSTAKE),
                expected = unstakeType(amount = null, validatorAddress = ROUTER),
            ),
            FailedCallModel(
                call = failed(methodId = CLAIM_MERKL),
                expected = incentiveClaimType(reward = null),
            ),
            FailedCallModel(
                call = failed(methodId = "0x79be55f7", callData = enterCalldata(), to = YIELD_MODULE),
                expected = yieldDepositType(tokenContract = USDC, amount = null, moduleAddress = YIELD_MODULE),
            ),
            FailedCallModel(
                call = failed(
                    methodId = "0xc65e6dcf",
                    callData = EthereumYieldSupplyExitCallData(tokenContractAddress = USDC).dataHex,
                    to = YIELD_MODULE,
                ),
                expected = yieldExitType(tokenContract = USDC, amount = null, moduleAddress = YIELD_MODULE),
            ),
            FailedCallModel(
                call = failed(value = BigDecimal.ONE),
                expected = transferType(coinAmount(BigDecimal.ONE), isOutgoing = true, counterparty = ROUTER),
            ),
            FailedCallModel(
                call = failed(
                    methodId = TRANSFER,
                    callData = transferCalldata(RECIPIENT, amountHex = "4c4b40"),
                    to = USDC,
                ),
                expected = transferType(
                    amount = tokenAmount(usdcToken, BigDecimal("5.000000")),
                    isOutgoing = true,
                    counterparty = RECIPIENT,
                ),
            ),
            FailedCallModel(
                call = failed(methodId = "0xdeadbeef"),
                expected = TxType.ContractCall(methodId = "0xdeadbeef", methodName = null, transfer = null),
            ),
        )
    }

    @Nested
    inner class Transfers {

        @Test
        fun `GIVEN coin sent by a call that failed WHEN detect THEN the transfer is the call as it was sent`() =
            runTest {
                // Arrange
                val transaction = transaction(
                    call = call(value = BigDecimal.ONE, status = TxInfo.TransactionStatus.Failed),
                )

                // Act
                val actual = typeOf(transaction)

                // Assert
                assertThat(actual).isEqualTo(
                    transferType(coinAmount(BigDecimal.ONE), isOutgoing = true, counterparty = ROUTER),
                )
            }

        @Test
        fun `GIVEN a call with no coin and no data WHEN detect THEN transfer of nothing`() = runTest {
            // Arrange
            val transaction = transaction(call = call(value = BigDecimal.ZERO))

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(
                transferType(coinAmount(BigDecimal.ZERO), isOutgoing = true, counterparty = ROUTER),
            )
        }

        @Test
        fun `GIVEN a token transferred by the account WHEN detect THEN transfer to the recipient, not the token`() =
            runTest {
                // Arrange
                val transaction = transaction(
                    call = call(methodId = TRANSFER, to = USDC),
                    tokenTransfers = listOf(
                        tokenTransfer(isOutgoing = true, amount = BigDecimal("5"), counterparty = RECIPIENT),
                    ),
                )

                // Act
                val actual = typeOf(transaction)

                // Assert
                assertThat(actual).isEqualTo(
                    transferType(usdc(BigDecimal("5")), isOutgoing = true, counterparty = RECIPIENT),
                )
            }

        @Test
        fun `GIVEN a token transfer of the account that failed WHEN detect THEN decoded from the call`() = runTest {
            // Arrange
            cachedTokens.value = setOf(usdcToken)
            val transaction = transaction(
                call = call(
                    methodId = TRANSFER,
                    callData = transferCalldata(RECIPIENT, amountHex = "4c4b40"),
                    to = USDC,
                    status = TxInfo.TransactionStatus.Failed,
                ),
            )

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(
                transferType(
                    amount = tokenAmount(usdcToken, BigDecimal("5.000000")),
                    isOutgoing = true,
                    counterparty = RECIPIENT,
                ),
            )
        }

        @Test
        fun `GIVEN a token transfer between others that moved nothing WHEN detect THEN a contract call`() =
            runTest {
                // Arrange
                cachedTokens.value = setOf(usdcToken)
                val transaction = transaction(
                    tokenTransfers = listOf(
                        tokenTransfer(
                            amount = BigDecimal.ZERO,
                            methodId = TRANSFER,
                            callData = transferCalldata(RECIPIENT, amountHex = "4c4b40"),
                        ),
                    ),
                )

                // Act
                val actual = typeOf(transaction)

                // Assert
                assertThat(actual).isEqualTo(unknown(TRANSFER))
            }

        @Test
        fun `GIVEN two transfers of one token to two recipients WHEN detect THEN one transfer with no counterparty`() =
            runTest {
                // Arrange
                val transaction = transaction(
                    call = call(methodId = TRANSFER, to = USDC),
                    tokenTransfers = listOf(
                        tokenTransfer(isOutgoing = true, amount = BigDecimal("3"), counterparty = RECIPIENT),
                        tokenTransfer(isOutgoing = true, amount = BigDecimal("2"), counterparty = INTEGRATOR),
                    ),
                )

                // Act
                val actual = typeOf(transaction)

                // Assert
                assertThat(actual).isEqualTo(
                    transferType(usdc(BigDecimal("5")), isOutgoing = true, counterparty = null),
                )
            }

        @Test
        fun `GIVEN an unknown selector that moved one asset WHEN detect THEN a contract call with its transfer`() =
            runTest {
                // Arrange
                val transaction = transaction(
                    call = call(methodId = "0xdeadbeef"),
                    tokenTransfers = listOf(
                        tokenTransfer(isOutgoing = true, amount = BigDecimal("5"), counterparty = RECIPIENT),
                    ),
                )

                // Act
                val actual = typeOf(transaction)

                // Assert
                assertThat(actual).isEqualTo(
                    unknown("0xdeadbeef").copy(
                        transfer = transferType(usdc(BigDecimal("5")), isOutgoing = true, counterparty = RECIPIENT),
                    ),
                )
            }

        @Test
        fun `GIVEN an unknown selector that moved two assets WHEN detect THEN a contract call with no transfer`() =
            runTest {
                // Arrange
                val transaction = transaction(
                    call = call(methodId = "0xdeadbeef", value = BigDecimal.ONE),
                    tokenTransfers = listOf(tokenTransfer(isOutgoing = true, counterparty = RECIPIENT)),
                )

                // Act
                val actual = typeOf(transaction)

                // Assert
                assertThat(actual).isEqualTo(unknown("0xdeadbeef"))
            }

        @Test
        fun `GIVEN an unknown selector that only paid the account WHEN asked for its direction THEN it is incoming`() =
            runTest {
                // Arrange
                val transaction = transaction(
                    call = call(methodId = "0xdeadbeef"),
                    tokenTransfers = listOf(tokenTransfer(isOutgoing = false, counterparty = ROUTER)),
                )

                // Act
                val actual = (typeOf(transaction) as TxType.ContractCall).transfer as TxType.WithDirection

                // Assert
                assertThat(actual.isOutgoing).isFalse()
            }

        @Test
        fun `GIVEN yield send that moved nothing WHEN detect THEN a contract call of the selector`() = runTest {
            // Arrange
            val transaction = transaction(call = call(methodId = YIELD_SEND, to = YIELD_MODULE))

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(unknown(YIELD_SEND))
        }

        @Test
        fun `GIVEN coin sent to the account itself WHEN detect THEN the counterparty is the account`() = runTest {
            // Arrange
            val transaction = transaction(call = call(value = BigDecimal.ONE, to = ADDRESS))

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(
                transferType(coinAmount(BigDecimal.ONE), isOutgoing = true, counterparty = ADDRESS),
            )
        }

        @Test
        fun `GIVEN a token sent to the account itself and to another WHEN detect THEN only what went to the other`() =
            runTest {
                // Arrange
                val transaction = transaction(
                    call = call(methodId = TRANSFER, to = USDC),
                    tokenTransfers = listOf(
                        tokenTransfer(isOutgoing = true, amount = BigDecimal("3"), counterparty = ADDRESS),
                        tokenTransfer(isOutgoing = true, amount = BigDecimal("2"), counterparty = RECIPIENT),
                    ),
                )

                // Act
                val actual = typeOf(transaction)

                // Assert
                assertThat(actual).isEqualTo(
                    transferType(usdc(BigDecimal("2")), isOutgoing = true, counterparty = RECIPIENT),
                )
            }

        @Test
        fun `GIVEN two transfers of one token to one recipient WHEN detect THEN one transfer of their sum`() = runTest {
            // Arrange
            val transaction = transaction(
                call = call(methodId = TRANSFER, to = USDC),
                tokenTransfers = listOf(
                    tokenTransfer(isOutgoing = true, amount = BigDecimal("3"), counterparty = RECIPIENT),
                    tokenTransfer(isOutgoing = true, amount = BigDecimal("2"), counterparty = RECIPIENT),
                ),
            )

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(
                transferType(usdc(BigDecimal("5")), isOutgoing = true, counterparty = RECIPIENT),
            )
        }

        @Test
        fun `GIVEN a token transfer that failed in a token nobody knows WHEN detect THEN contract call, token asked`() =
            runTest {
                // Arrange
                val transaction = transaction(
                    call = call(
                        methodId = TRANSFER,
                        callData = transferCalldata(RECIPIENT, amountHex = "4c4b40"),
                        to = USDC,
                        status = TxInfo.TransactionStatus.Failed,
                    ),
                )

                // Act
                val actual = typeOf(transaction)

                // Assert
                assertThat(actual).isEqualTo(unknown(TRANSFER))
                verify(exactly = 1) {
                    tokenInfoRepository.fetchMissing(setOf(ExpressAsset.ID(coin.network.rawId, USDC)))
                }
            }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class NetOfTokenLegs {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a token moved both ways WHEN detect THEN the net with the direction of its sign`(
            model: NetModel,
        ) = runTest {
            // Arrange
            val transaction = transaction(call = call(methodId = TRANSFER, to = USDC), tokenTransfers = model.legs)

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            NetModel(
                legs = listOf(
                    tokenTransfer(isOutgoing = true, amount = BigDecimal("10"), counterparty = RECIPIENT),
                    tokenTransfer(isOutgoing = false, amount = BigDecimal("3"), counterparty = INTEGRATOR),
                ),
                expected = transferType(usdc(BigDecimal("7")), isOutgoing = true, counterparty = RECIPIENT),
            ),
            NetModel(
                legs = listOf(
                    tokenTransfer(isOutgoing = true, amount = BigDecimal("3"), counterparty = RECIPIENT),
                    tokenTransfer(isOutgoing = false, amount = BigDecimal("10"), counterparty = INTEGRATOR),
                ),
                expected = transferType(usdc(BigDecimal("7")), isOutgoing = false, counterparty = INTEGRATOR),
            ),
            NetModel(
                legs = listOf(
                    tokenTransfer(isOutgoing = true, amount = BigDecimal("5"), counterparty = RECIPIENT),
                    tokenTransfer(isOutgoing = false, amount = BigDecimal("5"), counterparty = RECIPIENT),
                ),
                expected = transferType(usdc(BigDecimal("0")), isOutgoing = true, counterparty = RECIPIENT),
            ),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Methods {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN call of a method WHEN detect THEN type of the method`(model: MethodModel) = runTest {
            // Arrange
            val transaction = transaction(
                call = call(methodId = model.selector, functionName = model.functionName, callData = model.callData),
            )

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            MethodModel(selector = TRANSFER, expected = unknown(TRANSFER)),
            MethodModel(selector = "0xe4457a8a", expected = stakeType(validatorAddress = ROUTER)),
            MethodModel(selector = "0x6ab15071", expected = stakeType(validatorAddress = ROUTER)),
            MethodModel(selector = "0x982ef0a7", expected = stakeType(validatorAddress = ROUTER)),
            MethodModel(selector = "0xf9609f08", expected = stakeType(validatorAddress = ROUTER)),
            MethodModel(selector = "0xe570b78b", expected = unstakeType(validatorAddress = ROUTER)),
            MethodModel(selector = "0xc83ec04d", expected = unstakeType(validatorAddress = ROUTER)),
            MethodModel(selector = "0x4d99dd16", expected = unstakeType(validatorAddress = ROUTER)),
            MethodModel(
                selector = "0xac9650d8",
                functionName = "multicall(bytes[] data)",
                expected = contractCall("0xac9650d8", "multicall"),
            ),
            MethodModel(selector = "0xaad3ec96", expected = stakeWithdrawType(validatorAddress = ROUTER)),
            MethodModel(selector = "0x8ceab9aa", expected = unstakeType(validatorAddress = ROUTER)),
            MethodModel(selector = "0x8697d2c2", expected = stakeWithdrawType(validatorAddress = ROUTER)),
            MethodModel(selector = "0x8759c234", expected = stakeWithdrawType(validatorAddress = ROUTER)),
            MethodModel(selector = "0xe97fddc2", expected = stakeWithdrawType(validatorAddress = ROUTER)),
            MethodModel(
                selector = "0x84bb1e42",
                functionName = "claim(uint256 tokenId)",
                expected = contractCall("0x84bb1e42", "claim"),
            ),
            MethodModel(selector = "0xe0db556b", expected = claimRewardsType()),
            MethodModel(selector = "0xc7b8981c", expected = claimRewardsType()),
            MethodModel(selector = "0x59491871", expected = restakeType(validatorAddress = ROUTER)),
            MethodModel(selector = "0xb9de6a93", expected = yieldTopUpType(moduleAddress = YIELD_MODULE)),
            MethodModel(selector = "0xb4701e3e", expected = incentiveClaimType()),
            MethodModel(selector = "0xbebc896c", expected = incentiveClaimType()),
            MethodModel(selector = "0x0921ecd4", expected = yieldDepositType(moduleAddress = ROUTER)),
            MethodModel(
                selector = "0x4423380d",
                expected = yieldExitType(moduleAddress = ROUTER),
            ),
            MethodModel(
                selector = "0x84276d81",
                callData = "0x84276d81",
                expected = yieldWithdrawType(moduleAddress = ROUTER),
            ),
            MethodModel(selector = "0xcbeda14c", expected = TxType.Yield.DeployModule(moduleAddress = ROUTER)),
            MethodModel(selector = "0xebd4b81c", expected = unknown("0xebd4b81c")),
            MethodModel(selector = "0x79be55f7", expected = unknown("0x79be55f7")),
            MethodModel(
                selector = "0xd0e30db0",
                functionName = "deposit()",
                expected = contractCall("0xd0e30db0", "deposit"),
            ),
            MethodModel(
                selector = "0x12aa3caf",
                functionName = "swap(address,tuple,bytes,bytes)",
                expected = TxType.Swap(from = null, to = null),
            ),
            MethodModel(
                selector = "0x07ed2379",
                functionName = "swap(address,tuple,bytes)",
                expected = TxType.Swap(from = null, to = null),
            ),
            MethodModel(
                selector = "0x9fbf10fc",
                functionName = "swap(address,tuple,bytes)",
                expected = contractCall("0x9fbf10fc", "swap"),
            ),
            MethodModel(selector = "0xdeadbeef", expected = unknown("0xdeadbeef")),
            MethodModel(
                selector = null,
                functionName = "delegate(address _validator)",
                expected = contractCall(null, "delegate"),
            ),
            MethodModel(selector = null, functionName = "stakeAll()", expected = contractCall(null, "stakeAll")),
        )
    }

    @Nested
    inner class UnverifiedAndCreation {

        @Test
        fun `GIVEN unverified contract called with no coin WHEN detect THEN contract call with its selector`() =
            runTest {
                // Arrange
                val transaction = transaction(call = call(methodId = "0xdeadbeef", value = BigDecimal.ZERO))

                // Act
                val actual = typeOf(transaction)

                // Assert
                assertThat(actual).isEqualTo(unknown("0xdeadbeef"))
            }

        @Test
        fun `GIVEN unverified contract paid in coin that left a token transfer WHEN detect THEN contract call`() =
            runTest {
                // Arrange
                val transaction = transaction(
                    call = call(methodId = "0xdeadbeef", value = BigDecimal.ONE),
                    tokenTransfers = listOf(tokenTransfer()),
                )

                // Act
                val actual = typeOf(transaction)

                // Assert
                assertThat(actual).isEqualTo(unknown("0xdeadbeef"))
            }

        @Test
        fun `GIVEN contract creation WHEN detect THEN contract call`() = runTest {
            // Arrange
            val transaction = transaction(call = call(methodId = "0x60806040", to = null))

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(unknown("0x60806040"))
        }

        @Test
        fun `GIVEN named call of an unknown selector WHEN detect THEN the selector wins over the name`() = runTest {
            // Arrange
            val transaction = transaction(
                call = call(methodId = "0x7111a994", functionName = "transfer(address[] _contracts)"),
            )

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(contractCall("0x7111a994", "transfer"))
        }
    }

    @Nested
    inner class YieldModule {

        @Test
        fun `GIVEN enter call with a decodable token WHEN detect THEN deposit of that token`() = runTest {
            // Arrange
            val callData = EthereumYieldSupplyEnterCallData(tokenContractAddress = USDC).dataHex
            val transaction = transaction(call = call(methodId = "0x79be55f7", callData = callData))

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(yieldDepositType(tokenContract = USDC, moduleAddress = ROUTER))
        }

        @Test
        fun `GIVEN exit call with a decodable token WHEN detect THEN exit of that token`() = runTest {
            // Arrange
            val callData = EthereumYieldSupplyExitCallData(tokenContractAddress = USDC).dataHex
            val transaction = transaction(call = call(methodId = "0xc65e6dcf", callData = callData))

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(
                yieldExitType(tokenContract = USDC, moduleAddress = ROUTER),
            )
        }

        @Test
        fun `GIVEN enter call wrapped in an upgrade WHEN detect THEN the wrapped call is named`() = runTest {
            // Arrange
            val inner = EthereumYieldSupplyEnterCallData(tokenContractAddress = USDC).dataHex
            val callData = EthereumYieldSupplyUpgradeToAndCallCallData(
                newImplementation = NEW_IMPLEMENTATION,
                innerCallData = CompiledSmartContractCallData(inner.removePrefix("0x").hexToBytesOrNull()!!),
            ).dataHex
            val transaction = transaction(call = call(methodId = UPGRADE_TO_AND_CALL, callData = callData))

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(yieldDepositType(tokenContract = USDC, moduleAddress = ROUTER))
        }

        @Test
        fun `GIVEN upgrade of something that is no yield module WHEN detect THEN contract call`() = runTest {
            // Arrange
            val callData = EthereumYieldSupplyUpgradeToAndCallCallData(
                newImplementation = NEW_IMPLEMENTATION,
                innerCallData = CompiledSmartContractCallData(byteArrayOf(1, 2, 3, 4)),
            ).dataHex
            val transaction = transaction(call = call(methodId = UPGRADE_TO_AND_CALL, callData = callData))

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(unknown(UPGRADE_TO_AND_CALL))
        }

        @Test
        fun `GIVEN partial native withdrawal with an amount WHEN detect THEN withdrawal of that amount`() = runTest {
            // Arrange
            val callData = EthereumYieldSupplyWithdrawNativeCallData(
                Amount(value = BigDecimal.ONE, blockchain = Blockchain.Polygon),
            ).dataHex
            val transaction = transaction(call = call(methodId = "0x84276d81", callData = callData))

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(
                yieldWithdrawType(
                    requestedAmount = BigDecimal.ONE.setScale(coin.decimals),
                    moduleAddress = ROUTER,
                ),
            )
        }

        @Test
        fun `GIVEN yield send paid out by a yield module WHEN detect THEN withdrawal of the token paid out`() = runTest {
            // Arrange
            val transaction = transaction(
                tokenTransfers = listOf(
                    tokenTransfer(isOutgoing = false, counterparty = YIELD_MODULE, methodId = YIELD_SEND),
                ),
            )

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(
                yieldWithdrawType(
                    tokenContract = USDC,
                    amount = usdc(BigDecimal.TEN),
                    moduleAddress = YIELD_MODULE,
                ),
            )
        }

        @Test
        fun `GIVEN yield send to a module that is not the account's WHEN detect THEN transfer`() = runTest {
            // Arrange
            val transaction = transaction(
                call = call(methodId = YIELD_SEND),
                tokenTransfers = listOf(tokenTransfer(isOutgoing = true, counterparty = OTHER_MODULE)),
            )

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(
                transferType(usdc(BigDecimal.TEN), isOutgoing = true, counterparty = OTHER_MODULE),
            )
        }

        @Test
        fun `GIVEN account with no yield module WHEN token is paid out by some module THEN transfer`() = runTest {
            // Arrange
            coEvery { yieldModuleAddressProvider.getOrFetch(any(), any()) } returns null
            val transaction = transaction(
                call = call(methodId = YIELD_SEND),
                tokenTransfers = listOf(tokenTransfer(isOutgoing = false, counterparty = YIELD_MODULE)),
            )

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(
                transferType(usdc(BigDecimal.TEN), isOutgoing = false, counterparty = YIELD_MODULE),
            )
        }

        @Test
        fun `GIVEN yield module lookup that fails WHEN detect THEN the other rules still work`() = runTest {
            // Arrange
            coEvery { yieldModuleAddressProvider.getOrFetch(any(), any()) } throws IllegalStateException("no node")
            val transaction = transaction(call = call(value = BigDecimal.ONE))

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(
                transferType(coinAmount(BigDecimal.ONE), isOutgoing = true, counterparty = ROUTER),
            )
        }

        @Test
        fun `GIVEN detector for a wallet and a network WHEN created THEN the module of that wallet and network is asked`() =
            runTest {
                // Arrange
                val transaction = transaction(call = call(value = BigDecimal.ONE))

                // Act
                detect(transaction)

                // Assert
                coVerify(exactly = 1) { yieldModuleAddressProvider.getOrFetch(USER_WALLET_ID, coin.network) }
            }
    }

    @Nested
    inner class YieldAmounts {

        @Test
        fun `GIVEN enter of a token with the token sent to the module WHEN detect THEN deposit of the amount sent`() =
            runTest {
                // Arrange
                val callData = EthereumYieldSupplyEnterCallData(tokenContractAddress = USDC).dataHex
                val transaction = transaction(
                    call = call(methodId = "0x79be55f7", callData = callData, to = YIELD_MODULE),
                    tokenTransfers = listOf(
                        tokenTransfer(isOutgoing = true, amount = BigDecimal("5"), counterparty = YIELD_MODULE),
                    ),
                )

                // Act
                val actual = typeOf(transaction)

                // Assert
                assertThat(actual).isEqualTo(
                    yieldDepositType(
                        tokenContract = USDC,
                        amount = usdc(BigDecimal("5")),
                        moduleAddress = YIELD_MODULE,
                    ),
                )
            }

        @Test
        fun `GIVEN native enter with the coin sent to the module WHEN detect THEN deposit of that coin`() = runTest {
            // Arrange
            val transaction = transaction(
                call = call(methodId = "0x0921ecd4", value = BigDecimal("2"), to = YIELD_MODULE),
            )

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(
                yieldDepositType(amount = coinAmount(BigDecimal("2")), moduleAddress = YIELD_MODULE),
            )
        }

        @Test
        fun `GIVEN enter that sent the coin and a token WHEN detect THEN the first is taken, the other skipped`() =
            runTest {
                // Arrange
                val transaction = transaction(
                    call = call(methodId = "0x0921ecd4", value = BigDecimal.ONE, to = YIELD_MODULE),
                    tokenTransfers = listOf(tokenTransfer(isOutgoing = true, counterparty = YIELD_MODULE)),
                )

                // Act
                val actual = typeOf(transaction)

                // Assert
                assertThat(actual).isEqualTo(
                    yieldDepositType(amount = coinAmount(BigDecimal.ONE), moduleAddress = YIELD_MODULE),
                )
            }

        @Test
        fun `GIVEN enter that failed and moved nothing WHEN detect THEN deposit of the token with no amount`() =
            runTest {
                // Arrange
                val callData = EthereumYieldSupplyEnterCallData(tokenContractAddress = USDC).dataHex
                val transaction = transaction(
                    call = call(
                        methodId = "0x79be55f7",
                        callData = callData,
                        to = YIELD_MODULE,
                        status = TxInfo.TransactionStatus.Failed,
                    ),
                )

                // Act
                val actual = typeOf(transaction)

                // Assert
                assertThat(actual).isEqualTo(
                    yieldDepositType(tokenContract = USDC, amount = null, moduleAddress = YIELD_MODULE),
                )
            }

        @Test
        fun `GIVEN top up of somebody else with the account's token transfer WHEN detect THEN the account's module`() =
            runTest {
                // Arrange
                val transaction = transaction(
                    tokenTransfers = listOf(
                        tokenTransfer(
                            isOutgoing = true,
                            amount = BigDecimal("3"),
                            counterparty = YIELD_MODULE,
                            methodId = "0xb9de6a93",
                        ),
                    ),
                )

                // Act
                val actual = typeOf(transaction)

                // Assert
                assertThat(actual).isEqualTo(
                    yieldTopUpType(amount = usdc(BigDecimal("3")), moduleAddress = YIELD_MODULE),
                )
            }

        @Test
        fun `GIVEN enter of somebody else with the account's token transfer WHEN detect THEN the account's module`() =
            runTest {
                // Arrange
                val callData = EthereumYieldSupplyEnterCallData(tokenContractAddress = USDC).dataHex
                val transaction = transaction(
                    tokenTransfers = listOf(
                        tokenTransfer(
                            isOutgoing = true,
                            amount = BigDecimal("5"),
                            counterparty = YIELD_MODULE,
                            methodId = "0x79be55f7",
                            callData = callData,
                        ),
                    ),
                )

                // Act
                val actual = typeOf(transaction)

                // Assert
                assertThat(actual).isEqualTo(
                    yieldDepositType(
                        tokenContract = USDC,
                        amount = usdc(BigDecimal("5")),
                        moduleAddress = YIELD_MODULE,
                    ),
                )
            }

        @Test
        fun `GIVEN top up with legs of the first asset around another one WHEN detect THEN the first is summed`() =
            runTest {
                // Arrange
                val transaction = transaction(
                    call = call(methodId = "0xb9de6a93", to = YIELD_MODULE),
                    tokenTransfers = listOf(
                        tokenTransfer(isOutgoing = true, amount = BigDecimal("2"), counterparty = YIELD_MODULE),
                        tokenTransfer(
                            token = DAI_TOKEN,
                            isOutgoing = true,
                            amount = BigDecimal("5"),
                            counterparty = YIELD_MODULE,
                        ),
                        tokenTransfer(isOutgoing = true, amount = BigDecimal("1"), counterparty = YIELD_MODULE),
                    ),
                )

                // Act
                val actual = typeOf(transaction)

                // Assert
                assertThat(actual).isEqualTo(
                    yieldTopUpType(amount = usdc(BigDecimal("3")), moduleAddress = YIELD_MODULE),
                )
            }

        @Test
        fun `GIVEN enter that paid the gasless fee in the supplied token WHEN detect THEN the fee is not supplied`() =
            runTest {
                // Arrange
                val callData = EthereumYieldSupplyEnterCallData(tokenContractAddress = USDC).dataHex
                val transaction = transaction(
                    call = call(methodId = "0x79be55f7", callData = callData, to = YIELD_MODULE),
                    tokenTransfers = listOf(
                        tokenTransfer(isOutgoing = true, amount = BigDecimal("5"), counterparty = YIELD_MODULE),
                        tokenTransfer(isOutgoing = true, amount = BigDecimal("0.5"), counterparty = FEE_COLLECTOR),
                    ),
                )

                // Act
                val actual = typeOf(transaction)

                // Assert
                assertThat(actual).isEqualTo(
                    yieldDepositType(
                        tokenContract = USDC,
                        amount = usdc(BigDecimal("5")),
                        moduleAddress = YIELD_MODULE,
                    ),
                )
            }

        @Test
        fun `GIVEN top up with the token sent to the module WHEN detect THEN top up of the amount sent`() = runTest {
            // Arrange
            val transaction = transaction(
                call = call(methodId = "0xb9de6a93", to = YIELD_MODULE),
                tokenTransfers = listOf(
                    tokenTransfer(isOutgoing = true, amount = BigDecimal("3"), counterparty = YIELD_MODULE),
                ),
            )

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(
                yieldTopUpType(amount = usdc(BigDecimal("3")), moduleAddress = YIELD_MODULE),
            )
        }

        @Test
        fun `GIVEN exit with the token coming from the module WHEN detect THEN exit of the amount`() =
            runTest {
                // Arrange
                val callData = EthereumYieldSupplyExitCallData(tokenContractAddress = USDC).dataHex
                val transaction = transaction(
                    call = call(methodId = "0xc65e6dcf", callData = callData, to = YIELD_MODULE),
                    tokenTransfers = listOf(
                        tokenTransfer(isOutgoing = false, amount = BigDecimal("12"), counterparty = YIELD_MODULE),
                    ),
                )

                // Act
                val actual = typeOf(transaction)

                // Assert
                assertThat(actual).isEqualTo(
                    yieldExitType(
                        tokenContract = USDC,
                        amount = usdc(BigDecimal("12")),
                        moduleAddress = YIELD_MODULE,
                    ),
                )
            }

        @Test
        fun `GIVEN exit with two assets from the module WHEN detect THEN the first is taken, the other skipped`() =
            runTest {
                // Arrange
                val callData = EthereumYieldSupplyExitCallData(tokenContractAddress = USDC).dataHex
                val transaction = transaction(
                    call = call(methodId = "0xc65e6dcf", callData = callData, to = YIELD_MODULE),
                    tokenTransfers = listOf(
                        tokenTransfer(isOutgoing = false, amount = BigDecimal("12"), counterparty = YIELD_MODULE),
                        tokenTransfer(
                            token = DAI_TOKEN,
                            isOutgoing = false,
                            amount = BigDecimal("3"),
                            counterparty = YIELD_MODULE,
                        ),
                    ),
                )

                // Act
                val actual = typeOf(transaction)

                // Assert
                assertThat(actual).isEqualTo(
                    yieldExitType(
                        tokenContract = USDC,
                        amount = usdc(BigDecimal("12")),
                        moduleAddress = YIELD_MODULE,
                    ),
                )
            }

        @Test
        fun `GIVEN partial native withdrawal with the coin coming from the module WHEN detect THEN amount paid out`() =
            runTest {
                // Arrange
                val callData = EthereumYieldSupplyWithdrawNativeCallData(
                    Amount(value = BigDecimal.ONE, blockchain = Blockchain.Polygon),
                ).dataHex
                val transaction = transaction(
                    call = call(methodId = "0x84276d81", callData = callData, to = YIELD_MODULE),
                    internalTransfers = listOf(
                        internalTransfer(amount = BigDecimal("0.999"), counterparty = YIELD_MODULE),
                    ),
                )

                // Act
                val actual = typeOf(transaction)

                // Assert
                assertThat(actual).isEqualTo(
                    yieldWithdrawType(
                        requestedAmount = BigDecimal.ONE.setScale(coin.decimals),
                        amount = coinAmount(BigDecimal("0.999")),
                        moduleAddress = YIELD_MODULE,
                    ),
                )
            }

        @Test
        fun `GIVEN native exit with the coin coming from the module WHEN detect THEN exit of the coin`() =
            runTest {
                // Arrange
                val transaction = transaction(
                    call = call(methodId = "0x4423380d", to = YIELD_MODULE),
                    internalTransfers = listOf(internalTransfer(amount = BigDecimal("3"), counterparty = YIELD_MODULE)),
                )

                // Act
                val actual = typeOf(transaction)

                // Assert
                assertThat(actual).isEqualTo(
                    yieldExitType(
                        amount = coinAmount(BigDecimal("3")),
                        moduleAddress = YIELD_MODULE,
                    ),
                )
            }
    }

    @Nested
    inner class YieldSends {

        @Test
        fun `GIVEN yield send paid out by the module and sent on WHEN detect THEN transfer with the withdrawal`() =
            runTest {
                // Arrange
                val transaction = transaction(
                    call = call(methodId = YIELD_SEND, to = YIELD_MODULE),
                    tokenTransfers = listOf(
                        tokenTransfer(isOutgoing = false, counterparty = YIELD_MODULE),
                        tokenTransfer(isOutgoing = true, amount = BigDecimal("8"), counterparty = RECIPIENT),
                    ),
                )

                // Act
                val actual = detect(transaction)

                // Assert
                assertThat(actual).isEqualTo(
                    transferType(
                        amount = usdc(BigDecimal("8")),
                        isOutgoing = true,
                        counterparty = RECIPIENT,
                        yieldWithdrawal = usdcWithdrawn(BigDecimal.TEN),
                    ) to TxFeeType.Network(fee = coinAmount(BigDecimal("0.001"))),
                )
            }

        @Test
        fun `GIVEN yield send that brought two assets from the module WHEN detect THEN the first one is taken`() =
            runTest {
                // Arrange
                val transaction = transaction(
                    call = call(methodId = YIELD_SEND, to = YIELD_MODULE),
                    tokenTransfers = listOf(
                        tokenTransfer(isOutgoing = false, counterparty = YIELD_MODULE),
                        tokenTransfer(
                            token = DAI_TOKEN,
                            isOutgoing = false,
                            amount = BigDecimal("3"),
                            counterparty = YIELD_MODULE,
                        ),
                    ),
                )

                // Act
                val actual = typeOf(transaction)

                // Assert
                assertThat(actual).isEqualTo(usdcWithdrawn(BigDecimal.TEN))
            }

        @Test
        fun `GIVEN yield send with legs of the first asset around another one WHEN detect THEN the first is summed`() =
            runTest {
                // Arrange
                val transaction = transaction(
                    call = call(methodId = YIELD_SEND, to = YIELD_MODULE),
                    tokenTransfers = listOf(
                        tokenTransfer(isOutgoing = false, amount = BigDecimal("6"), counterparty = YIELD_MODULE),
                        tokenTransfer(
                            token = DAI_TOKEN,
                            isOutgoing = false,
                            amount = BigDecimal("3"),
                            counterparty = YIELD_MODULE,
                        ),
                        tokenTransfer(isOutgoing = false, amount = BigDecimal("4"), counterparty = YIELD_MODULE),
                    ),
                )

                // Act
                val actual = typeOf(transaction)

                // Assert
                assertThat(actual).isEqualTo(usdcWithdrawn(BigDecimal.TEN))
            }

        @Test
        fun `GIVEN yield send that brought a token from another address WHEN detect THEN transfer`() = runTest {
            // Arrange
            val transaction = transaction(
                call = call(methodId = YIELD_SEND, to = YIELD_MODULE),
                tokenTransfers = listOf(tokenTransfer(isOutgoing = false, counterparty = OTHER_MODULE)),
            )

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(
                transferType(usdc(BigDecimal.TEN), isOutgoing = false, counterparty = OTHER_MODULE),
            )
        }
    }

    @Nested
    inner class YieldSendByCallData {

        @Test
        fun `GIVEN a failed send of the account, token cached WHEN detect THEN transfer read from the call`() =
            runTest {
                // Arrange
                cachedTokens.value = setOf(usdcToken)
                val transaction = transaction(
                    call = call(
                        methodId = YIELD_SEND,
                        callData = moduleSendCalldata(USDC, RECIPIENT, amountHex = "4c4b40"),
                        to = YIELD_MODULE,
                        status = TxInfo.TransactionStatus.Failed,
                    ),
                )

                // Act
                val actual = detect(transaction)

                // Assert
                assertThat(actual).isEqualTo(
                    transferType(
                        amount = tokenAmount(usdcToken, BigDecimal("5.000000")),
                        isOutgoing = true,
                        counterparty = RECIPIENT,
                    ) to TxFeeType.Network(fee = coinAmount(BigDecimal("0.001"))),
                )
            }

        @Test
        fun `GIVEN a failed send of the account, token in a record WHEN detect THEN transfer in that token`() =
            runTest {
                // Arrange
                val transaction = transaction(
                    call = call(
                        methodId = YIELD_SEND,
                        callData = moduleSendCalldata(USDC, RECIPIENT, amountHex = "4c4b40"),
                        to = YIELD_MODULE,
                        status = TxInfo.TransactionStatus.Failed,
                    ),
                    tokenTransfers = listOf(tokenTransfer(amount = BigDecimal.ZERO, isOutgoing = true)),
                )

                // Act
                val actual = typeOf(transaction)

                // Assert
                assertThat(actual).isEqualTo(
                    transferType(usdc(BigDecimal("5.000000")), isOutgoing = true, counterparty = RECIPIENT),
                )
            }

        @Test
        fun `GIVEN a failed send of the account with an unknown token WHEN detect THEN contract call, token asked`() =
            runTest {
                // Arrange
                val transaction = transaction(
                    call = call(
                        methodId = YIELD_SEND,
                        callData = moduleSendCalldata(USDC, RECIPIENT, amountHex = "4c4b40"),
                        to = YIELD_MODULE,
                        status = TxInfo.TransactionStatus.Failed,
                    ),
                )

                // Act
                val actual = typeOf(transaction)

                // Assert
                assertThat(actual).isEqualTo(unknown(YIELD_SEND))
                verify(exactly = 1) {
                    tokenInfoRepository.fetchMissing(setOf(ExpressAsset.ID(coin.network.rawId, USDC)))
                }
            }

        @Test
        fun `GIVEN yield send to the account in a call of someone else WHEN detect THEN a contract call`() = runTest {
            // Arrange
            cachedTokens.value = setOf(usdcToken)
            val transaction = transaction(
                tokenTransfers = listOf(
                    tokenTransfer(
                        amount = BigDecimal.ZERO,
                        methodId = YIELD_SEND,
                        callData = moduleSendCalldata(USDC, ADDRESS, amountHex = "4c4b40"),
                    ),
                ),
            )

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(unknown(YIELD_SEND))
        }

        @Test
        fun `GIVEN yield send between others WHEN detect THEN a contract call`() = runTest {
            // Arrange
            cachedTokens.value = setOf(usdcToken)
            val transaction = transaction(
                tokenTransfers = listOf(
                    tokenTransfer(
                        amount = BigDecimal.ZERO,
                        methodId = YIELD_SEND,
                        callData = moduleSendCalldata(USDC, RECIPIENT, amountHex = "4c4b40"),
                    ),
                ),
            )

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(unknown(YIELD_SEND))
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class YieldSendCallDataThatDoesNotDecode {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN failed yield send whose call data does not decode WHEN detect THEN a contract call`(
            callData: String,
        ) = runTest {
            // Arrange
            cachedTokens.value = setOf(usdcToken)
            val transaction = transaction(
                call = call(
                    methodId = YIELD_SEND,
                    callData = callData,
                    to = YIELD_MODULE,
                    status = TxInfo.TransactionStatus.Failed,
                ),
            )

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(unknown(YIELD_SEND))
        }

        private fun provideTestModels() = listOf(
            moduleSendCalldata(USDC, RECIPIENT, amountHex = "4c4b40").take(MODULE_SEND_CUT_LENGTH),
            moduleSendCalldata(ZERO_ADDRESS, RECIPIENT, amountHex = "4c4b40"),
            moduleSendCalldata(USDC, ZERO_ADDRESS, amountHex = "4c4b40"),
            moduleSendCalldata(USDC, RECIPIENT, amountHex = "4c4b40") + "00",
        )
    }

    @Nested
    inner class YieldSwaps {

        private val legsOfSwapFromYield = listOf(
            tokenTransfer(isOutgoing = false, counterparty = YIELD_MODULE),
            tokenTransfer(isOutgoing = true, counterparty = ROUTER),
            tokenTransfer(token = DAI_TOKEN, amount = BigDecimal("3"), counterparty = ROUTER),
        )

        @Test
        fun `GIVEN known swap of a supplied token WHEN detect THEN the module payout is no side but is carried`() =
            runTest {
                // Arrange
                val transaction = transaction(
                    call = call(methodId = SWAP),
                    tokenTransfers = legsOfSwapFromYield,
                )

                // Act
                val actual = typeOf(transaction)

                // Assert
                assertThat(actual).isEqualTo(
                    TxType.Swap(
                        from = usdc(BigDecimal.TEN),
                        to = dai(BigDecimal("3")),
                        yieldWithdrawal = usdcWithdrawn(BigDecimal.TEN),
                    ),
                )
            }

        @Test
        fun `GIVEN guessed swap of a supplied token WHEN detect THEN the module payout is no side but is carried`() =
            runTest {
                // Arrange
                val transaction = transaction(
                    call = call(methodId = "0x9fbf10fc", functionName = "swap(address,tuple,bytes)"),
                    tokenTransfers = legsOfSwapFromYield,
                )

                // Act
                val actual = typeOf(transaction)

                // Assert
                assertThat(actual).isEqualTo(
                    TxType.Swap(
                        from = usdc(BigDecimal.TEN),
                        to = dai(BigDecimal("3")),
                        heuristic = TxType.Swap.Heuristic(methodId = "0x9fbf10fc", methodName = "swap"),
                        yieldWithdrawal = usdcWithdrawn(BigDecimal.TEN),
                    ),
                )
            }

        @Test
        fun `GIVEN account with no yield module WHEN known swap of a supplied token THEN the received side is empty`() =
            runTest {
                // Arrange
                coEvery { yieldModuleAddressProvider.getOrFetch(any(), any()) } returns null
                val transaction = transaction(
                    call = call(methodId = SWAP),
                    tokenTransfers = legsOfSwapFromYield,
                )

                // Act
                val actual = typeOf(transaction)

                // Assert
                assertThat(actual).isEqualTo(TxType.Swap(from = usdc(BigDecimal.TEN), to = null))
            }

        @Test
        fun `GIVEN account with no yield module WHEN guessed swap of a supplied token THEN contract call`() = runTest {
            // Arrange
            coEvery { yieldModuleAddressProvider.getOrFetch(any(), any()) } returns null
            val transaction = transaction(
                call = call(methodId = "0x9fbf10fc", functionName = "swap(address,tuple,bytes)"),
                tokenTransfers = legsOfSwapFromYield,
            )

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(contractCall("0x9fbf10fc", "swap"))
        }

        @Test
        fun `GIVEN known swap with a payout from an address that is not the module WHEN detect THEN it is a side`() =
            runTest {
                // Arrange
                val transaction = transaction(
                    call = call(methodId = SWAP),
                    tokenTransfers = legsOfSwapFromYield.map { transfer ->
                        if (transfer.from == YIELD_MODULE) {
                            tokenTransfer(isOutgoing = false, counterparty = OTHER_MODULE)
                        } else {
                            transfer
                        }
                    },
                )

                // Act
                val actual = typeOf(transaction)

                // Assert
                assertThat(actual).isEqualTo(TxType.Swap(from = usdc(BigDecimal.TEN), to = null))
            }
    }

    @Nested
    inner class YieldFromPool {

        private val legsOfSwapFromYield = listOf(
            tokenTransfer(isOutgoing = false, counterparty = YIELD_POOL),
            tokenTransfer(isOutgoing = true, counterparty = ROUTER),
            tokenTransfer(token = DAI_TOKEN, amount = BigDecimal("3"), counterparty = ROUTER),
        )

        @Test
        fun `GIVEN exit with the token coming from the pool WHEN detect THEN exit of that amount`() =
            runTest {
                // Arrange
                val callData = EthereumYieldSupplyExitCallData(tokenContractAddress = USDC).dataHex
                val transaction = transaction(
                    call = call(methodId = "0xc65e6dcf", callData = callData, to = YIELD_MODULE),
                    tokenTransfers = listOf(
                        tokenTransfer(isOutgoing = false, amount = BigDecimal("12"), counterparty = YIELD_POOL),
                    ),
                )

                // Act
                val actual = typeOf(transaction)

                // Assert
                assertThat(actual).isEqualTo(
                    yieldExitType(
                        tokenContract = USDC,
                        amount = usdc(BigDecimal("12")),
                        moduleAddress = YIELD_MODULE,
                    ),
                )
            }

        @Test
        fun `GIVEN account with no yield module WHEN exit with the token from the pool THEN the pool is still split`() =
            runTest {
                // Arrange
                coEvery { yieldModuleAddressProvider.getOrFetch(any(), any()) } returns null
                val callData = EthereumYieldSupplyExitCallData(tokenContractAddress = USDC).dataHex
                val transaction = transaction(
                    call = call(methodId = "0xc65e6dcf", callData = callData, to = YIELD_MODULE),
                    tokenTransfers = listOf(
                        tokenTransfer(isOutgoing = false, amount = BigDecimal("12"), counterparty = YIELD_POOL),
                    ),
                )

                // Act
                val actual = typeOf(transaction)

                // Assert
                assertThat(actual).isEqualTo(
                    yieldExitType(
                        tokenContract = USDC,
                        amount = usdc(BigDecimal("12")),
                        moduleAddress = YIELD_MODULE,
                    ),
                )
            }

        @Test
        fun `GIVEN yield send that only brought a token from the pool WHEN detect THEN withdrawal of the target`() =
            runTest {
                // Arrange
                val transaction = transaction(
                    call = call(methodId = YIELD_SEND, to = YIELD_MODULE),
                    tokenTransfers = listOf(tokenTransfer(isOutgoing = false, counterparty = YIELD_POOL)),
                )

                // Act
                val actual = typeOf(transaction)

                // Assert
                assertThat(actual).isEqualTo(
                    yieldWithdrawType(
                        tokenContract = USDC,
                        amount = usdc(BigDecimal.TEN),
                        moduleAddress = YIELD_MODULE,
                    ),
                )
            }

        @Test
        fun `GIVEN yield send of the pool with no call of the account WHEN detect THEN the module of the account`() =
            runTest {
                // Arrange
                val transaction = transaction(
                    tokenTransfers = listOf(
                        tokenTransfer(isOutgoing = false, counterparty = YIELD_POOL, methodId = YIELD_SEND),
                    ),
                )

                // Act
                val actual = typeOf(transaction)

                // Assert
                assertThat(actual).isEqualTo(
                    yieldWithdrawType(
                        tokenContract = USDC,
                        amount = usdc(BigDecimal.TEN),
                        moduleAddress = YIELD_MODULE,
                    ),
                )
            }

        @Test
        fun `GIVEN yield send that sent a token on and got the pool payout WHEN detect THEN transfer with it`() =
            runTest {
                // Arrange
                val transaction = transaction(
                    call = call(methodId = YIELD_SEND, to = YIELD_MODULE),
                    tokenTransfers = listOf(
                        tokenTransfer(isOutgoing = true, amount = BigDecimal("1.5"), counterparty = RECIPIENT),
                        tokenTransfer(isOutgoing = false, amount = BigDecimal("1.475956"), counterparty = YIELD_POOL),
                    ),
                )

                // Act
                val actual = detect(transaction)

                // Assert
                assertThat(actual).isEqualTo(
                    transferType(
                        amount = usdc(BigDecimal("1.5")),
                        isOutgoing = true,
                        counterparty = RECIPIENT,
                        yieldWithdrawal = usdcWithdrawn(BigDecimal("1.475956")),
                    ) to TxFeeType.Network(fee = coinAmount(BigDecimal("0.001"))),
                )
            }

        @Test
        fun `GIVEN gasless send from yield paid out by the pool WHEN detect THEN transfer paid with the gasless fee`() =
            runTest {
                // Arrange
                val transaction = transaction(
                    tokenTransfers = listOf(
                        tokenTransfer(
                            isOutgoing = false,
                            amount = BigDecimal("8"),
                            counterparty = YIELD_POOL,
                            methodId = GASLESS,
                        ),
                        tokenTransfer(
                            isOutgoing = true,
                            amount = BigDecimal("8"),
                            counterparty = RECIPIENT,
                            methodId = GASLESS,
                        ),
                        tokenTransfer(
                            token = DAI_TOKEN,
                            isOutgoing = true,
                            amount = BigDecimal.ONE,
                            counterparty = FEE_COLLECTOR,
                            methodId = GASLESS,
                        ),
                    ),
                )

                // Act
                val actual = detect(transaction)

                // Assert
                assertThat(actual).isEqualTo(
                    transferType(
                        amount = usdc(BigDecimal("8")),
                        isOutgoing = true,
                        counterparty = RECIPIENT,
                        yieldWithdrawal = usdcWithdrawn(BigDecimal("8")),
                    ) to TxFeeType.Gasless(fee = dai(BigDecimal.ONE)),
                )
            }

        @Test
        fun `GIVEN gasless transaction with the pool payout and the fee WHEN detect THEN withdrawal of the module`() =
            runTest {
                // Arrange
                val transaction = transaction(
                    tokenTransfers = listOf(
                        tokenTransfer(isOutgoing = false, counterparty = YIELD_POOL, methodId = GASLESS),
                        tokenTransfer(isOutgoing = true, counterparty = FEE_COLLECTOR, methodId = GASLESS),
                    ),
                )

                // Act
                val actual = detect(transaction)

                // Assert
                assertThat(actual).isEqualTo(
                    yieldWithdrawType(
                        tokenContract = USDC,
                        amount = usdc(BigDecimal.TEN),
                        moduleAddress = YIELD_MODULE,
                    ) to TxFeeType.Gasless(fee = usdc(BigDecimal.TEN)),
                )
            }

        @Test
        fun `GIVEN known swap of a supplied token paid out by the pool WHEN detect THEN the pool is carried`() =
            runTest {
                // Arrange
                val transaction = transaction(call = call(methodId = SWAP), tokenTransfers = legsOfSwapFromYield)

                // Act
                val actual = typeOf(transaction)

                // Assert
                assertThat(actual).isEqualTo(
                    TxType.Swap(
                        from = usdc(BigDecimal.TEN),
                        to = dai(BigDecimal("3")),
                        yieldWithdrawal = usdcWithdrawn(BigDecimal.TEN),
                    ),
                )
            }

        @Test
        fun `GIVEN guessed swap of a supplied token paid out by the pool WHEN detect THEN the pool is carried`() =
            runTest {
                // Arrange
                val transaction = transaction(
                    call = call(methodId = "0x9fbf10fc", functionName = "swap(address,tuple,bytes)"),
                    tokenTransfers = legsOfSwapFromYield,
                )

                // Act
                val actual = typeOf(transaction)

                // Assert
                assertThat(actual).isEqualTo(
                    TxType.Swap(
                        from = usdc(BigDecimal.TEN),
                        to = dai(BigDecimal("3")),
                        heuristic = TxType.Swap.Heuristic(methodId = "0x9fbf10fc", methodName = "swap"),
                        yieldWithdrawal = usdcWithdrawn(BigDecimal.TEN),
                    ),
                )
            }

        @Test
        fun `GIVEN account with no yield module WHEN known swap paid out by the pool THEN the pool is no payout`() =
            runTest {
                // Arrange
                coEvery { yieldModuleAddressProvider.getOrFetch(any(), any()) } returns null
                val transaction = transaction(call = call(methodId = SWAP), tokenTransfers = legsOfSwapFromYield)

                // Act
                val actual = typeOf(transaction)

                // Assert
                assertThat(actual).isEqualTo(TxType.Swap(from = usdc(BigDecimal.TEN), to = null))
            }

        @Test
        fun `GIVEN account with no yield module WHEN guessed swap paid out by the pool THEN contract call`() =
            runTest {
                // Arrange
                coEvery { yieldModuleAddressProvider.getOrFetch(any(), any()) } returns null
                val transaction = transaction(
                    call = call(methodId = "0x9fbf10fc", functionName = "swap(address,tuple,bytes)"),
                    tokenTransfers = legsOfSwapFromYield,
                )

                // Act
                val actual = typeOf(transaction)

                // Assert
                assertThat(actual).isEqualTo(contractCall("0x9fbf10fc", "swap"))
            }

        @Test
        fun `GIVEN account with no yield module WHEN gasless call with the pool and fee THEN the pool is no payout`() =
            runTest {
                // Arrange
                coEvery { yieldModuleAddressProvider.getOrFetch(any(), any()) } returns null
                val transaction = transaction(
                    tokenTransfers = listOf(
                        tokenTransfer(isOutgoing = false, counterparty = YIELD_POOL, methodId = GASLESS),
                        tokenTransfer(isOutgoing = true, counterparty = FEE_COLLECTOR, methodId = GASLESS),
                    ),
                )

                // Act
                val actual = detect(transaction)

                // Assert
                assertThat(actual).isEqualTo(
                    transferType(usdc(BigDecimal.TEN), isOutgoing = false, counterparty = YIELD_POOL) to
                        TxFeeType.Gasless(fee = usdc(BigDecimal.TEN)),
                )
            }

        @Test
        fun `GIVEN account with no yield module WHEN yield send brought only the pool payout THEN call target`() =
            runTest {
                // Arrange
                coEvery { yieldModuleAddressProvider.getOrFetch(any(), any()) } returns null
                val transaction = transaction(
                    call = call(methodId = YIELD_SEND, to = YIELD_MODULE),
                    tokenTransfers = listOf(tokenTransfer(isOutgoing = false, counterparty = YIELD_POOL)),
                )

                // Act
                val actual = typeOf(transaction)

                // Assert
                assertThat(actual).isEqualTo(usdcWithdrawn(BigDecimal.TEN, moduleAddress = YIELD_MODULE))
            }

        @Test
        fun `GIVEN exit with the token from an address the list lacks WHEN detect THEN that token is paid out`() =
            runTest {
                // Arrange
                val callData = EthereumYieldSupplyExitCallData(tokenContractAddress = USDC).dataHex
                val transaction = transaction(
                    call = call(methodId = "0xc65e6dcf", callData = callData, to = YIELD_MODULE),
                    tokenTransfers = listOf(tokenTransfer(isOutgoing = false, counterparty = UNLISTED_POOL)),
                )

                // Act
                val actual = typeOf(transaction)

                // Assert
                assertThat(actual).isEqualTo(
                    yieldExitType(
                        tokenContract = USDC,
                        amount = usdc(BigDecimal.TEN),
                        moduleAddress = YIELD_MODULE,
                    ),
                )
            }

        @Test
        fun `GIVEN native exit with the coin from an address the list lacks WHEN detect THEN coin is paid out`() =
            runTest {
                // Arrange
                val transaction = transaction(
                    call = call(methodId = "0x4423380d", to = YIELD_MODULE),
                    internalTransfers = listOf(internalTransfer(amount = BigDecimal("3"), counterparty = COUNTERPARTY)),
                )

                // Act
                val actual = typeOf(transaction)

                // Assert
                assertThat(actual).isEqualTo(
                    yieldExitType(
                        amount = coinAmount(BigDecimal("3")),
                        moduleAddress = YIELD_MODULE,
                    ),
                )
            }

        @Test
        fun `GIVEN pool payout of two assets and a token sent on WHEN detect THEN the first asset is carried`() =
            runTest {
                // Arrange
                val transaction = transaction(
                    call = call(methodId = YIELD_SEND, to = YIELD_MODULE),
                    tokenTransfers = listOf(
                        tokenTransfer(isOutgoing = false, counterparty = YIELD_POOL),
                        tokenTransfer(
                            token = DAI_TOKEN,
                            isOutgoing = false,
                            amount = BigDecimal("3"),
                            counterparty = YIELD_POOL,
                        ),
                        tokenTransfer(isOutgoing = true, amount = BigDecimal("8"), counterparty = RECIPIENT),
                    ),
                )

                // Act
                val actual = typeOf(transaction)

                // Assert
                assertThat(actual).isEqualTo(
                    transferType(
                        amount = usdc(BigDecimal("8")),
                        isOutgoing = true,
                        counterparty = RECIPIENT,
                        yieldWithdrawal = usdcWithdrawn(BigDecimal.TEN),
                    ),
                )
            }

        @Test
        fun `GIVEN account with no yield module WHEN yield send got the pool payout and sent on THEN call target`() =
            runTest {
                // Arrange
                coEvery { yieldModuleAddressProvider.getOrFetch(any(), any()) } returns null
                val transaction = transaction(
                    call = call(methodId = YIELD_SEND, to = YIELD_MODULE),
                    tokenTransfers = listOf(
                        tokenTransfer(isOutgoing = true, amount = BigDecimal("1.5"), counterparty = RECIPIENT),
                        tokenTransfer(isOutgoing = false, amount = BigDecimal("1.475956"), counterparty = YIELD_POOL),
                    ),
                )

                // Act
                val actual = typeOf(transaction)

                // Assert
                assertThat(actual).isEqualTo(
                    transferType(
                        amount = usdc(BigDecimal("1.5")),
                        isOutgoing = true,
                        counterparty = RECIPIENT,
                        yieldWithdrawal = usdcWithdrawn(BigDecimal("1.475956"), YIELD_MODULE),
                    ),
                )
            }

        @Test
        fun `GIVEN call of somebody else that only paid the account from the pool WHEN detect THEN no withdrawal`() =
            runTest {
                // Arrange
                val transaction = transaction(
                    tokenTransfers = listOf(
                        tokenTransfer(
                            isOutgoing = false,
                            counterparty = YIELD_POOL,
                            methodId = "0x69328dec",
                            name = "withdraw(address asset,uint256 amount,address to)",
                        ),
                    ),
                )

                // Act
                val actual = typeOf(transaction)

                // Assert
                assertThat(actual).isEqualTo(
                    TxType.ContractCall(methodId = "0x69328dec", methodName = "withdraw", yieldWithdrawal = null),
                )
            }

        @Test
        fun `GIVEN known swap of somebody else with only incoming legs WHEN detect THEN no withdrawal`() = runTest {
            // Arrange
            val transaction = transaction(
                tokenTransfers = listOf(
                    tokenTransfer(isOutgoing = false, counterparty = YIELD_POOL, methodId = SWAP),
                    tokenTransfer(token = DAI_TOKEN, amount = BigDecimal("3"), counterparty = ROUTER, methodId = SWAP),
                ),
            )

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(TxType.Swap(from = null, to = dai(BigDecimal("3")), yieldWithdrawal = null))
        }
    }

    @Nested
    inner class AaveWithoutYieldModule {

        init {
            coEvery { yieldModuleAddressProvider.getOrFetch(any(), any()) } returns null
        }

        @Test
        fun `GIVEN account with no yield module WHEN withdraw from Aave paid out by a pool THEN contract call`() =
            runTest {
                // Arrange
                val transaction = transaction(
                    call = call(
                        methodId = "0x69328dec",
                        functionName = "withdraw(address asset,uint256 amount,address to)",
                        to = AAVE_POOL,
                    ),
                    tokenTransfers = listOf(tokenTransfer(isOutgoing = false, counterparty = YIELD_POOL)),
                )

                // Act
                val actual = typeOf(transaction)

                // Assert
                assertThat(actual).isEqualTo(
                    TxType.ContractCall(
                        methodId = "0x69328dec",
                        methodName = "withdraw",
                        yieldWithdrawal = null,
                        transfer = transferType(usdc(BigDecimal.TEN), isOutgoing = false, counterparty = YIELD_POOL),
                    ),
                )
            }

        @Test
        fun `GIVEN account with no yield module WHEN Aave call sent a token and got a payout THEN none carried`() =
            runTest {
                // Arrange
                val transaction = transaction(
                    call = call(
                        methodId = "0x69328dec",
                        functionName = "withdraw(address asset,uint256 amount,address to)",
                        to = AAVE_POOL,
                    ),
                    tokenTransfers = listOf(
                        tokenTransfer(
                            token = DAI_TOKEN,
                            isOutgoing = true,
                            amount = BigDecimal("5"),
                            counterparty = AAVE_POOL,
                        ),
                        tokenTransfer(isOutgoing = false, counterparty = YIELD_POOL),
                    ),
                )

                // Act
                val actual = typeOf(transaction)

                // Assert
                assertThat(actual).isEqualTo(
                    TxType.ContractCall(methodId = "0x69328dec", methodName = "withdraw", yieldWithdrawal = null),
                )
            }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class YieldExitAndWithdrawSelectors {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a call of an exit or a withdraw selector WHEN detect THEN exit or partial withdrawal`(
            model: YieldCallModel,
        ) = runTest {
            // Arrange
            val transaction = transaction(
                call = call(methodId = model.selector, callData = model.callData, to = YIELD_MODULE),
                tokenTransfers = model.legs,
            )

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            YieldCallModel(
                selector = "0xc65e6dcf",
                callData = EthereumYieldSupplyExitCallData(tokenContractAddress = USDC).dataHex,
                legs = emptyList(),
                expected = yieldExitType(tokenContract = USDC, moduleAddress = YIELD_MODULE),
            ),
            YieldCallModel(
                selector = "0x4423380d",
                callData = null,
                legs = emptyList(),
                expected = yieldExitType(moduleAddress = YIELD_MODULE),
            ),
            YieldCallModel(
                selector = "0x84276d81",
                callData = EthereumYieldSupplyWithdrawNativeCallData(
                    Amount(value = BigDecimal.ONE, blockchain = Blockchain.Polygon),
                ).dataHex,
                legs = emptyList(),
                expected = yieldWithdrawType(
                    requestedAmount = BigDecimal.ONE.setScale(coin.decimals),
                    moduleAddress = YIELD_MODULE,
                ),
            ),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class YieldTypesWithPayoutLeg {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a yield call that got a pool payout leg WHEN detect THEN it stays its own yield type`(
            model: YieldCallModel,
        ) = runTest {
            // Arrange
            val transaction = transaction(
                call = call(methodId = model.selector, callData = model.callData, to = YIELD_MODULE),
                tokenTransfers = model.legs,
            )

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            YieldCallModel(
                selector = "0x79be55f7",
                callData = EthereumYieldSupplyEnterCallData(tokenContractAddress = USDC).dataHex,
                legs = listOf(
                    tokenTransfer(isOutgoing = true, amount = BigDecimal("5"), counterparty = YIELD_MODULE),
                    tokenTransfer(isOutgoing = false, amount = BigDecimal("2"), counterparty = YIELD_POOL),
                ),
                expected = yieldDepositType(
                    tokenContract = USDC,
                    amount = usdc(BigDecimal("5")),
                    moduleAddress = YIELD_MODULE,
                ),
            ),
            YieldCallModel(
                selector = "0xb9de6a93",
                callData = null,
                legs = listOf(
                    tokenTransfer(isOutgoing = true, amount = BigDecimal("3"), counterparty = YIELD_MODULE),
                    tokenTransfer(isOutgoing = false, amount = BigDecimal("2"), counterparty = YIELD_POOL),
                ),
                expected = yieldTopUpType(amount = usdc(BigDecimal("3")), moduleAddress = YIELD_MODULE),
            ),
            YieldCallModel(
                selector = "0xc65e6dcf",
                callData = EthereumYieldSupplyExitCallData(tokenContractAddress = USDC).dataHex,
                legs = listOf(tokenTransfer(isOutgoing = false, amount = BigDecimal("12"), counterparty = YIELD_POOL)),
                expected = yieldExitType(
                    tokenContract = USDC,
                    amount = usdc(BigDecimal("12")),
                    moduleAddress = YIELD_MODULE,
                ),
            ),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class TypesWithoutPayoutLeg {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a call with no payout leg WHEN detect THEN the type carries no yield withdrawal`(
            model: NoPayoutModel,
        ) = runTest {
            // Arrange
            val transaction = transaction(call = model.call, tokenTransfers = model.legs)

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            NoPayoutModel(
                call = call(methodId = SWAP),
                legs = listOf(
                    tokenTransfer(isOutgoing = true, counterparty = ROUTER),
                    tokenTransfer(token = DAI_TOKEN, amount = BigDecimal("3"), counterparty = ROUTER),
                ),
                expected = TxType.Swap(from = usdc(BigDecimal.TEN), to = dai(BigDecimal("3")), yieldWithdrawal = null),
            ),
            NoPayoutModel(
                call = call(methodId = "0x9fbf10fc", functionName = "swap(address,tuple,bytes)"),
                legs = listOf(
                    tokenTransfer(isOutgoing = true, counterparty = ROUTER),
                    tokenTransfer(token = DAI_TOKEN, amount = BigDecimal("3"), counterparty = ROUTER),
                ),
                expected = TxType.Swap(
                    from = usdc(BigDecimal.TEN),
                    to = dai(BigDecimal("3")),
                    heuristic = TxType.Swap.Heuristic(methodId = "0x9fbf10fc", methodName = "swap"),
                    yieldWithdrawal = null,
                ),
            ),
            NoPayoutModel(
                call = call(methodId = "0xdeadbeef"),
                legs = listOf(tokenTransfer(isOutgoing = true, counterparty = ROUTER)),
                expected = TxType.ContractCall(
                    methodId = "0xdeadbeef",
                    methodName = null,
                    yieldWithdrawal = null,
                    transfer = transferType(usdc(BigDecimal.TEN), isOutgoing = true, counterparty = ROUTER),
                ),
            ),
            NoPayoutModel(
                call = call(methodId = YIELD_SEND, to = YIELD_MODULE),
                legs = listOf(tokenTransfer(isOutgoing = true, amount = BigDecimal("8"), counterparty = RECIPIENT)),
                expected = transferType(usdc(BigDecimal("8")), isOutgoing = true, counterparty = RECIPIENT),
            ),
        )
    }

    @Nested
    inner class Approvals {

        @Test
        fun `GIVEN approval of a cached token WHEN detect THEN allowance in that token`() = runTest {
            // Arrange
            cachedTokens.value = setOf(usdcToken)
            val transaction = transaction(
                call = call(methodId = APPROVE, callData = approveCalldata("4c4b40"), to = USDC),
            )

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(
                TxType.Approve(
                    spender = SPENDER,
                    tokenContract = USDC,
                    allowance = tokenAmount(usdcToken, BigDecimal("5.000000")),
                ),
            )
        }

        @Test
        fun `GIVEN unlimited approval of a cached token WHEN detect THEN allowance without a value`() = runTest {
            // Arrange
            val routerToken = factory.createToken(Blockchain.Polygon, contractAddress = ROUTER, symbol = "RTR", decimals = 6)
            cachedTokens.value = setOf(routerToken)
            val transaction = transaction(call = call(methodId = APPROVE, callData = approveCalldata("f".repeat(64))))

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(
                TxType.Approve(
                    spender = SPENDER,
                    tokenContract = ROUTER,
                    allowance = tokenAmount(routerToken, value = null),
                ),
            )
        }

        @Test
        fun `GIVEN approval of a token the transaction moved and the cache knows WHEN detect THEN the cached token wins`() =
            runTest {
                // Arrange
                val cached = factory.createToken(Blockchain.Polygon, contractAddress = USDC, symbol = "CACHED", decimals = 8)
                cachedTokens.value = setOf(cached)
                val transaction = transaction(
                    call = call(methodId = APPROVE, callData = approveCalldata("4c4b40"), to = USDC),
                    tokenTransfers = listOf(tokenTransfer()),
                )

                // Act
                val actual = typeOf(transaction)

                // Assert
                assertThat((actual as TxType.Approve).allowance).isEqualTo(
                    tokenAmount(cached, BigDecimal("0.05000000")),
                )
                verify(exactly = 0) { tokenInfoRepository.fetchMissing(any()) }
            }

        @Test
        fun `GIVEN approval of a token only the transaction moved WHEN detect THEN allowance in its custom token`() =
            runTest {
                // Arrange
                val transaction = transaction(
                    call = call(methodId = APPROVE, callData = approveCalldata("4c4b40"), to = USDC),
                    tokenTransfers = listOf(tokenTransfer()),
                )

                // Act
                val actual = typeOf(transaction)

                // Assert
                assertThat(actual).isEqualTo(
                    TxType.Approve(
                        spender = SPENDER,
                        tokenContract = USDC,
                        allowance = usdc(BigDecimal("5.000000")),
                    ),
                )
                verify(exactly = 0) { tokenInfoRepository.fetchMissing(any()) }
            }

        @Test
        fun `GIVEN approval of a token nothing tells about WHEN detect THEN no allowance and the token is asked`() =
            runTest {
                // Arrange
                val transaction = transaction(call = call(methodId = APPROVE, callData = approveCalldata("4c4b40")))

                // Act
                val actual = typeOf(transaction)

                // Assert
                assertThat(actual).isEqualTo(
                    TxType.Approve(spender = SPENDER, tokenContract = ROUTER, allowance = null),
                )
                verify(exactly = 1) {
                    tokenInfoRepository.fetchMissing(setOf(ExpressAsset.ID(coin.network.rawId, ROUTER)))
                }
            }

        @Test
        fun `GIVEN approval with no call data WHEN detect THEN contract call`() = runTest {
            // Arrange
            val transaction = transaction(call = call(methodId = APPROVE))

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(unknown(APPROVE))
        }
    }

    @Nested
    inner class Swaps {

        @Test
        fun `GIVEN token paid and another received WHEN detect THEN swap of both`() = runTest {
            // Arrange
            val transaction = transaction(
                call = call(methodId = SWAP),
                tokenTransfers = listOf(
                    tokenTransfer(isOutgoing = true),
                    tokenTransfer(token = DAI_TOKEN, amount = BigDecimal("3")),
                ),
            )

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(TxType.Swap(from = usdc(BigDecimal.TEN), to = dai(BigDecimal("3"))))
        }

        @Test
        fun `GIVEN coin paid and token received WHEN detect THEN swap from the coin`() = runTest {
            // Arrange
            val transaction = transaction(
                call = call(methodId = SWAP, value = BigDecimal("2")),
                tokenTransfers = listOf(tokenTransfer()),
            )

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(TxType.Swap(from = coinAmount(BigDecimal("2")), to = usdc(BigDecimal.TEN)))
        }

        @Test
        fun `GIVEN token paid and coin paid out in an internal transfer WHEN detect THEN swap to the coin`() = runTest {
            // Arrange
            val transaction = transaction(
                call = call(methodId = SWAP),
                internalTransfers = listOf(internalTransfer(amount = BigDecimal("4"))),
                tokenTransfers = listOf(tokenTransfer(isOutgoing = true)),
            )

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(TxType.Swap(from = usdc(BigDecimal.TEN), to = coinAmount(BigDecimal("4"))))
        }

        @Test
        fun `GIVEN token paid in two legs WHEN detect THEN swap of their sum`() = runTest {
            // Arrange
            val transaction = transaction(
                call = call(methodId = SWAP),
                tokenTransfers = listOf(
                    tokenTransfer(isOutgoing = true, amount = BigDecimal("9")),
                    tokenTransfer(isOutgoing = true, amount = BigDecimal("1"), counterparty = INTEGRATOR),
                    tokenTransfer(token = DAI_TOKEN, amount = BigDecimal("3")),
                ),
            )

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(TxType.Swap(from = usdc(BigDecimal.TEN), to = dai(BigDecimal("3"))))
        }

        @Test
        fun `GIVEN swap that failed WHEN detect THEN swap with no sides`() = runTest {
            // Arrange
            val transaction = transaction(
                call = call(methodId = SWAP, value = BigDecimal.ONE, status = TxInfo.TransactionStatus.Failed),
            )

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(TxType.Swap(from = null, to = null))
        }

        @Test
        fun `GIVEN two assets received WHEN detect THEN that side is left empty`() = runTest {
            // Arrange
            val transaction = transaction(
                call = call(methodId = SWAP),
                tokenTransfers = listOf(
                    tokenTransfer(isOutgoing = true),
                    tokenTransfer(token = DAI_TOKEN, amount = BigDecimal("3")),
                    tokenTransfer(token = WETH_TOKEN, amount = BigDecimal("1")),
                ),
            )

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(TxType.Swap(from = usdc(BigDecimal.TEN), to = null))
        }

        @Test
        fun `GIVEN swap of a cached token WHEN detect THEN its side carries the cached currency`() = runTest {
            // Arrange
            cachedTokens.value = setOf(usdcToken)
            val transaction = transaction(
                call = call(methodId = SWAP),
                tokenTransfers = listOf(
                    tokenTransfer(isOutgoing = true),
                    tokenTransfer(token = DAI_TOKEN, amount = BigDecimal("3")),
                ),
            )

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(
                TxType.Swap(from = tokenAmount(usdcToken, BigDecimal.TEN), to = dai(BigDecimal("3"))),
            )
        }

        @Test
        fun `GIVEN swap of tokens the transaction names and nobody cached WHEN detect THEN custom tokens and no request`() =
            runTest {
                // Arrange
                val transaction = transaction(
                    call = call(methodId = SWAP),
                    tokenTransfers = listOf(
                        tokenTransfer(isOutgoing = true),
                        tokenTransfer(token = DAI_TOKEN, amount = BigDecimal("3")),
                    ),
                )

                // Act
                val actual = typeOf(transaction)

                // Assert
                assertThat(actual).isEqualTo(TxType.Swap(from = usdc(BigDecimal.TEN), to = dai(BigDecimal("3"))))
                verify(exactly = 0) { tokenInfoRepository.fetchMissing(any()) }
            }

        @Test
        fun `GIVEN swap of a token the explorer gives no symbol WHEN detect THEN the contract names the side`() =
            runTest {
                // Arrange
                val unnamed = SdkToken(name = "", symbol = "", contractAddress = USDC, decimals = 6)
                val transaction = transaction(
                    call = call(methodId = SWAP),
                    tokenTransfers = listOf(
                        tokenTransfer(token = unnamed, isOutgoing = true),
                        tokenTransfer(token = DAI_TOKEN, amount = BigDecimal("3")),
                    ),
                )

                // Act
                val actual = typeOf(transaction)

                // Assert
                assertThat(actual).isEqualTo(
                    TxType.Swap(
                        from = tokenAmount(
                            network = coin.network,
                            contractAddress = USDC,
                            symbol = USDC,
                            decimals = 6,
                            value = BigDecimal.TEN,
                        ),
                        to = dai(BigDecimal("3")),
                    ),
                )
            }
    }

    @Nested
    inner class HeuristicSwaps {

        @Test
        fun `GIVEN unknown selector named swap that paid a token and received another WHEN detect THEN guessed swap`() =
            runTest {
                // Arrange
                val transaction = transaction(
                    call = call(methodId = "0x9fbf10fc", functionName = "swap(address,tuple,bytes)"),
                    tokenTransfers = listOf(
                        tokenTransfer(isOutgoing = true),
                        tokenTransfer(token = DAI_TOKEN, amount = BigDecimal("3")),
                    ),
                )

                // Act
                val actual = typeOf(transaction)

                // Assert
                assertThat(actual).isEqualTo(
                    TxType.Swap(
                        from = usdc(BigDecimal.TEN),
                        to = dai(BigDecimal("3")),
                        heuristic = TxType.Swap.Heuristic(methodId = "0x9fbf10fc", methodName = "swap"),
                    ),
                )
                assertThat((actual as TxType.Swap).isHeuristic).isTrue()
            }

        @Test
        fun `GIVEN swapAndExecute that paid a coin and received a token WHEN detect THEN guessed swap from the coin`() =
            runTest {
                // Arrange
                val transaction = transaction(
                    call = call(
                        methodId = "0x9be111d1",
                        functionName = "swapAndExecute(tuple,bytes)",
                        value = BigDecimal("2"),
                    ),
                    tokenTransfers = listOf(tokenTransfer()),
                )

                // Act
                val actual = typeOf(transaction)

                // Assert
                assertThat(actual).isEqualTo(
                    TxType.Swap(
                        from = coinAmount(BigDecimal("2")),
                        to = usdc(BigDecimal.TEN),
                        heuristic = TxType.Swap.Heuristic(methodId = "0x9be111d1", methodName = "swapAndExecute"),
                    ),
                )
            }

        @Test
        fun `GIVEN router execute that paid a token and received a coin WHEN detect THEN guessed swap to the coin`() =
            runTest {
                // Arrange
                val transaction = transaction(
                    call = call(methodId = "0x3593564c", functionName = "execute(bytes,bytes[],uint256)"),
                    internalTransfers = listOf(internalTransfer(amount = BigDecimal("4"))),
                    tokenTransfers = listOf(tokenTransfer(isOutgoing = true)),
                )

                // Act
                val actual = typeOf(transaction)

                // Assert
                assertThat(actual).isEqualTo(
                    TxType.Swap(
                        from = usdc(BigDecimal.TEN),
                        to = coinAmount(BigDecimal("4")),
                        heuristic = TxType.Swap.Heuristic(methodId = "0x3593564c", methodName = "execute"),
                    ),
                )
            }

        @Test
        fun `GIVEN swap known by its selector WHEN detect THEN it is no guess`() = runTest {
            // Arrange
            val transaction = transaction(
                call = call(methodId = SWAP, functionName = "swap(address,tuple,bytes)"),
                tokenTransfers = listOf(
                    tokenTransfer(isOutgoing = true),
                    tokenTransfer(token = DAI_TOKEN, amount = BigDecimal("3")),
                ),
            )

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat((actual as TxType.Swap).isHeuristic).isFalse()
        }

        @Test
        fun `GIVEN swap named call that gave back a part of the paid token WHEN detect THEN swap of what was paid less it`() =
            runTest {
                // Arrange
                val transaction = transaction(
                    call = call(
                        methodId = "0x2c57e884",
                        functionName = "swapTokensMultipleV3ERC20ToNative(bytes32,address,tuple[])",
                    ),
                    internalTransfers = listOf(internalTransfer(amount = BigDecimal("208.857853982023769857"))),
                    tokenTransfers = listOf(
                        tokenTransfer(isOutgoing = true, amount = BigDecimal("19.702002")),
                        tokenTransfer(amount = BigDecimal("0.000001")),
                    ),
                )

                // Act
                val actual = typeOf(transaction)

                // Assert
                assertThat(actual).isEqualTo(
                    TxType.Swap(
                        from = usdc(BigDecimal("19.702001")),
                        to = coinAmount(BigDecimal("208.857853982023769857")),
                        heuristic = TxType.Swap.Heuristic(
                            methodId = "0x2c57e884",
                            methodName = "swapTokensMultipleV3ERC20ToNative",
                        ),
                    ),
                )
            }

        @Test
        fun `GIVEN a call without a swap name that paid a token and received another WHEN detect THEN contract call`() =
            runTest {
                // Arrange
                val transaction = transaction(
                    call = call(methodId = "0x1249c58b", functionName = "mint()"),
                    tokenTransfers = listOf(
                        tokenTransfer(isOutgoing = true),
                        tokenTransfer(token = DAI_TOKEN, amount = BigDecimal("3")),
                    ),
                )

                // Act
                val actual = typeOf(transaction)

                // Assert
                assertThat(actual).isEqualTo(contractCall("0x1249c58b", "mint"))
            }

        @Test
        fun `GIVEN swap named call whose received token was minted to the account WHEN detect THEN contract call`() =
            runTest {
                // Arrange
                val transaction = transaction(
                    call = call(methodId = "0x9fbf10fc", functionName = "swap(address,tuple,bytes)"),
                    tokenTransfers = listOf(
                        tokenTransfer(isOutgoing = true),
                        tokenTransfer(token = DAI_TOKEN, amount = BigDecimal("3"), counterparty = ZERO_ADDRESS),
                    ),
                )

                // Act
                val actual = typeOf(transaction)

                // Assert
                assertThat(actual).isEqualTo(contractCall("0x9fbf10fc", "swap"))
            }

        @Test
        fun `GIVEN swap named call that paid and received the same token WHEN detect THEN contract call`() = runTest {
            // Arrange
            val transaction = transaction(
                call = call(methodId = "0x9fbf10fc", functionName = "swap(address,tuple,bytes)"),
                tokenTransfers = listOf(
                    tokenTransfer(isOutgoing = true),
                    tokenTransfer(amount = BigDecimal("9")),
                ),
            )

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(
                TxType.ContractCall(
                    methodId = "0x9fbf10fc",
                    methodName = "swap",
                    transfer = transferType(usdc(BigDecimal.ONE), isOutgoing = true, counterparty = COUNTERPARTY),
                ),
            )
        }

        @Test
        fun `GIVEN swap named call that paid two assets WHEN detect THEN contract call`() = runTest {
            // Arrange
            val transaction = transaction(
                call = call(methodId = "0x9fbf10fc", functionName = "swap(address,tuple,bytes)"),
                tokenTransfers = listOf(
                    tokenTransfer(isOutgoing = true),
                    tokenTransfer(token = WETH_TOKEN, isOutgoing = true, amount = BigDecimal.ONE),
                    tokenTransfer(token = DAI_TOKEN, amount = BigDecimal("3")),
                ),
            )

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(contractCall("0x9fbf10fc", "swap"))
        }

        @Test
        fun `GIVEN swap named call that moved nothing WHEN detect THEN contract call`() = runTest {
            // Arrange
            val transaction = transaction(
                call = call(methodId = "0x9fbf10fc", functionName = "swap(address,tuple,bytes)"),
            )

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(contractCall("0x9fbf10fc", "swap"))
        }
    }

    @Nested
    inner class Staking {

        @Test
        fun `GIVEN stake paid in coin WHEN detect THEN stake of that coin with the called address`() = runTest {
            // Arrange
            val transaction = transaction(call = call(methodId = STAKE, to = POOL, value = BigDecimal.ONE))

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(stakeType(amount = coinAmount(BigDecimal.ONE), validatorAddress = POOL))
        }

        @Test
        fun `GIVEN stake paid in a token WHEN detect THEN stake of that token with the called address`() = runTest {
            // Arrange
            val transaction = transaction(
                call = call(methodId = STAKE, to = POOL),
                tokenTransfers = listOf(tokenTransfer(isOutgoing = true, counterparty = POOL)),
            )

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(stakeType(amount = usdc(BigDecimal.TEN), validatorAddress = POOL))
        }

        @Test
        fun `GIVEN stake paid in two legs of one token WHEN detect THEN the amount is their sum`() = runTest {
            // Arrange
            val transaction = transaction(
                call = call(methodId = STAKE, to = POOL),
                tokenTransfers = listOf(
                    tokenTransfer(isOutgoing = true, amount = BigDecimal("6"), counterparty = POOL),
                    tokenTransfer(isOutgoing = true, amount = BigDecimal("4"), counterparty = POOL),
                ),
            )

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(stakeType(amount = usdc(BigDecimal.TEN), validatorAddress = POOL))
        }

        @Test
        fun `GIVEN more staked with a validator that paid out the rewards WHEN detect THEN stake with the reward`() =
            runTest {
                // Arrange
                val transaction = transaction(
                    call = call(methodId = STAKE, to = POOL),
                    tokenTransfers = listOf(
                        tokenTransfer(isOutgoing = true, counterparty = VAULT),
                        tokenTransfer(token = DAI_TOKEN, counterparty = ZERO_ADDRESS),
                        tokenTransfer(amount = BigDecimal("0.156"), counterparty = VAULT),
                    ),
                )

                // Act
                val actual = typeOf(transaction)

                // Assert
                assertThat(actual).isEqualTo(
                    stakeType(
                        amount = usdc(BigDecimal.TEN),
                        validatorAddress = POOL,
                        reward = usdc(BigDecimal("0.156")),
                    ),
                )
            }

        @Test
        fun `GIVEN stake that only got its receipts WHEN detect THEN they are no reward`() = runTest {
            // Arrange
            val transaction = transaction(
                call = call(methodId = STAKE, to = POOL, value = BigDecimal.ONE),
                tokenTransfers = listOf(
                    tokenTransfer(counterparty = ZERO_ADDRESS),
                    tokenTransfer(token = DAI_TOKEN, counterparty = ZERO_ADDRESS),
                ),
            )

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(stakeType(amount = coinAmount(BigDecimal.ONE), validatorAddress = POOL))
        }

        @Test
        fun `GIVEN stake that paid legs of two assets WHEN detect THEN stake with no amount`() = runTest {
            // Arrange
            val transaction = transaction(
                call = call(methodId = STAKE, to = POOL, value = BigDecimal.ONE),
                tokenTransfers = listOf(tokenTransfer(isOutgoing = true, counterparty = POOL)),
            )

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(stakeType(amount = null, validatorAddress = POOL))
        }

        @Test
        fun `GIVEN stake that only received shares WHEN detect THEN stake with no amount`() = runTest {
            // Arrange
            val transaction = transaction(
                call = call(methodId = STAKE, to = POOL),
                tokenTransfers = listOf(tokenTransfer(isOutgoing = false, counterparty = POOL)),
            )

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(stakeType(amount = null, validatorAddress = POOL))
        }

        @Test
        fun `GIVEN stake that paid the gasless fee in the staked token WHEN detect THEN the fee is not staked`() =
            runTest {
                // Arrange
                val transaction = transaction(
                    call = call(methodId = STAKE, to = POOL),
                    tokenTransfers = listOf(
                        tokenTransfer(isOutgoing = true, counterparty = POOL),
                        tokenTransfer(isOutgoing = true, amount = BigDecimal("0.5"), counterparty = FEE_COLLECTOR),
                    ),
                )

                // Act
                val actual = typeOf(transaction)

                // Assert
                assertThat(actual).isEqualTo(stakeType(amount = usdc(BigDecimal.TEN), validatorAddress = POOL))
            }

        @Test
        fun `GIVEN stake in coin that paid the gasless fee in a token WHEN detect THEN the coin is the amount`() =
            runTest {
                // Arrange
                val transaction = transaction(
                    call = call(methodId = STAKE, to = POOL, value = BigDecimal.ONE),
                    tokenTransfers = listOf(tokenTransfer(isOutgoing = true, counterparty = FEE_COLLECTOR)),
                )

                // Act
                val actual = typeOf(transaction)

                // Assert
                assertThat(actual).isEqualTo(stakeType(amount = coinAmount(BigDecimal.ONE), validatorAddress = POOL))
            }

        @Test
        fun `GIVEN withdrawal that brought a token WHEN detect THEN withdraw of that token from the called address`() =
            runTest {
                // Arrange
                val transaction = transaction(
                    call = call(methodId = WITHDRAW_STAKE, to = POOL),
                    tokenTransfers = listOf(
                        tokenTransfer(isOutgoing = false, amount = BigDecimal("5"), counterparty = POOL),
                    ),
                )

                // Act
                val actual = typeOf(transaction)

                // Assert
                assertThat(actual).isEqualTo(
                    stakeWithdrawType(amount = usdc(BigDecimal("5")), validatorAddress = POOL),
                )
            }

        @Test
        fun `GIVEN withdrawal that brought coin WHEN detect THEN withdraw of that coin`() = runTest {
            // Arrange
            val transaction = transaction(
                call = call(methodId = WITHDRAW_STAKE, to = POOL),
                internalTransfers = listOf(
                    internalTransfer(amount = BigDecimal("3"), isOutgoing = false, counterparty = POOL),
                ),
            )

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(
                stakeWithdrawType(amount = coinAmount(BigDecimal("3")), validatorAddress = POOL),
            )
        }

        @Test
        fun `GIVEN withdrawal that brought two assets WHEN detect THEN withdraw with no amount`() = runTest {
            // Arrange
            val transaction = transaction(
                call = call(methodId = WITHDRAW_STAKE, to = POOL),
                internalTransfers = listOf(internalTransfer(isOutgoing = false, counterparty = POOL)),
                tokenTransfers = listOf(tokenTransfer(isOutgoing = false, counterparty = POOL)),
            )

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(stakeWithdrawType(amount = null, validatorAddress = POOL))
        }

        @Test
        fun `GIVEN withdrawal that only sent coin WHEN detect THEN what went out is not the amount`() = runTest {
            // Arrange
            val transaction = transaction(call = call(methodId = WITHDRAW_STAKE, to = POOL, value = BigDecimal.ONE))

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(stakeWithdrawType(amount = null, validatorAddress = POOL))
        }

        @Test
        fun `GIVEN claim of rewards that brought a token WHEN detect THEN claim of that token`() = runTest {
            // Arrange
            val transaction = transaction(
                call = call(methodId = CLAIM_REWARDS, to = POOL),
                tokenTransfers = listOf(
                    tokenTransfer(isOutgoing = false, amount = BigDecimal("0.25"), counterparty = POOL),
                ),
            )

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(claimRewardsType(amount = usdc(BigDecimal("0.25"))))
        }

        @Test
        fun `GIVEN claim of rewards that brought coin WHEN detect THEN claim of that coin`() = runTest {
            // Arrange
            val transaction = transaction(
                call = call(methodId = CLAIM_REWARDS, to = POOL),
                internalTransfers = listOf(
                    internalTransfer(amount = BigDecimal("0.1"), isOutgoing = false, counterparty = POOL),
                ),
            )

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(claimRewardsType(amount = coinAmount(BigDecimal("0.1"))))
        }

        @Test
        fun `GIVEN unstake that moved assets WHEN detect THEN unstake with no amount from the called address`() =
            runTest {
                // Arrange
                val transaction = transaction(
                    call = call(methodId = UNSTAKE, to = POOL),
                    tokenTransfers = listOf(
                        tokenTransfer(isOutgoing = true, counterparty = POOL),
                        tokenTransfer(isOutgoing = false, token = DAI_TOKEN, counterparty = POOL),
                    ),
                )

                // Act
                val actual = typeOf(transaction)

                // Assert
                assertThat(actual).isEqualTo(unstakeType(amount = null, validatorAddress = POOL))
            }

        @Test
        fun `GIVEN restake that moved assets WHEN detect THEN restake with no amount to the called address`() =
            runTest {
                // Arrange
                val transaction = transaction(
                    call = call(methodId = RESTAKE, to = POOL),
                    tokenTransfers = listOf(tokenTransfer(isOutgoing = false, counterparty = POOL)),
                )

                // Act
                val actual = typeOf(transaction)

                // Assert
                assertThat(actual).isEqualTo(restakeType(amount = null, validatorAddress = POOL))
            }

        @Test
        fun `GIVEN claim of exited assets that paid coin out WHEN detect THEN withdraw of that coin from the vault`() =
            runTest {
                // Arrange
                val transaction = transaction(
                    call = call(methodId = CLAIM_EXITED_ASSETS, to = VAULT),
                    internalTransfers = listOf(
                        internalTransfer(amount = BigDecimal("4"), isOutgoing = false, counterparty = VAULT),
                    ),
                )

                // Act
                val actual = typeOf(transaction)

                // Assert
                assertThat(actual).isEqualTo(
                    stakeWithdrawType(amount = coinAmount(BigDecimal("4")), validatorAddress = VAULT),
                )
            }

        @Test
        fun `GIVEN direct entry to the exit queue WHEN detect THEN unstake from the vault with no amount`() =
            runTest {
                // Arrange
                val transaction = transaction(call = call(methodId = ENTER_EXIT_QUEUE, to = VAULT))

                // Act
                val actual = typeOf(transaction)

                // Assert
                assertThat(actual).isEqualTo(unstakeType(amount = null, validatorAddress = VAULT))
            }
    }

    @Nested
    inner class IncentiveClaims {

        @Test
        fun `GIVEN Merkl claim that brought a token WHEN detect THEN claim with that token as the reward`() = runTest {
            // Arrange
            val transaction = transaction(
                call = call(methodId = CLAIM_MERKL, to = DISTRIBUTOR),
                tokenTransfers = listOf(
                    tokenTransfer(isOutgoing = false, amount = BigDecimal("0.25"), counterparty = DISTRIBUTOR),
                ),
            )

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(incentiveClaimType(reward = usdc(BigDecimal("0.25"))))
        }

        @Test
        fun `GIVEN Merkl claim that brought a token in two legs WHEN detect THEN the reward is their sum`() = runTest {
            // Arrange
            val transaction = transaction(
                call = call(methodId = CLAIM_MERKL, to = DISTRIBUTOR),
                tokenTransfers = listOf(
                    tokenTransfer(isOutgoing = false, amount = BigDecimal("0.25"), counterparty = DISTRIBUTOR),
                    tokenTransfer(isOutgoing = false, amount = BigDecimal("0.5"), counterparty = DISTRIBUTOR),
                ),
            )

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(incentiveClaimType(reward = usdc(BigDecimal("0.75"))))
        }

        @Test
        fun `GIVEN Merkl claim that brought coin WHEN detect THEN claim with that coin as the reward`() = runTest {
            // Arrange
            val transaction = transaction(
                call = call(methodId = CLAIM_MERKL, to = DISTRIBUTOR),
                internalTransfers = listOf(
                    internalTransfer(amount = BigDecimal("0.1"), isOutgoing = false, counterparty = DISTRIBUTOR),
                ),
            )

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(incentiveClaimType(reward = coinAmount(BigDecimal("0.1"))))
        }

        @Test
        fun `GIVEN Merkl claim that brought a token and coin WHEN detect THEN claim with no reward`() = runTest {
            // Arrange
            val transaction = transaction(
                call = call(methodId = CLAIM_MERKL, to = DISTRIBUTOR),
                internalTransfers = listOf(internalTransfer(isOutgoing = false, counterparty = DISTRIBUTOR)),
                tokenTransfers = listOf(tokenTransfer(isOutgoing = false, counterparty = DISTRIBUTOR)),
            )

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(incentiveClaimType(reward = null))
        }

        @Test
        fun `GIVEN Merkl claim that brought two tokens WHEN detect THEN claim with no reward`() = runTest {
            // Arrange
            val transaction = transaction(
                call = call(methodId = CLAIM_MERKL, to = DISTRIBUTOR),
                tokenTransfers = listOf(
                    tokenTransfer(isOutgoing = false, counterparty = DISTRIBUTOR),
                    tokenTransfer(isOutgoing = false, token = DAI_TOKEN, counterparty = DISTRIBUTOR),
                ),
            )

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(incentiveClaimType(reward = null))
        }

        @Test
        fun `GIVEN Merkl claim that only sent assets out WHEN detect THEN claim with no reward`() = runTest {
            // Arrange
            val transaction = transaction(
                call = call(methodId = CLAIM_MERKL, to = DISTRIBUTOR, value = BigDecimal.ONE),
                tokenTransfers = listOf(tokenTransfer(isOutgoing = true, counterparty = DISTRIBUTOR)),
            )

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(incentiveClaimType(reward = null))
        }

        @Test
        fun `GIVEN Merkl claim that paid the gasless fee in another token WHEN detect THEN fee is not the reward`() =
            runTest {
                // Arrange
                val transaction = transaction(
                    call = call(methodId = CLAIM_MERKL, to = DISTRIBUTOR),
                    tokenTransfers = listOf(
                        tokenTransfer(isOutgoing = false, amount = BigDecimal("0.25"), counterparty = DISTRIBUTOR),
                        tokenTransfer(
                            token = WETH_TOKEN,
                            isOutgoing = true,
                            amount = BigDecimal("0.5"),
                            counterparty = FEE_COLLECTOR,
                        ),
                    ),
                )

                // Act
                val actual = typeOf(transaction)

                // Assert
                assertThat(actual).isEqualTo(incentiveClaimType(reward = usdc(BigDecimal("0.25"))))
            }

        @Test
        fun `GIVEN Merkl claim that only paid the gasless fee WHEN detect THEN claim with no reward`() = runTest {
            // Arrange
            val transaction = transaction(
                call = call(methodId = CLAIM_MERKL, to = DISTRIBUTOR),
                tokenTransfers = listOf(tokenTransfer(isOutgoing = true, counterparty = FEE_COLLECTOR)),
            )

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(incentiveClaimType(reward = null))
        }
    }

    @Nested
    inner class Multicalls {

        @Test
        fun `GIVEN multicall of an exit queue entry WHEN detect THEN unstake`() = runTest {
            // Arrange
            val transaction = multicall("0x8ceab9aa")

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(unstakeType(validatorAddress = VAULT))
        }

        @Test
        fun `GIVEN multicall of exited assets claims WHEN detect THEN withdraw`() = runTest {
            // Arrange
            val transaction = multicall("0x8697d2c2", "0x8697d2c2", "0x8697d2c2")

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(stakeWithdrawType(validatorAddress = VAULT))
        }

        @Test
        fun `GIVEN multicall of exited assets claims that paid coin out WHEN detect THEN withdraw of that coin`() =
            runTest {
                // Arrange
                val transaction = multicall(
                    "0x8697d2c2",
                    "0x8697d2c2",
                    internalTransfers = listOf(
                        internalTransfer(amount = BigDecimal("2"), isOutgoing = false, counterparty = VAULT),
                        internalTransfer(amount = BigDecimal("0.5"), isOutgoing = false, counterparty = VAULT),
                    ),
                )

                // Act
                val actual = typeOf(transaction)

                // Assert
                assertThat(actual).isEqualTo(
                    stakeWithdrawType(amount = coinAmount(BigDecimal("2.5")), validatorAddress = VAULT),
                )
            }

        @Test
        fun `GIVEN multicall of an exit queue entry that moved assets WHEN detect THEN unstake with no amount`() =
            runTest {
                // Arrange
                val transaction = multicall(
                    "0x8ceab9aa",
                    internalTransfers = listOf(internalTransfer(isOutgoing = false, counterparty = VAULT)),
                )

                // Act
                val actual = typeOf(transaction)

                // Assert
                assertThat(actual).isEqualTo(unstakeType(amount = null, validatorAddress = VAULT))
            }

        @Test
        fun `GIVEN multicall of different staking calls WHEN detect THEN contract call`() = runTest {
            // Arrange
            val transaction = multicall("0x8ceab9aa", "0x8697d2c2")

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(contractCall("0xac9650d8", "multicall"))
        }

        @Test
        fun `GIVEN multicall of a staking call and another one WHEN detect THEN contract call`() = runTest {
            // Arrange
            val transaction = multicall("0x8ceab9aa", "0x0c49ccbe")

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(contractCall("0xac9650d8", "multicall"))
        }

        @Test
        fun `GIVEN multicall of calls that mean nothing here WHEN detect THEN contract call`() = runTest {
            // Arrange
            val transaction = multicall("0x0c49ccbe", "0xfc6f7865")

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(contractCall("0xac9650d8", "multicall"))
        }

        @Test
        fun `GIVEN multicall with no calls in it WHEN detect THEN contract call`() = runTest {
            // Arrange
            val transaction = multicall()

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(contractCall("0xac9650d8", "multicall"))
        }

        @Test
        fun `GIVEN multicall with a broken calldata WHEN detect THEN contract call`() = runTest {
            // Arrange
            val transaction = transaction(
                call = call(
                    methodId = "0xac9650d8",
                    functionName = "multicall(bytes[] data)",
                    callData = multicallCalldata("0x8ceab9aa").dropLast(100),
                ),
            )

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(contractCall("0xac9650d8", "multicall"))
        }

        private fun multicall(
            vararg innerSelectors: String,
            internalTransfers: List<EtherscanTransaction.InternalTransfer> = emptyList(),
        ) = transaction(
            call = call(
                methodId = "0xac9650d8",
                functionName = "multicall(bytes[] data)",
                callData = multicallCalldata(*innerSelectors),
                to = VAULT,
            ),
            internalTransfers = internalTransfers,
        )
    }

    @Nested
    inner class MemoOrCall {

        @Test
        fun `GIVEN coin sent with a selector and whole words of data WHEN detect THEN contract call`() = runTest {
            // Arrange
            val transaction = transaction(
                call = call(methodId = "0x1249c58b", value = BigDecimal.ONE, callData = "0x1249c58b" + "00".repeat(32)),
            )

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(
                unknown("0x1249c58b").copy(
                    transfer = transferType(coinAmount(BigDecimal.ONE), isOutgoing = true, counterparty = ROUTER),
                ),
            )
        }

        @Test
        fun `GIVEN coin sent with a selector and nothing else WHEN detect THEN contract call`() = runTest {
            // Arrange
            val transaction = transaction(
                call = call(methodId = "0x1249c58b", value = BigDecimal.ONE, callData = "0x1249c58b"),
            )

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(
                unknown("0x1249c58b").copy(
                    transfer = transferType(coinAmount(BigDecimal.ONE), isOutgoing = true, counterparty = ROUTER),
                ),
            )
        }

        @Test
        fun `GIVEN coin received with a selector and nothing else WHEN detect THEN transfer`() = runTest {
            // Arrange
            val transaction = transaction(
                call = call(
                    methodId = "0x1249c58b",
                    value = BigDecimal.ONE,
                    callData = "0x1249c58b",
                    isOutgoing = false,
                ),
            )

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(
                transferType(coinAmount(BigDecimal.ONE), isOutgoing = false, counterparty = COUNTERPARTY),
            )
        }

        @Test
        fun `GIVEN coin sent with a text that is no whole words WHEN detect THEN transfer`() = runTest {
            // Arrange
            val transaction = transaction(
                call = call(methodId = "0x68656c6c", value = BigDecimal.ONE, callData = "0x68656c6c6f20776f726c64"),
            )

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(
                transferType(coinAmount(BigDecimal.ONE), isOutgoing = true, counterparty = ROUTER),
            )
        }

        @Test
        fun `GIVEN coin sent with a known selector and unaligned data WHEN detect THEN the known method`() = runTest {
            // Arrange
            val transaction = transaction(
                call = call(methodId = "0x0921ecd4", value = BigDecimal.ONE, callData = "0x0921ecd4aabb"),
            )

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(
                yieldDepositType(amount = coinAmount(BigDecimal.ONE), moduleAddress = ROUTER),
            )
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Gasless {

        @Test
        fun `GIVEN gasless transfer paying the recipient and the fee collector WHEN detect THEN transfer`() = runTest {
            // Arrange
            val transaction = transaction(
                tokenTransfers = listOf(
                    tokenTransfer(isOutgoing = true, counterparty = RECIPIENT, methodId = GASLESS),
                    tokenTransfer(
                        isOutgoing = true,
                        amount = BigDecimal.ONE,
                        counterparty = FEE_COLLECTOR.uppercase().replaceFirst("0X", "0x"),
                        methodId = GASLESS,
                    ),
                ),
            )

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(
                transferType(usdc(BigDecimal.TEN), isOutgoing = true, counterparty = RECIPIENT),
            )
        }

        @Test
        fun `GIVEN gasless transaction with the fee payment alone WHEN detect THEN fee payment`() = runTest {
            // Arrange
            val transaction = transaction(
                tokenTransfers = listOf(
                    tokenTransfer(isOutgoing = true, counterparty = FEE_COLLECTOR, methodId = GASLESS),
                ),
            )

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(TxType.FeePayment)
        }

        @Test
        fun `GIVEN gasless transaction paid out by a yield module WHEN detect THEN yield withdrawal`() = runTest {
            // Arrange
            val transaction = transaction(
                tokenTransfers = listOf(
                    tokenTransfer(isOutgoing = false, counterparty = YIELD_MODULE, methodId = GASLESS),
                    tokenTransfer(isOutgoing = true, counterparty = FEE_COLLECTOR, methodId = GASLESS),
                ),
            )

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(
                yieldWithdrawType(
                    tokenContract = USDC,
                    amount = usdc(BigDecimal.TEN),
                    moduleAddress = YIELD_MODULE,
                ),
            )
        }

        @Test
        fun `GIVEN gasless transaction that sent a token to the account module WHEN detect THEN yield deposit`() =
            runTest {
                // Arrange
                val transaction = transaction(
                    tokenTransfers = listOf(
                        tokenTransfer(isOutgoing = true, counterparty = YIELD_MODULE, methodId = GASLESS),
                        tokenTransfer(
                            isOutgoing = true,
                            amount = BigDecimal.ONE,
                            counterparty = FEE_COLLECTOR,
                            methodId = GASLESS,
                        ),
                    ),
                )

                // Act
                val actual = detect(transaction)

                // Assert
                assertThat(actual).isEqualTo(
                    yieldDepositType(
                        tokenContract = USDC,
                        amount = usdc(BigDecimal.TEN),
                        moduleAddress = YIELD_MODULE,
                    ) to TxFeeType.Gasless(fee = usdc(BigDecimal.ONE)),
                )
            }

        @Test
        fun `GIVEN gasless transaction that sent the coin to the account module WHEN detect THEN yield deposit`() =
            runTest {
                // Arrange
                val transaction = transaction(
                    internalTransfers = listOf(
                        internalTransfer(amount = BigDecimal("2"), isOutgoing = true, counterparty = YIELD_MODULE),
                    ),
                    tokenTransfers = listOf(
                        tokenTransfer(
                            isOutgoing = true,
                            amount = BigDecimal.ONE,
                            counterparty = FEE_COLLECTOR,
                            methodId = GASLESS,
                        ),
                    ),
                )

                // Act
                val actual = detect(transaction)

                // Assert
                assertThat(actual).isEqualTo(
                    yieldDepositType(
                        tokenContract = null,
                        amount = coinAmount(BigDecimal("2")),
                        moduleAddress = YIELD_MODULE,
                    ) to TxFeeType.Gasless(fee = usdc(BigDecimal.ONE)),
                )
            }

        @Test
        fun `GIVEN gasless transaction that sent a token to the module and to another WHEN detect THEN transfer`() =
            runTest {
                // Arrange
                val transaction = transaction(
                    tokenTransfers = listOf(
                        tokenTransfer(isOutgoing = true, counterparty = YIELD_MODULE, methodId = GASLESS),
                        tokenTransfer(
                            isOutgoing = true,
                            amount = BigDecimal("4"),
                            counterparty = RECIPIENT,
                            methodId = GASLESS,
                        ),
                    ),
                )

                // Act
                val actual = typeOf(transaction)

                // Assert
                assertThat(actual).isEqualTo(
                    transferType(usdc(BigDecimal("14")), isOutgoing = true, counterparty = null),
                )
            }

        @Test
        fun `GIVEN gasless transaction that sent two tokens to the account module WHEN detect THEN contract call`() =
            runTest {
                // Arrange
                val transaction = transaction(
                    tokenTransfers = listOf(
                        tokenTransfer(isOutgoing = true, counterparty = YIELD_MODULE, methodId = GASLESS),
                        tokenTransfer(
                            token = DAI_TOKEN,
                            isOutgoing = true,
                            counterparty = YIELD_MODULE,
                            methodId = GASLESS,
                        ),
                    ),
                )

                // Act
                val actual = typeOf(transaction)

                // Assert
                assertThat(actual).isEqualTo(unknown(GASLESS))
            }

        @Test
        fun `GIVEN account with no yield module WHEN gasless transaction sent a token to that address THEN transfer`() =
            runTest {
                // Arrange
                coEvery { yieldModuleAddressProvider.getOrFetch(any(), any()) } returns null
                val transaction = transaction(
                    tokenTransfers = listOf(
                        tokenTransfer(isOutgoing = true, counterparty = YIELD_MODULE, methodId = GASLESS),
                    ),
                )

                // Act
                val actual = typeOf(transaction)

                // Assert
                assertThat(actual).isEqualTo(
                    transferType(usdc(BigDecimal.TEN), isOutgoing = true, counterparty = YIELD_MODULE),
                )
            }

        @Test
        fun `GIVEN gasless send from yield WHEN detect THEN transfer paid with the fee in the other token`() = runTest {
            // Arrange
            val transaction = transaction(
                tokenTransfers = listOf(
                    tokenTransfer(
                        isOutgoing = false,
                        amount = BigDecimal("8"),
                        counterparty = YIELD_MODULE,
                        methodId = GASLESS,
                    ),
                    tokenTransfer(
                        isOutgoing = true,
                        amount = BigDecimal("8"),
                        counterparty = RECIPIENT,
                        methodId = GASLESS,
                    ),
                    tokenTransfer(
                        token = DAI_TOKEN,
                        isOutgoing = true,
                        amount = BigDecimal.ONE,
                        counterparty = FEE_COLLECTOR,
                        methodId = GASLESS,
                    ),
                ),
            )

            // Act
            val actual = detect(transaction)

            // Assert
            assertThat(actual).isEqualTo(
                transferType(
                    amount = usdc(BigDecimal("8")),
                    isOutgoing = true,
                    counterparty = RECIPIENT,
                    yieldWithdrawal = usdcWithdrawn(BigDecimal("8")),
                ) to TxFeeType.Gasless(fee = dai(BigDecimal.ONE)),
            )
        }

        @Test
        fun `GIVEN gasless batch with two payouts of the module and a transfer WHEN detect THEN transfer`() = runTest {
            // Arrange
            val transaction = transaction(
                tokenTransfers = listOf(
                    tokenTransfer(
                        isOutgoing = false,
                        amount = BigDecimal("6"),
                        counterparty = YIELD_MODULE,
                        methodId = GASLESS,
                    ),
                    tokenTransfer(
                        isOutgoing = false,
                        amount = BigDecimal("4"),
                        counterparty = YIELD_MODULE,
                        methodId = GASLESS,
                    ),
                    tokenTransfer(
                        isOutgoing = true,
                        amount = BigDecimal("9"),
                        counterparty = RECIPIENT,
                        methodId = GASLESS,
                    ),
                    tokenTransfer(
                        isOutgoing = true,
                        amount = BigDecimal.ONE,
                        counterparty = FEE_COLLECTOR,
                        methodId = GASLESS,
                    ),
                ),
            )

            // Act
            val actual = detect(transaction)

            // Assert
            assertThat(actual).isEqualTo(
                transferType(
                    amount = usdc(BigDecimal("9")),
                    isOutgoing = true,
                    counterparty = RECIPIENT,
                    yieldWithdrawal = usdcWithdrawn(BigDecimal.TEN),
                ) to TxFeeType.Gasless(fee = usdc(BigDecimal.ONE)),
            )
        }

        @Test
        fun `GIVEN gasless that took the module payout and swapped WHEN detect THEN guessed swap with it`() =
            runTest {
                // Arrange
                val transaction = transaction(
                    tokenTransfers = listOf(
                        tokenTransfer(isOutgoing = false, counterparty = YIELD_MODULE, methodId = GASLESS),
                        tokenTransfer(isOutgoing = true, counterparty = ROUTER, methodId = GASLESS),
                        tokenTransfer(
                            token = DAI_TOKEN,
                            amount = BigDecimal("3"),
                            counterparty = ROUTER,
                            methodId = GASLESS,
                        ),
                        tokenTransfer(
                            isOutgoing = true,
                            amount = BigDecimal.ONE,
                            counterparty = FEE_COLLECTOR,
                            methodId = GASLESS,
                        ),
                    ),
                )

                // Act
                val actual = typeOf(transaction)

                // Assert
                assertThat(actual).isEqualTo(
                    TxType.Swap(
                        from = usdc(BigDecimal.TEN),
                        to = dai(BigDecimal("3")),
                        yieldWithdrawal = usdcWithdrawn(BigDecimal.TEN),
                        heuristic = TxType.Swap.Heuristic(methodId = GASLESS, methodName = "unknown"),
                    ),
                )
            }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN gasless swap that paid the router and its fee collector WHEN detect THEN guessed swap of the total`(
            model: GaslessSwapModel,
        ) = runTest {
            // Arrange
            val transaction = transaction(
                internalTransfers = listOfNotNull(
                    internalTransfer(amount = BigDecimal("181.38")).takeIf { model.received == null },
                ),
                tokenTransfers = listOfNotNull(
                    gaslessLeg(amount = "0.024823", counterparty = FEE_COLLECTOR, token = model.feeToken),
                    gaslessLeg(amount = "16.7875", counterparty = ROUTER),
                    gaslessLeg(amount = "0.2125", counterparty = INTEGRATOR),
                    model.received?.let { token ->
                        gaslessLeg(amount = "181.38", counterparty = ROUTER, token = token, isOutgoing = false)
                    },
                ),
            )

            // Act
            val actual = detect(transaction)

            // Assert
            val received = BigDecimal("181.38")
            assertThat(actual).isEqualTo(
                TxType.Swap(
                    from = usdc(BigDecimal("17.0000")),
                    to = model.received?.let { amountOf(it, received) } ?: coinAmount(received),
                    heuristic = TxType.Swap.Heuristic(methodId = GASLESS, methodName = "executeTransaction"),
                ) to TxFeeType.Gasless(fee = amountOf(model.feeToken, BigDecimal("0.024823"))),
            )
        }

        private fun provideTestModels() = listOf(
            GaslessSwapModel(name = "the fee in the paid token", feeToken = USDC_TOKEN, received = null),
            GaslessSwapModel(name = "the fee in a third token", feeToken = DAI_TOKEN, received = null),
            GaslessSwapModel(name = "the fee in the received token", feeToken = DAI_TOKEN, received = DAI_TOKEN),
        )

        private fun gaslessLeg(
            amount: String,
            counterparty: String,
            token: SdkToken = USDC_TOKEN,
            isOutgoing: Boolean = true,
        ) = tokenTransfer(
            token = token,
            isOutgoing = isOutgoing,
            amount = BigDecimal(amount),
            counterparty = counterparty,
            methodId = GASLESS,
            name = "executeTransaction(tuple gaslessTx,bytes signature)",
        )

        @Test
        fun `GIVEN gasless transaction that paid two assets and received one WHEN detect THEN contract call`() =
            runTest {
                // Arrange
                val transaction = transaction(
                    internalTransfers = listOf(internalTransfer(amount = BigDecimal("4"))),
                    tokenTransfers = listOf(
                        tokenTransfer(isOutgoing = true, counterparty = ROUTER, methodId = GASLESS),
                        tokenTransfer(
                            token = DAI_TOKEN,
                            isOutgoing = true,
                            counterparty = ROUTER,
                            methodId = GASLESS,
                        ),
                    ),
                )

                // Act
                val actual = typeOf(transaction)

                // Assert
                assertThat(actual).isEqualTo(unknown(GASLESS))
            }

        @Test
        fun `GIVEN gasless transaction that received a token WHEN detect THEN transfer`() = runTest {
            // Arrange
            val transaction = transaction(tokenTransfers = listOf(tokenTransfer(methodId = GASLESS)))

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(
                transferType(usdc(BigDecimal.TEN), isOutgoing = false, counterparty = COUNTERPARTY),
            )
        }
    }

    @Nested
    inner class GaslessCalls {

        @Test
        fun `GIVEN gasless approve of a token WHEN detect THEN approval paid with the gasless fee`() = runTest {
            // Arrange
            val transaction = gaslessTransaction(
                callData = gaslessCallData(listOf(USDC to approveCalldata("4c4b40"))),
                tokenTransfers = listOf(gaslessFee()),
            )

            // Act
            val actual = detect(transaction)

            // Assert
            assertThat(actual).isEqualTo(
                TxType.Approve(spender = SPENDER, tokenContract = USDC, allowance = usdc(BigDecimal("5.000000"))) to
                    TxFeeType.Gasless(fee = usdc(BigDecimal.ONE)),
            )
        }

        @Test
        fun `GIVEN gasless token transfer WHEN detect THEN transfer paid with the gasless fee`() = runTest {
            // Arrange
            val transaction = gaslessTransaction(
                callData = gaslessCallData(listOf(USDC to transferCalldata(RECIPIENT))),
                tokenTransfers = listOf(
                    tokenTransfer(isOutgoing = true, amount = BigDecimal("8"), counterparty = RECIPIENT),
                    gaslessFee(),
                ),
            )

            // Act
            val actual = detect(transaction)

            // Assert
            assertThat(actual).isEqualTo(
                transferType(usdc(BigDecimal("8")), isOutgoing = true, counterparty = RECIPIENT) to
                    TxFeeType.Gasless(fee = usdc(BigDecimal.ONE)),
            )
        }

        @Test
        fun `GIVEN gasless token transfer paid with the fee in another token WHEN detect THEN the fee is not in it`() =
            runTest {
                // Arrange
                val transaction = gaslessTransaction(
                    callData = gaslessCallData(listOf(USDC to transferCalldata(RECIPIENT))),
                    tokenTransfers = listOf(
                        tokenTransfer(isOutgoing = true, amount = BigDecimal("8"), counterparty = RECIPIENT),
                        gaslessFee(token = DAI_TOKEN),
                    ),
                )

                // Act
                val actual = detect(transaction)

                // Assert
                assertThat(actual).isEqualTo(
                    transferType(usdc(BigDecimal("8")), isOutgoing = true, counterparty = RECIPIENT) to
                        TxFeeType.Gasless(fee = dai(BigDecimal.ONE)),
                )
            }

        @Test
        fun `GIVEN gasless call with no data that sent coin WHEN detect THEN transfer of that coin`() = runTest {
            // Arrange
            val transaction = gaslessTransaction(
                callData = gaslessCallData(listOf(RECIPIENT to "0x")),
                tokenTransfers = listOf(gaslessFee()),
                internalTransfers = listOf(
                    internalTransfer(amount = BigDecimal("2"), isOutgoing = true, counterparty = RECIPIENT),
                ),
            )

            // Act
            val actual = detect(transaction)

            // Assert
            assertThat(actual).isEqualTo(
                transferType(coinAmount(BigDecimal("2")), isOutgoing = true, counterparty = RECIPIENT) to
                    TxFeeType.Gasless(fee = usdc(BigDecimal.ONE)),
            )
        }

        @Test
        fun `GIVEN gasless call with no data and only the fee seen WHEN detect THEN contract call with no transfer`() =
            runTest {
                // Arrange
                val transaction = gaslessTransaction(
                    callData = gaslessCallData(listOf(RECIPIENT to "0x")),
                    tokenTransfers = listOf(gaslessFee()),
                )

                // Act
                val actual = detect(transaction)

                // Assert
                assertThat(actual).isEqualTo(
                    TxType.ContractCall(methodId = null, methodName = null, transfer = null) to
                        TxFeeType.Gasless(fee = usdc(BigDecimal.ONE)),
                )
            }

        @Test
        fun `GIVEN gasless call of a known swap selector WHEN detect THEN swap of what was paid and received`() =
            runTest {
                // Arrange
                val transaction = gaslessTransaction(
                    callData = gaslessCallData(listOf(ROUTER to swapCalldata())),
                    tokenTransfers = listOf(
                        tokenTransfer(isOutgoing = true, amount = BigDecimal("10"), counterparty = ROUTER),
                        tokenTransfer(token = DAI_TOKEN, amount = BigDecimal("3"), counterparty = ROUTER),
                        gaslessFee(),
                    ),
                )

                // Act
                val actual = detect(transaction)

                // Assert
                assertThat(actual).isEqualTo(
                    TxType.Swap(from = usdc(BigDecimal.TEN), to = dai(BigDecimal("3"))) to
                        TxFeeType.Gasless(fee = usdc(BigDecimal.ONE)),
                )
            }

        @Test
        fun `GIVEN gasless exit of the module with a pool payout WHEN detect THEN exit of the target module`() =
            runTest {
                // Arrange
                val exitCall = EthereumYieldSupplyExitCallData(tokenContractAddress = USDC).dataHex
                val transaction = gaslessTransaction(
                    callData = gaslessCallData(listOf(YIELD_MODULE to exitCall)),
                    tokenTransfers = listOf(
                        tokenTransfer(isOutgoing = false, amount = BigDecimal("12"), counterparty = YIELD_POOL),
                        gaslessFee(),
                    ),
                )

                // Act
                val actual = detect(transaction)

                // Assert
                val exit = yieldExitType(
                    tokenContract = USDC,
                    amount = usdc(BigDecimal("12")),
                    moduleAddress = YIELD_MODULE,
                )
                assertThat(actual).isEqualTo(exit to TxFeeType.Gasless(fee = usdc(BigDecimal.ONE)))
            }

        @Test
        fun `GIVEN gasless batch of a token reactivation and an enter WHEN detect THEN deposit`() = runTest {
            // Arrange
            val transaction = gaslessTransaction(
                callData = gaslessCallData(
                    listOf(YIELD_MODULE to reactivateCalldata(), YIELD_MODULE to enterCalldata()),
                ),
                tokenTransfers = listOf(
                    tokenTransfer(isOutgoing = true, amount = BigDecimal("5"), counterparty = YIELD_MODULE),
                    gaslessFee(),
                ),
            )

            // Act
            val actual = detect(transaction)

            // Assert
            assertThat(actual).isEqualTo(
                yieldDepositType(tokenContract = USDC, amount = usdc(BigDecimal("5")), moduleAddress = YIELD_MODULE) to
                    TxFeeType.Gasless(fee = usdc(BigDecimal.ONE)),
            )
        }

        @Test
        fun `GIVEN gasless batch of a token setup, an approval and an enter WHEN detect THEN deposit`() = runTest {
            // Arrange
            val transaction = gaslessTransaction(
                callData = gaslessCallData(
                    listOf(
                        YIELD_MODULE to initTokenCalldata(),
                        USDC to approveCalldata("4c4b40"),
                        YIELD_MODULE to enterCalldata(),
                    ),
                ),
                tokenTransfers = listOf(
                    tokenTransfer(isOutgoing = true, amount = BigDecimal("5"), counterparty = YIELD_MODULE),
                    gaslessFee(),
                ),
            )

            // Act
            val actual = detect(transaction)

            // Assert
            assertThat(actual).isEqualTo(
                yieldDepositType(tokenContract = USDC, amount = usdc(BigDecimal("5")), moduleAddress = YIELD_MODULE) to
                    TxFeeType.Gasless(fee = usdc(BigDecimal.ONE)),
            )
        }

        @Test
        fun `GIVEN gasless batch of an approval and a swap WHEN detect THEN swap`() = runTest {
            // Arrange
            val transaction = gaslessTransaction(
                callData = gaslessCallData(listOf(USDC to approveCalldata("4c4b40"), ROUTER to swapCalldata())),
                tokenTransfers = listOf(
                    tokenTransfer(isOutgoing = true, amount = BigDecimal("10"), counterparty = ROUTER),
                    tokenTransfer(token = DAI_TOKEN, amount = BigDecimal("3"), counterparty = ROUTER),
                    gaslessFee(),
                ),
            )

            // Act
            val actual = detect(transaction)

            // Assert
            assertThat(actual).isEqualTo(
                TxType.Swap(from = usdc(BigDecimal.TEN), to = dai(BigDecimal("3"))) to
                    TxFeeType.Gasless(fee = usdc(BigDecimal.ONE)),
            )
        }

        @Test
        fun `GIVEN gasless batch of an approval alone WHEN detect THEN approval`() = runTest {
            // Arrange
            val transaction = gaslessTransaction(
                callData = gaslessCallData(listOf(USDC to approveCalldata("4c4b40")), isBatch = true),
                tokenTransfers = listOf(gaslessFee()),
            )

            // Act
            val actual = detect(transaction)

            // Assert
            assertThat(actual).isEqualTo(
                TxType.Approve(spender = SPENDER, tokenContract = USDC, allowance = usdc(BigDecimal("5.000000"))) to
                    TxFeeType.Gasless(fee = usdc(BigDecimal.ONE)),
            )
        }

        @Test
        fun `GIVEN gasless batch of a transfer and a swap WHEN detect THEN contract call of the batch selector`() =
            runTest {
                // Arrange
                val transaction = gaslessTransaction(
                    callData = gaslessCallData(
                        listOf(USDC to transferCalldata(RECIPIENT), ROUTER to swapCalldata()),
                    ),
                    tokenTransfers = listOf(
                        tokenTransfer(isOutgoing = true, amount = BigDecimal("10"), counterparty = ROUTER),
                        tokenTransfer(token = DAI_TOKEN, amount = BigDecimal("3"), counterparty = ROUTER),
                        gaslessFee(),
                    ),
                )

                // Act
                val actual = detect(transaction)

                // Assert
                assertThat(actual).isEqualTo(unknown(GASLESS) to TxFeeType.Gasless(fee = usdc(BigDecimal.ONE)))
            }

        @Test
        fun `GIVEN gasless call of an unknown selector WHEN detect THEN contract call of that selector`() = runTest {
            // Arrange
            val transaction = gaslessTransaction(
                callData = gaslessCallData(listOf(ROUTER to "0xdeadbeef" + "0".repeat(WORD_HEX_LENGTH))),
                tokenTransfers = listOf(gaslessFee()),
            )

            // Act
            val actual = detect(transaction)

            // Assert
            assertThat(actual).isEqualTo(unknown("0xdeadbeef") to TxFeeType.Gasless(fee = usdc(BigDecimal.ONE)))
        }

        @Test
        fun `GIVEN gasless swap from yield WHEN detect THEN swap that carries the withdrawal`() = runTest {
            // Arrange
            val transaction = gaslessTransaction(
                callData = gaslessCallData(listOf(ROUTER to swapCalldata())),
                tokenTransfers = listOf(
                    tokenTransfer(isOutgoing = false, amount = BigDecimal("10"), counterparty = YIELD_POOL),
                    tokenTransfer(isOutgoing = true, amount = BigDecimal("10"), counterparty = ROUTER),
                    tokenTransfer(token = DAI_TOKEN, amount = BigDecimal("3"), counterparty = ROUTER),
                    gaslessFee(),
                ),
            )

            // Act
            val actual = detect(transaction)

            // Assert
            assertThat(actual).isEqualTo(
                TxType.Swap(
                    from = usdc(BigDecimal.TEN),
                    to = dai(BigDecimal("3")),
                    yieldWithdrawal = usdcWithdrawn(BigDecimal.TEN),
                ) to TxFeeType.Gasless(fee = usdc(BigDecimal.ONE)),
            )
        }

        @Test
        fun `GIVEN gasless yield send to a recipient with a pool payout WHEN detect THEN transfer carrying it`() =
            runTest {
                // Arrange
                val transaction = gaslessTransaction(
                    callData = gaslessCallData(listOf(YIELD_MODULE to yieldSendCalldata())),
                    tokenTransfers = listOf(
                        tokenTransfer(isOutgoing = false, amount = BigDecimal("10"), counterparty = YIELD_POOL),
                        tokenTransfer(isOutgoing = true, amount = BigDecimal("8"), counterparty = RECIPIENT),
                        gaslessFee(token = DAI_TOKEN),
                    ),
                )

                // Act
                val actual = detect(transaction)

                // Assert
                assertThat(actual).isEqualTo(
                    transferType(
                        amount = usdc(BigDecimal("8")),
                        isOutgoing = true,
                        counterparty = RECIPIENT,
                        yieldWithdrawal = usdcWithdrawn(BigDecimal.TEN),
                    ) to TxFeeType.Gasless(fee = dai(BigDecimal.ONE)),
                )
            }

        private fun gaslessFee(token: SdkToken = USDC_TOKEN) =
            tokenTransfer(token = token, isOutgoing = true, amount = BigDecimal.ONE, counterparty = FEE_COLLECTOR)
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class GaslessCallDataThatDoesNotDecode {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN call data that does not decode WHEN detect THEN the legs tell the type`(callData: String) =
            runTest {
                // Arrange
                val transaction = gaslessTransaction(
                    callData = callData,
                    tokenTransfers = listOf(
                        tokenTransfer(isOutgoing = false, amount = BigDecimal("8"), counterparty = YIELD_MODULE),
                        tokenTransfer(isOutgoing = true, amount = BigDecimal("8"), counterparty = RECIPIENT),
                        tokenTransfer(
                            token = DAI_TOKEN,
                            isOutgoing = true,
                            amount = BigDecimal.ONE,
                            counterparty = FEE_COLLECTOR,
                        ),
                    ),
                )

                // Act
                val actual = detect(transaction)

                // Assert
                assertThat(actual).isEqualTo(
                    transferType(
                        amount = usdc(BigDecimal("8")),
                        isOutgoing = true,
                        counterparty = RECIPIENT,
                        yieldWithdrawal = usdcWithdrawn(BigDecimal("8")),
                    ) to TxFeeType.Gasless(fee = dai(BigDecimal.ONE)),
                )
            }

        private fun provideTestModels(): List<String> {
            val valid = gaslessCallData(listOf(ROUTER to swapCalldata()))

            return listOf(
                GASLESS + "deadbeef",
                "0x4b072692" + "deadbeef",
                valid.take(GASLESS_CUT_LENGTH),
                "0x6234d42b" + valid.drop(GASLESS_SELECTOR_LENGTH),
            )
        }
    }

    @Nested
    inner class JointAccount {

        private val jointNetwork: Network = factory.ethereum.network.let { network ->
            val derivationPath = Network.DerivationPath.Joint(value = "m/44'/60'/888888'/0/2")
            network.copy(
                id = Network.ID(rawId = network.id.rawId, derivationPath = derivationPath),
                derivationPath = derivationPath,
            )
        }
        private val jointCoin: CryptoCurrency.Coin = factory.ethereum.copy(network = jointNetwork)

        @Test
        fun `GIVEN the Safe executing a token transfer WHEN detect THEN joint transfer`() = runTest {
            // Arrange
            val transaction = safeExecution(callData = tokenTransferCalldata())

            // Act
            val actual = typeOf(transaction, jointCoin)

            // Assert
            assertThat(actual).isEqualTo(
                TxType.Joint.Transfer(
                    recipient = RECIPIENT,
                    amount = amountOf(USDT_TOKEN, BigDecimal("1.000000"), jointCoin.network),
                    signaturesCount = 2,
                    refundCap = coinAmount(jointCoin, REFUND_CAP_RAW.movePointLeft(jointCoin.decimals)),
                ),
            )
        }

        @Test
        fun `GIVEN the Safe refunding in a token the transaction moved WHEN detect THEN refund cap in that token`() =
            runTest {
                // Arrange
                val transaction = safeExecution(callData = tokenTransferCalldata(gasToken = USDT))

                // Act
                val actual = typeOf(transaction, jointCoin)

                // Assert
                assertThat((actual as TxType.Joint.Transfer).refundCap).isEqualTo(
                    amountOf(USDT_TOKEN, REFUND_CAP_RAW.movePointLeft(USDT_TOKEN.decimals), jointCoin.network),
                )
            }

        @Test
        fun `GIVEN the Safe refunding in a token nobody knows WHEN detect THEN no refund cap and the token is asked`() =
            runTest {
                // Arrange
                val transaction = safeExecution(callData = tokenTransferCalldata(gasToken = DAI))

                // Act
                val actual = typeOf(transaction, jointCoin)

                // Assert
                assertThat((actual as TxType.Joint.Transfer).refundCap).isNull()
                verify(exactly = 1) {
                    tokenInfoRepository.fetchMissing(setOf(ExpressAsset.ID(jointCoin.network.rawId, DAI)))
                }
            }

        @Test
        fun `GIVEN personal account WHEN a Safe executes a transfer THEN it is only a contract call`() = runTest {
            // Arrange
            val transaction = safeExecution(callData = tokenTransferCalldata(), safe = OTHER_SAFE)

            // Act
            val actual = typeOf(transaction)

            // Assert
            assertThat(actual).isEqualTo(contractCall(SAFE_EXEC, "execTransaction"))
        }

        @Test
        fun `GIVEN another Safe executing WHEN detect THEN contract call`() = runTest {
            // Arrange
            val transaction = safeExecution(callData = tokenTransferCalldata(), safe = OTHER_SAFE)

            // Act
            val actual = typeOf(transaction, jointCoin)

            // Assert
            assertThat(actual).isEqualTo(contractCall(SAFE_EXEC, "execTransaction").copy(transfer = safeTransfer()))
        }

        @Test
        fun `GIVEN calldata that does not decode WHEN detect THEN contract call`() = runTest {
            // Arrange
            val transaction = safeExecution(callData = tokenTransferCalldata().take(200))

            // Act
            val actual = typeOf(transaction, jointCoin)

            // Assert
            assertThat(actual).isEqualTo(contractCall(SAFE_EXEC, "execTransaction").copy(transfer = safeTransfer()))
        }

        @Test
        fun `GIVEN transaction of nothing but the Safe refunding the relayer WHEN detect THEN fee payment`() = runTest {
            // Arrange
            val transaction = transaction(
                internalTransfers = listOf(internalTransfer(isOutgoing = true, counterparty = RELAYER)),
            )

            // Act
            val actual = detect(transaction, jointCoin)

            // Assert
            assertThat(actual).isEqualTo(TxType.FeePayment to TxFeeType.Gasless(fee = jointCoinAmount(BigDecimal.ONE)))
        }

        @Test
        fun `GIVEN the Safe paying someone else WHEN detect THEN not a fee payment`() = runTest {
            // Arrange
            val transaction = transaction(
                internalTransfers = listOf(internalTransfer(isOutgoing = true, counterparty = RECIPIENT)),
            )

            // Act
            val actual = typeOf(transaction, jointCoin)

            // Assert
            assertThat(actual).isNotEqualTo(TxType.FeePayment)
        }

        @Test
        fun `GIVEN the Safe executing a transfer and refunding the relayer WHEN detect THEN gasless fee`() = runTest {
            // Arrange
            val transaction = safeExecution(callData = tokenTransferCalldata())

            // Act
            val actual = detect(transaction, jointCoin).second

            // Assert
            assertThat(actual).isEqualTo(TxFeeType.Gasless(fee = jointCoinAmount(BigDecimal("0.01"))))
        }

        @Test
        fun `GIVEN the Safe paying a gasless collector in its own execution WHEN detect THEN that is no fee`() = runTest {
            // Arrange
            val transaction = safeExecution(callData = tokenTransferCalldata()).copy(
                internalTransfers = listOf(internalTransfer(isOutgoing = true, counterparty = FEE_COLLECTOR)),
            )

            // Act
            val actual = detect(transaction, jointCoin).second

            // Assert
            assertThat(actual).isEqualTo(TxFeeType.None)
        }

        private fun jointCoinAmount(value: BigDecimal) = coinAmount(jointCoin, value)

        private fun safeTransfer() = transferType(
            amount = amountOf(USDT_TOKEN, BigDecimal.ONE, jointCoin.network),
            isOutgoing = true,
            counterparty = RECIPIENT,
        )

        private fun safeExecution(callData: String, safe: String = ADDRESS) = transaction(
            call = EtherscanTransaction.Call(
                from = RELAYER,
                to = safe,
                value = BigDecimal.ZERO,
                isOutgoing = false,
                status = TxInfo.TransactionStatus.Confirmed,
                fee = null,
                methodId = SAFE_EXEC,
                functionName = "execTransaction",
                callData = callData,
            ),
            internalTransfers = listOf(
                internalTransfer(amount = BigDecimal("0.01"), isOutgoing = true, counterparty = RELAYER),
            ),
            tokenTransfers = listOf(
                tokenTransfer(token = USDT_TOKEN, amount = BigDecimal.ONE, isOutgoing = true, counterparty = RECIPIENT),
            ),
        )

        private fun tokenTransferCalldata(gasToken: String = ZERO_ADDRESS): String {
            fun word(value: Long) = value.toString(16).padStart(WORD_HEX_LENGTH, '0')
            fun addressWord(address: String) = address.removePrefix("0x").lowercase().padStart(WORD_HEX_LENGTH, '0')

            val innerData = TRANSFER.removePrefix("0x") + addressWord(RECIPIENT) + word(ONE_USDT_RAW)
            val dataBytes = innerData.length / 2
            val paddedData = innerData.padEnd((dataBytes + WORD_BYTES - 1) / WORD_BYTES * WORD_HEX_LENGTH, '0')
            val signaturesOffset = DATA_OFFSET + WORD_BYTES + paddedData.length / 2
            val signatures = "11".repeat(SIGNATURE_BYTES) + "22".repeat(SIGNATURE_BYTES)

            return SAFE_EXEC +
                addressWord(USDT) + word(0) + word(DATA_OFFSET.toLong()) + word(0) +
                word(SAFE_TX_GAS) + word(BASE_GAS) + word(GAS_PRICE) + addressWord(gasToken) +
                addressWord(RELAYER) + word(signaturesOffset.toLong()) +
                word(dataBytes.toLong()) + paddedData +
                word((SIGNATURE_BYTES * 2).toLong()) + signatures
        }
    }

    @Nested
    inner class FeeTypes {

        @Test
        fun `GIVEN call signed by the account WHEN detect THEN network fee`() = runTest {
            // Arrange
            val transaction = transaction(call = call(value = BigDecimal.ONE))

            // Act
            val actual = detect(transaction).second

            // Assert
            assertThat(actual).isEqualTo(TxFeeType.Network(fee = coinAmount(BigDecimal("0.001"))))
        }

        @Test
        fun `GIVEN call signed by the account that failed WHEN detect THEN network fee`() = runTest {
            // Arrange
            val transaction = transaction(
                call = call(methodId = SWAP, status = TxInfo.TransactionStatus.Failed),
            )

            // Act
            val actual = detect(transaction).second

            // Assert
            assertThat(actual).isEqualTo(TxFeeType.Network(fee = coinAmount(BigDecimal("0.001"))))
        }

        @Test
        fun `GIVEN coin received in a call someone else signed WHEN detect THEN no fee`() = runTest {
            // Arrange
            val transaction = transaction(call = call(value = BigDecimal.ONE, isOutgoing = false))

            // Act
            val actual = detect(transaction).second

            // Assert
            assertThat(actual).isEqualTo(TxFeeType.None)
        }

        @Test
        fun `GIVEN token received with no call WHEN detect THEN no fee`() = runTest {
            // Arrange
            val transaction = transaction(tokenTransfers = listOf(tokenTransfer()))

            // Act
            val actual = detect(transaction).second

            // Assert
            assertThat(actual).isEqualTo(TxFeeType.None)
        }

        @Test
        fun `GIVEN gasless transfer paying the fee collector WHEN detect THEN gasless fee`() = runTest {
            // Arrange
            val transaction = transaction(
                tokenTransfers = listOf(
                    tokenTransfer(isOutgoing = true, counterparty = RECIPIENT, methodId = GASLESS),
                    tokenTransfer(isOutgoing = true, counterparty = FEE_COLLECTOR, methodId = GASLESS),
                ),
            )

            // Act
            val actual = detect(transaction)

            // Assert
            assertThat(actual).isEqualTo(
                transferType(usdc(BigDecimal.TEN), isOutgoing = true, counterparty = RECIPIENT) to
                    TxFeeType.Gasless(fee = usdc(BigDecimal.TEN)),
            )
        }

        @Test
        fun `GIVEN gasless transfer paying the fee in a cached token WHEN detect THEN the fee carries the cached currency`() =
            runTest {
                // Arrange
                cachedTokens.value = setOf(usdcToken)
                val transaction = transaction(
                    tokenTransfers = listOf(
                        tokenTransfer(isOutgoing = true, counterparty = FEE_COLLECTOR, methodId = GASLESS),
                    ),
                )

                // Act
                val actual = detect(transaction).second

                // Assert
                assertThat(actual).isEqualTo(TxFeeType.Gasless(fee = tokenAmount(usdcToken, BigDecimal.TEN)))
            }

        @Test
        fun `GIVEN gasless call that paid the collector in two legs WHEN detect THEN the fee is their sum`() = runTest {
            // Arrange
            val transaction = transaction(
                tokenTransfers = listOf(
                    tokenTransfer(isOutgoing = true, counterparty = RECIPIENT, methodId = GASLESS),
                    tokenTransfer(
                        isOutgoing = true,
                        amount = BigDecimal("0.3"),
                        counterparty = FEE_COLLECTOR,
                        methodId = GASLESS,
                    ),
                    tokenTransfer(
                        isOutgoing = true,
                        amount = BigDecimal("0.2"),
                        counterparty = FEE_COLLECTOR,
                        methodId = GASLESS,
                    ),
                ),
            )

            // Act
            val actual = detect(transaction).second

            // Assert
            assertThat(actual).isEqualTo(TxFeeType.Gasless(fee = usdc(BigDecimal("0.5"))))
        }

        @Test
        fun `GIVEN gasless call that paid in two assets WHEN detect THEN the fee is the first asset only`() =
            runTest {
                // Arrange
                val transaction = transaction(
                    internalTransfers = listOf(internalTransfer(isOutgoing = true, counterparty = FEE_COLLECTOR)),
                    tokenTransfers = listOf(
                        tokenTransfer(isOutgoing = true, counterparty = FEE_COLLECTOR, methodId = GASLESS),
                    ),
                )

                // Act
                val actual = detect(transaction).second

                // Assert
                assertThat(actual).isEqualTo(TxFeeType.Gasless(fee = coinAmount(BigDecimal.ONE)))
            }

        @Test
        fun `GIVEN gasless call that paid no collector WHEN detect THEN no fee`() = runTest {
            // Arrange
            val transaction = transaction(
                tokenTransfers = listOf(
                    tokenTransfer(isOutgoing = true, counterparty = RECIPIENT, methodId = GASLESS),
                ),
            )

            // Act
            val actual = detect(transaction).second

            // Assert
            assertThat(actual).isEqualTo(TxFeeType.None)
        }

        @Test
        fun `GIVEN look-alike transfer to the fee collector in no gasless call WHEN detect THEN no fee`() = runTest {
            // Arrange
            val transaction = transaction(
                tokenTransfers = listOf(
                    tokenTransfer(isOutgoing = true, counterparty = FEE_COLLECTOR, methodId = TRANSFER),
                ),
            )

            // Act
            val actual = detect(transaction)

            // Assert
            assertThat(actual).isEqualTo(
                transferType(usdc(BigDecimal.TEN), isOutgoing = true, counterparty = FEE_COLLECTOR) to TxFeeType.None,
            )
        }
    }

    @Nested
    inner class Reference {

        @Test
        fun `GIVEN gasless fee addresses that fail to load once WHEN detect THEN they are retried and the fee found`() =
            runTest {
                // Arrange
                coEvery { gaslessTransactionRepository.getGaslessFeeAddresses() } throws
                    IllegalStateException("not reachable") andThen setOf(FEE_COLLECTOR)
                val transaction = transaction(
                    tokenTransfers = listOf(
                        tokenTransfer(isOutgoing = true, counterparty = FEE_COLLECTOR, methodId = GASLESS),
                    ),
                )

                // Act
                val actual = detect(transaction)

                // Assert
                assertThat(actual).isEqualTo(TxType.FeePayment to TxFeeType.Gasless(fee = usdc(BigDecimal.TEN)))
            }
    }

    data class YieldCallModel(
        val selector: String,
        val callData: String?,
        val legs: List<EtherscanTransaction.TokenTransfer>,
        val expected: TxType,
    )

    data class StatusModel(val callStatus: TxInfo.TransactionStatus?, val expected: TxStatus)

    data class FailedCallModel(val call: EtherscanTransaction.Call, val expected: TxType)

    data class NetModel(
        val legs: List<EtherscanTransaction.TokenTransfer>,
        val expected: TxType,
    )

    data class NoPayoutModel(
        val call: EtherscanTransaction.Call,
        val legs: List<EtherscanTransaction.TokenTransfer>,
        val expected: TxType,
    )

    data class MethodModel(
        val selector: String?,
        val functionName: String? = null,
        val callData: String? = null,
        val expected: TxType,
    )

    /** @property received what the swap brought, `null` for the coin */
    data class GaslessSwapModel(val name: String, val feeToken: SdkToken, val received: SdkToken?) {

        override fun toString(): String = name
    }

    private fun unknown(selector: String?) = TxType.ContractCall(methodId = selector, methodName = null)

    private fun contractCall(selector: String?, name: String?) = TxType.ContractCall(methodId = selector, methodName = name)

    private fun coinAmount(value: BigDecimal) = coinAmount(coin, value)

    private fun usdc(value: BigDecimal) = amountOf(USDC_TOKEN, value)

    private fun dai(value: BigDecimal) = amountOf(DAI_TOKEN, value)

    private fun amountOf(token: SdkToken, value: BigDecimal, network: Network = coin.network) =
        tokenAmount(customToken(network, token.contractAddress, token.symbol, token.decimals, token.name), value)

    private fun gaslessTransaction(
        callData: String,
        tokenTransfers: List<EtherscanTransaction.TokenTransfer>,
        internalTransfers: List<EtherscanTransaction.InternalTransfer> = emptyList(),
    ) = transaction(
        internalTransfers = internalTransfers,
        tokenTransfers = tokenTransfers.map {
            it.copy(methodId = callData.take(GASLESS_SELECTOR_LENGTH), callData = callData)
        },
    )

    private fun transferCalldata(to: String, amountHex: String = "8") =
        TRANSFER + to.removePrefix("0x").padStart(WORD_HEX_LENGTH, '0') + amountHex.padStart(WORD_HEX_LENGTH, '0')

    private fun swapCalldata() = SWAP + "0".repeat(WORD_HEX_LENGTH)

    private fun yieldSendCalldata() = YIELD_SEND + "0".repeat(WORD_HEX_LENGTH)

    private fun moduleSendCalldata(token: String, destination: String, amountHex: String): String {
        val addressWords = listOf(token, destination)
            .joinToString("") { it.removePrefix("0x").padStart(WORD_HEX_LENGTH, '0') }

        return YIELD_SEND + addressWords + amountHex.padStart(WORD_HEX_LENGTH, '0')
    }

    private fun enterCalldata() = EthereumYieldSupplyEnterCallData(tokenContractAddress = USDC).dataHex

    private fun reactivateCalldata() =
        EthereumYieldSupplyReactivateTokenCallData(tokenContractAddress = USDC, maxNetworkFee = maxYieldFee()).dataHex

    private fun initTokenCalldata() =
        EthereumYieldSupplyInitTokenCallData(tokenContractAddress = USDC, maxNetworkFee = maxYieldFee()).dataHex

    private fun maxYieldFee() = Amount(value = BigDecimal("0.1"), blockchain = Blockchain.Polygon)

    private fun usdcWithdrawn(value: BigDecimal, moduleAddress: String? = YIELD_MODULE) =
        yieldWithdrawType(tokenContract = USDC, amount = usdc(value), moduleAddress = moduleAddress)

    private fun approveCalldata(allowanceHex: String): String =
        APPROVE + SPENDER.removePrefix("0x").padStart(WORD_HEX_LENGTH, '0') + allowanceHex.padStart(WORD_HEX_LENGTH, '0')

    @Nested
    inner class ReferenceRetry {

        private val ethereum = factory.createCoin(Blockchain.Ethereum)
        private val transaction = transaction(call = call(value = BigDecimal.ONE))

        @Test
        fun `GIVEN gasless fee addresses that fail on every try and an Ethereum account WHEN detect THEN it gives up`() =
            runTest {
                // Arrange
                coEvery { gaslessTransactionRepository.getGaslessFeeAddresses() } throws IllegalStateException("503")

                // Act
                val actual = try {
                    retryingDetector().detect(transaction)
                    null
                } catch (e: LoadGaveUpException) {
                    e
                }

                // Assert
                assertThat(actual).isInstanceOf(LoadGaveUpException::class.java)
                coVerify(exactly = MAX_RETRIES + 1) { gaslessTransactionRepository.getGaslessFeeAddresses() }
            }

        @Test
        fun `GIVEN gasless fee addresses that fail once and an Ethereum account WHEN detect THEN the type is found`() =
            runTest {
                // Arrange
                coEvery { gaslessTransactionRepository.getGaslessFeeAddresses() } throws
                    IllegalStateException("503") andThen setOf(FEE_COLLECTOR)

                // Act
                val actual = retryingDetector().detect(transaction).typeAndFee.first

                // Assert
                assertThat(actual).isEqualTo(
                    transferType(coinAmount(coin = ethereum, value = BigDecimal.ONE), counterparty = ROUTER),
                )
                coVerify(exactly = 2) { gaslessTransactionRepository.getGaslessFeeAddresses() }
            }

        @Test
        fun `GIVEN collectors and user tokens WHEN gaslessFees THEN they come in lower case and no request is made`() =
            runTest {
                // Arrange
                coEvery { gaslessTransactionRepository.getGaslessFeeAddresses() } returns
                    setOf(FEE_COLLECTOR.uppercase())
                val userToken = feeToken(contract = USDC.uppercase())

                // Act
                val actual = retryingDetector().gaslessFees(userTokens = listOf(userToken))

                // Assert
                assertThat(actual.collectors).containsExactly(FEE_COLLECTOR)
                assertThat(actual.userTokens).containsExactly(USDC.lowercase())
                coVerify(exactly = 0) { gaslessTransactionRepository.getSupportedTokens(any()) }
            }

        @Test
        fun `GIVEN gasless fee addresses that fail on every try WHEN gaslessFees THEN there are no collectors`() =
            runTest {
                // Arrange
                coEvery { gaslessTransactionRepository.getGaslessFeeAddresses() } throws IllegalStateException("503")

                // Act
                val actual = retryingDetector().gaslessFees(userTokens = emptyList())

                // Assert
                assertThat(actual.collectors).isEmpty()
            }

        @Test
        fun `GIVEN the service names its tokens WHEN loadServiceTokens THEN their contracts come in lower case`() =
            runTest {
                // Arrange
                coEvery { gaslessTransactionRepository.getSupportedTokens(ethereum.network) } returns
                    setOf(feeToken(contract = USDC.uppercase()), ethereum)

                // Act
                val actual = retryingDetector().gaslessFees(userTokens = emptyList()).loadServiceTokens()

                // Assert
                assertThat(actual).containsExactly(USDC.lowercase())
            }

        @Test
        fun `GIVEN a service that fails on every try WHEN loadServiceTokens THEN there are none`() = runTest {
            // Arrange
            coEvery { gaslessTransactionRepository.getSupportedTokens(any()) } throws IllegalStateException("503")

            // Act
            val actual = retryingDetector().gaslessFees(userTokens = emptyList()).loadServiceTokens()

            // Assert
            assertThat(actual).isEmpty()
            coVerify(exactly = MAX_RETRIES + 1) { gaslessTransactionRepository.getSupportedTokens(any()) }
        }

        private fun feeToken(contract: String) = factory.createToken(
            blockchain = Blockchain.Ethereum,
            contractAddress = contract,
            symbol = "USDC",
            decimals = 6,
        )

        private fun TestScope.retryingDetector() = TxTypeDetector(
            context = TxTypeContext(
                address = ADDRESS,
                coin = ethereum,
                userWalletId = USER_WALLET_ID,
                scope = backgroundScope,
            ),
            gaslessTransactionRepository = gaslessTransactionRepository,
            jointRefundReceiverProvider = refundReceiverProvider(RELAYER),
            yieldModuleAddressProvider = yieldModuleAddressProvider,
            tokenInfoRepository = tokenInfoRepository,
            excludedBlockchains = ExcludedBlockchains(),
            networkReserveProvider = networkReserveProvider(),
            retry = LoadRetry(maxRetries = MAX_RETRIES, baseDelayMillis = 1, jitterMillis = 0, random = Random.Default),
        )
    }

    private fun transaction(
        call: EtherscanTransaction.Call? = null,
        internalTransfers: List<EtherscanTransaction.InternalTransfer> = emptyList(),
        tokenTransfers: List<EtherscanTransaction.TokenTransfer> = emptyList(),
    ) = EtherscanTransaction(
        hash = "0xhash",
        blockNumber = 100,
        timestampMillis = 1_790_025_057_000,
        call = call,
        internalTransfers = internalTransfers,
        tokenTransfers = tokenTransfers,
    )

    private fun call(
        methodId: String? = null,
        functionName: String? = null,
        callData: String? = null,
        value: BigDecimal? = BigDecimal.ZERO,
        isOutgoing: Boolean = true,
        to: String? = ROUTER,
        status: TxInfo.TransactionStatus = TxInfo.TransactionStatus.Confirmed,
    ) = EtherscanTransaction.Call(
        from = if (isOutgoing) ADDRESS else COUNTERPARTY,
        to = if (isOutgoing) to else ADDRESS,
        value = value,
        isOutgoing = isOutgoing,
        status = status,
        fee = if (isOutgoing) BigDecimal("0.001") else null,
        methodId = methodId,
        functionName = functionName,
        callData = callData,
    )

    private fun internalTransfer(
        amount: BigDecimal = BigDecimal.ONE,
        isOutgoing: Boolean = false,
        counterparty: String = ROUTER,
    ) = EtherscanTransaction.InternalTransfer(
        from = if (isOutgoing) ADDRESS else counterparty,
        to = if (isOutgoing) counterparty else ADDRESS,
        amount = amount,
        isOutgoing = isOutgoing,
        type = "call",
        traceId = "0_1",
        status = TxInfo.TransactionStatus.Confirmed,
    )

    private fun tokenTransfer(
        token: SdkToken = USDC_TOKEN,
        amount: BigDecimal = BigDecimal.TEN,
        isOutgoing: Boolean = false,
        counterparty: String = COUNTERPARTY,
        methodId: String? = null,
        name: String? = null,
        callData: String? = null,
    ) = EtherscanTransaction.TokenTransfer(
        from = if (isOutgoing) ADDRESS else counterparty,
        to = if (isOutgoing) counterparty else ADDRESS,
        token = token,
        amount = amount,
        isOutgoing = isOutgoing,
        reputation = EtherscanTransaction.Reputation.Neutral,
        methodId = methodId,
        functionName = name,
        callData = callData,
    )

    private companion object {
        const val MAX_RETRIES = 3
        const val ADDRESS = "0x4cd2b9a4197dd56e8bde666691a18b2bfa9d3c74"
        const val COUNTERPARTY = "0xcea45eb16b3aa9daa98237efdcbc1c0263fae07f"
        const val ROUTER = "0x1111111254eeb25477b68fb85ed929f73a960582"
        const val INTEGRATOR = "0x2222222222222222222222222222222222222222"
        const val FEE_COLLECTOR = "0xaf722f46145fbb106379d506ed3a5b96f110c8e5"
        const val YIELD_MODULE = "0x45a1169e6b80153b3606c23a3e9515a2de7976b3"
        const val YIELD_POOL = "0xa4d94019934d8333ef880abffbf2fdd611c762bd"
        const val UNLISTED_POOL = "0x35a73bacb1000000000000000000000000000000"
        const val AAVE_POOL = "0x794a61358d6845594f94dc1db02a252b5b4814ad"
        const val OTHER_MODULE = "0x3333333333333333333333333333333333333333"
        const val POOL = "0x6666666666666666666666666666666666666666"
        const val DISTRIBUTOR = "0x8888888888888888888888888888888888888888"
        const val VAULT = "0x7777777777777777777777777777777777777777"
        const val SPENDER = "0x6dbd0c1957dfe9d85f74b8fe3a355b268a39ec91"
        const val RECIPIENT = "0x5555555555555555555555555555555555555555"
        const val RELAYER = "0x5f2c435df8d00d0cf842a52dd166b1dcd69734c2"
        const val OTHER_SAFE = "0x9ac8cebb0ee0efd32c57e9824e5d332e042d04df"
        const val NEW_IMPLEMENTATION = "0x4444444444444444444444444444444444444444"
        const val ZERO_ADDRESS = "0x0000000000000000000000000000000000000000"

        const val USDC = "0x3c499c542cef5e3811e1192ce70d8cc03d5c3359"
        const val DAI = "0x8f3cf7ad23cd3cadbd9735aff958023239c6a063"
        const val WETH = "0x7ceb23fd6bc0add59e62ac25578270cff1b9f619"
        const val USDT = "0xdac17f958d2ee523a2206206994597c13d831ec7"
        val USDC_TOKEN = SdkToken(name = "USD Coin", symbol = "USDC", contractAddress = USDC, decimals = 6)
        val DAI_TOKEN = SdkToken(name = "Dai", symbol = "DAI", contractAddress = DAI, decimals = 18)
        val WETH_TOKEN = SdkToken(name = "Wrapped Ether", symbol = "WETH", contractAddress = WETH, decimals = 18)
        val USDT_TOKEN = SdkToken(name = "Tether", symbol = "USDT", contractAddress = USDT, decimals = 6)

        const val TRANSFER = "0xa9059cbb"
        const val STAKE = "0xe4457a8a"
        const val UNSTAKE = "0xe570b78b"
        const val WITHDRAW_STAKE = "0xaad3ec96"
        const val CLAIM_REWARDS = "0xc7b8981c"
        const val RESTAKE = "0x59491871"
        const val CLAIM_MERKL = "0xb4701e3e"
        const val ENTER_EXIT_QUEUE = "0x8ceab9aa"
        const val CLAIM_EXITED_ASSETS = "0x8697d2c2"
        const val APPROVE = "0x095ea7b3"
        const val SWAP = "0x12aa3caf"
        const val GASLESS = "0xf9b181bf"
        const val YIELD_SEND = "0x0779afe6"
        const val SAFE_EXEC = "0x6a761202"
        const val UPGRADE_TO_AND_CALL = "0x4f1ef286"

        const val WORD_HEX_LENGTH = 64
        const val GASLESS_SELECTOR_LENGTH = 10
        const val GASLESS_CUT_LENGTH = GASLESS_SELECTOR_LENGTH + WORD_HEX_LENGTH * 5
        const val MODULE_SEND_CUT_LENGTH = GASLESS_SELECTOR_LENGTH + WORD_HEX_LENGTH * 2 + 10
        const val WORD_BYTES = 32
        const val DATA_OFFSET = 320
        const val SIGNATURE_BYTES = 65
        const val ONE_USDT_RAW = 1_000_000L
        const val SAFE_TX_GAS = 31_500L
        const val BASE_GAS = 110_000L
        const val GAS_PRICE = 446_585_022_236L
        val REFUND_CAP_RAW = BigDecimal((SAFE_TX_GAS + BASE_GAS) * GAS_PRICE)
        val USER_WALLET_ID = UserWalletId("0123456789abcdef")
    }
}