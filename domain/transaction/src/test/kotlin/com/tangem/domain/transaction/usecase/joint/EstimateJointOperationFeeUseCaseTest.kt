package com.tangem.domain.transaction.usecase.joint

import arrow.core.left
import arrow.core.right
import arrow.core.some
import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchain.common.transaction.Fee
import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.tangem.domain.account.status.usecase.GetAccountCurrencyStatusUseCase
import com.tangem.domain.jointaccount.gas.JointGasTokenResolver
import com.tangem.domain.jointaccount.gas.SafeTxGasBuilder
import com.tangem.domain.jointaccount.model.SafeGasToken
import com.tangem.domain.jointaccount.model.SafeInnerCall
import com.tangem.domain.jointaccount.model.SafeTx
import com.tangem.domain.jointaccount.network.JointNetworkReader
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.account.AccountId
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.models.yield.supply.YieldSupplyContribution
import com.tangem.domain.models.yield.supply.YieldSupplyStatus
import com.tangem.domain.transaction.error.GetFeeError
import com.tangem.domain.transaction.models.TransactionFeeExtended
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.math.BigInteger

internal class EstimateJointOperationFeeUseCaseTest {

    private val getAccountCurrencyStatusUseCase: GetAccountCurrencyStatusUseCase = mockk()
    private val gasBuilder: SafeTxGasBuilder = mockk()
    private val networkReader: JointNetworkReader = mockk()
    private val gasTokenResolver: JointGasTokenResolver = mockk()

    private val useCase = EstimateJointOperationFeeUseCase(
        getAccountCurrencyStatusUseCase = getAccountCurrencyStatusUseCase,
        gasBuilder = gasBuilder,
        networkReader = networkReader,
        gasTokenResolver = gasTokenResolver,
    )

    private val userWalletId = UserWalletId("0011223344556677")
    private val network = usdc.network
    private val call = SafeInnerCall(to = RECIPIENT, value = BigInteger.ONE, data = "0x")

    @BeforeEach
    fun resetMocks() {
        clearMocks(getAccountCurrencyStatusUseCase, gasBuilder, networkReader, gasTokenResolver)
    }

    @Nested
    inner class InCoin {

        @Test
        fun `GIVEN a call WHEN priced in the coin THEN the safe tx is mapped to a single fee`() = runTest {
            // Arrange
            val safeTx = createSafeTx()
            stubCoinSafeTx(safeTx)

            // Act
            val actual = useCase.inCoin(userWalletId, network, call, isGasSimulated = false)

            // Assert
            assertThat(actual).isEqualTo(JointOperationFeeConverter(network = network).convert(safeTx).right())
        }

        @Test
        fun `GIVEN a simulated call WHEN priced in the coin THEN the builder is asked to simulate it`() = runTest {
            // Arrange
            val safeTx = createSafeTx()
            coEvery {
                gasBuilder.build(userWalletId, network, call, SafeGasToken.Coin, isGasSimulated = true)
            } returns safeTx.right()

            // Act
            val actual = useCase.inCoin(userWalletId, network, call, isGasSimulated = true)

            // Assert
            assertThat(actual).isEqualTo(JointOperationFeeConverter(network = network).convert(safeTx).right())
        }

        @Test
        fun `GIVEN the build fails WHEN priced in the coin THEN the cause is wrapped into a data error`() = runTest {
            // Arrange
            val cause = IllegalStateException("node is down")
            coEvery { gasBuilder.build(userWalletId, network, call, SafeGasToken.Coin, any()) } returns cause.left()

            // Act
            val actual = useCase.inCoin(userWalletId, network, call, isGasSimulated = false)

            // Assert
            assertThat(actual).isEqualTo(GetFeeError.DataError(cause).left())
        }
    }

    @Nested
    inner class Invoke {

        @Test
        fun `GIVEN no fee token picked WHEN invoke THEN the coin pays it and is the native fee`() = runTest {
            // Arrange
            val safeTx = createSafeTx()
            stubCoinSafeTx(safeTx)

            // Act
            val actual = estimate(feeCurrencyStatus = null)

            // Assert
            val coinFee = JointOperationFeeConverter(network = network).convert(safeTx)
            val expected = TransactionFeeExtended(transactionFee = coinFee, feeTokenId = coin.id, nativeFee = coinFee)
            assertThat(actual).isEqualTo(expected.right())
        }

        @Test
        fun `GIVEN a smart gas token picked WHEN invoke THEN the refund is quoted in it`() = runTest {
            // Arrange
            val safeTx = createSafeTx()
            stubCoinSafeTx(safeTx)
            coEvery {
                gasTokenResolver.resolve(network, usdc.contractAddress, usdc.id.rawCurrencyId)
            } returns USDC_GAS_TOKEN.right()

            // Act
            val actual = estimate(feeCurrencyStatus = usdcStatus(balance = BigDecimal("100")))

            // Assert
            val fee = actual.getOrNull()!!
            assertThat(fee.feeTokenId).isEqualTo(usdc.id)
            assertThat(fee.nativeFee).isEqualTo(JointOperationFeeConverter(network = network).convert(safeTx))
            val tokenFee = fee.transactionFee.normal as Fee.Ethereum.TokenCurrency
            // 20 gwei × 2 000 USDC per coin = 40 base units per gas; (150 000 + 110 000) × 40 = 10.4 USDC
            assertThat(tokenFee.amount.value).isEqualTo(BigDecimal("10.400000"))
            assertThat(tokenFee.amount.currencySymbol).isEqualTo(usdc.symbol)
        }

        @Test
        fun `GIVEN token balance below the token fee WHEN invoke THEN not enough funds`() = runTest {
            // Arrange
            stubCoinSafeTx(createSafeTx())
            coEvery { gasTokenResolver.resolve(any(), any(), any()) } returns USDC_GAS_TOKEN.right()

            // Act
            val actual = estimate(feeCurrencyStatus = usdcStatus(balance = BigDecimal("10")))

            // Assert
            assertThat(actual).isEqualTo(GetFeeError.GaslessError.NotEnoughFunds.left())
        }

        @Test
        fun `GIVEN a token outside smart gas WHEN invoke THEN a gasless error`() = runTest {
            // Arrange
            stubCoinSafeTx(createSafeTx())
            coEvery { gasTokenResolver.resolve(any(), any(), any()) } returns null.right()

            // Act
            val actual = estimate(feeCurrencyStatus = usdcStatus(balance = BigDecimal("100")))

            // Assert
            assertThat(actual.leftOrNull()).isInstanceOf(GetFeeError.GaslessError.DataError::class.java)
        }

        @Test
        fun `GIVEN nothing picked and too little coin WHEN invoke THEN a smart gas token pays it`() = runTest {
            // Arrange
            val safeTx = createSafeTx()
            stubCoinSafeTx(safeTx)
            coEvery { gasTokenResolver.resolve(any(), any(), any()) } returns USDC_GAS_TOKEN.right()
            val account = stubJointAccount(usdcStatus(balance = BigDecimal("100")))

            // Act
            val actual = estimate(feeCurrencyStatus = null, coinBalance = BigDecimal.ZERO, account = account)

            // Assert
            val fee = actual.getOrNull()!!
            assertThat(fee.feeTokenId).isEqualTo(usdc.id)
            assertThat(fee.nativeFee).isEqualTo(JointOperationFeeConverter(network = network).convert(safeTx))
        }

        @Test
        fun `GIVEN nothing picked and no token covers the fee WHEN invoke THEN the coin stays`() = runTest {
            // Arrange
            stubCoinSafeTx(createSafeTx())
            coEvery { gasTokenResolver.resolve(any(), any(), any()) } returns USDC_GAS_TOKEN.right()
            val account = stubJointAccount(usdcStatus(balance = BigDecimal("10")))

            // Act
            val actual = estimate(feeCurrencyStatus = null, coinBalance = BigDecimal.ZERO, account = account)

            // Assert
            assertThat(actual.getOrNull()?.feeTokenId).isEqualTo(coin.id)
        }

        @Test
        fun `GIVEN several tokens WHEN invoke THEN the largest balance smart gas token that covers it pays`() =
            runTest {
                // Arrange
                val dai = createToken(id = "dai", contractAddress = "0x6b175474e89094c44da98b954eedeac495271d0f")
                val usdt = createToken(id = "tether", contractAddress = "0xdac17f958d2ee523a2c4ec7cd6994597ae4a7c55")
                stubCoinSafeTx(createSafeTx())
                coEvery { gasTokenResolver.resolve(any(), dai.contractAddress, any()) } returns null.right()
                coEvery { gasTokenResolver.resolve(any(), usdc.contractAddress, any()) } returns USDC_GAS_TOKEN.right()
                coEvery { gasTokenResolver.resolve(any(), usdt.contractAddress, any()) } returns
                    USDC_GAS_TOKEN.copy(address = usdt.contractAddress).right()
                val account = stubJointAccount(
                    status(currency = usdt, balance = BigDecimal("50")),
                    status(currency = dai, balance = BigDecimal("1000")),
                    usdcStatus(balance = BigDecimal("100")),
                )

                // Act
                val actual = estimate(feeCurrencyStatus = null, coinBalance = BigDecimal.ZERO, account = account)

                // Assert
                assertThat(actual.getOrNull()?.feeTokenId).isEqualTo(usdc.id)
            }

        @Test
        fun `GIVEN only another account holds enough of the token WHEN invoke THEN the coin stays`() = runTest {
            // Arrange
            stubCoinSafeTx(createSafeTx())
            coEvery { gasTokenResolver.resolve(any(), any(), any()) } returns USDC_GAS_TOKEN.right()
            val account = stubJointAccount(
                usdcStatus(balance = BigDecimal("10")),
                otherAccountStatuses = listOf(usdcStatus(balance = BigDecimal("10000"))),
            )

            // Act
            val actual = estimate(feeCurrencyStatus = null, coinBalance = BigDecimal.ZERO, account = account)

            // Assert
            assertThat(actual.getOrNull()?.feeTokenId).isEqualTo(coin.id)
        }

        @Test
        fun `GIVEN the coin picked and too little coin WHEN invoke THEN the coin stays`() = runTest {
            // Arrange
            stubCoinSafeTx(createSafeTx())

            // Act
            val actual = estimate(feeCurrencyStatus = coinStatus(BigDecimal.ZERO), coinBalance = BigDecimal.ZERO)

            // Assert
            assertThat(actual.getOrNull()?.feeTokenId).isEqualTo(coin.id)
            coVerify(exactly = 0) { getAccountCurrencyStatusUseCase.invokeSync(any(), any<List<CryptoCurrency>>()) }
        }

        @Test
        fun `GIVEN a fee token in Yield Mode WHEN invoke THEN the withdraw is part of the fee`() = runTest {
            // Arrange
            val coinSafeTx = createSafeTx()
            val tokenSafeTx = coinSafeTx.copy(
                safeTxGas = coinSafeTx.safeTxGas + BigInteger.valueOf(90_000),
                gasPrice = BigInteger.valueOf(120),
                gasToken = usdc.contractAddress,
            )
            stubCoinSafeTx(coinSafeTx)
            coEvery {
                gasTokenResolver.resolve(network, usdc.contractAddress, usdc.id.rawCurrencyId)
            } returns USDC_GAS_TOKEN.right()
            coEvery { networkReader.getYieldModuleAddress(userWalletId, network) } returns MODULE.right()
            coEvery {
                gasBuilder.buildWithFeeWithdraw(userWalletId, network, listOf(call), USDC_GAS_TOKEN, MODULE)
            } returns tokenSafeTx.right()

            // Act
            val actual = estimate(
                feeCurrencyStatus = usdcStatus(balance = BigDecimal("1000"), yieldSupply = ACTIVE_YIELD_SUPPLY),
            )

            // Assert
            val expectedFee = JointOperationFeeConverter(network = network, feeToken = usdc, gasToken = USDC_GAS_TOKEN)
                .convert(tokenSafeTx)
            assertThat(actual.getOrNull()?.transactionFee).isEqualTo(expectedFee)
        }

        private suspend fun estimate(
            feeCurrencyStatus: CryptoCurrencyStatus?,
            coinBalance: BigDecimal = BigDecimal("1000"),
            account: Account.Joint = stubJointAccount(),
        ) = useCase(
            userWalletId = userWalletId,
            account = account,
            network = network,
            call = call,
            isGasSimulated = false,
            feeCoinStatus = coinStatus(coinBalance),
            pickedFeeCurrencyStatus = feeCurrencyStatus,
        )
    }

    private fun stubCoinSafeTx(safeTx: SafeTx) {
        coEvery {
            gasBuilder.build(userWalletId, network, call, SafeGasToken.Coin, isGasSimulated = false)
        } returns safeTx.right()
    }

    /** A joint account holding the coin and the tokens of [tokenStatuses], whose statuses the lookup returns */
    private fun stubJointAccount(
        vararg tokenStatuses: CryptoCurrencyStatus,
        otherAccountStatuses: List<CryptoCurrencyStatus> = emptyList(),
    ): Account.Joint {
        val jointAccountId: AccountId = mockk()
        val account: Account.Joint = mockk {
            every { accountId } returns jointAccountId
            every { cryptoCurrencies } returns listOf(coin) + tokenStatuses.map { it.currency }
        }
        val otherAccount: Account.CryptoPortfolio = mockk { every { accountId } returns mockk() }
        coEvery { getAccountCurrencyStatusUseCase.invokeSync(userWalletId, any<List<CryptoCurrency>>()) } returns
            mapOf(otherAccount to otherAccountStatuses, account to tokenStatuses.toList()).some()
        return account
    }

    private fun coinStatus(balance: BigDecimal): CryptoCurrencyStatus = status(currency = coin, balance = balance)

    private fun usdcStatus(balance: BigDecimal, yieldSupply: YieldSupplyStatus? = null): CryptoCurrencyStatus =
        status(currency = usdc, balance = balance, yieldSupply = yieldSupply)

    private fun status(
        currency: CryptoCurrency,
        balance: BigDecimal,
        yieldSupply: YieldSupplyStatus? = null,
    ): CryptoCurrencyStatus = mockk {
        every { this@mockk.currency } returns currency
        every { value } returns mockk<CryptoCurrencyStatus.Loaded> {
            every { amount } returns balance
            every { contributions } returns listOfNotNull(
                yieldSupply?.let { YieldSupplyContribution(status = it, source = StatusSource.ACTUAL) },
            )
        }
    }

    private companion object {
        const val RECIPIENT = "0x1111111111111111111111111111111111111111"
        const val MODULE = "0x00000000000000000000000000000000000000aa"

        val coin: CryptoCurrency.Coin = MockCryptoCurrencyFactory().ethereum
        val usdc: CryptoCurrency.Token = createToken(
            id = "usd-coin",
            contractAddress = "0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48",
            symbol = "USDC",
        )

        val ACTIVE_YIELD_SUPPLY = YieldSupplyStatus(
            isActive = true,
            isInitialized = true,
            isAllowedToSpend = true,
            effectiveProtocolBalance = null,
        )
        val USDC_GAS_TOKEN = SafeGasToken.Token(
            address = usdc.contractAddress,
            decimals = usdc.decimals,
            coinDecimals = 18,
            nativeToTokenRate = BigDecimal("2000"),
        )

        fun createToken(
            id: String,
            contractAddress: String,
            symbol: String = id.uppercase(),
        ): CryptoCurrency.Token = MockCryptoCurrencyFactory().createToken(
            blockchain = Blockchain.Ethereum,
            id = id,
            contractAddress = contractAddress,
            symbol = symbol,
            decimals = 6,
        )

        fun createSafeTx(): SafeTx = SafeTx(
            to = RECIPIENT,
            value = BigInteger.ONE,
            data = "0x",
            operation = SafeTx.OPERATION_CALL,
            safeTxGas = BigInteger.valueOf(150_000),
            baseGas = BigInteger.valueOf(110_000),
            gasPrice = BigInteger.valueOf(20_000_000_000),
            gasToken = "0x0000000000000000000000000000000000000000",
            refundReceiver = "0x2222222222222222222222222222222222222222",
            nonce = BigInteger.ZERO,
        )
    }
}