package com.tangem.features.send.send.joint

import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.transaction.models.TransactionFeeExtended
import com.tangem.blockchain.common.transaction.Fee
import arrow.core.left
import arrow.core.right
import arrow.core.some
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.blockchain.common.Blockchain
import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.google.common.truth.Truth.assertThat
import com.tangem.common.ui.amountScreen.models.AmountState
import com.tangem.features.send.api.subcomponents.destination.entity.DestinationUM
import com.tangem.domain.account.status.usecase.GetAccountCurrencyStatusUseCase
import com.tangem.domain.jointaccount.blockaid.JointOperationBlockaidGate
import com.tangem.domain.jointaccount.gas.JointGasTokenResolver
import com.tangem.domain.jointaccount.model.PreparedJointOperation
import com.tangem.domain.jointaccount.gas.SafeTxGasBuilder
import com.tangem.domain.jointaccount.model.SafeGasToken
import com.tangem.domain.jointaccount.model.JointAccount
import com.tangem.domain.jointaccount.network.JointNetworkReader
import com.tangem.domain.jointaccount.model.JointOperationCreateError
import com.tangem.domain.jointaccount.model.JointTransferIntent
import com.tangem.domain.jointaccount.model.SafeInnerCall
import com.tangem.domain.jointaccount.safe.JointTransferPayloadCodec
import com.tangem.domain.jointaccount.safe.JointYieldIntentFactory
import com.tangem.domain.jointaccount.safe.JointYieldPayloadCodec
import com.tangem.domain.jointaccount.model.JointYieldIntent
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.yield.supply.YieldSupplyContribution
import com.tangem.domain.models.yield.supply.YieldSupplyStatus
import com.tangem.domain.jointaccount.supplier.SingleJointAccountListSupplier
import com.tangem.domain.jointaccount.usecase.CreateJointOperationUseCase
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.account.AccountId
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.transaction.error.GetFeeError
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.math.BigInteger

internal class JointSendDelegateTest {

    private val jointAccountListSupplier: SingleJointAccountListSupplier = mockk()
    private val getAccountCurrencyStatusUseCase: GetAccountCurrencyStatusUseCase = mockk()
    private val gasBuilder: SafeTxGasBuilder = mockk()
    private val createJointOperationUseCase: CreateJointOperationUseCase = mockk()
    private val networkReader: JointNetworkReader = mockk()
    private val gasTokenResolver: JointGasTokenResolver = mockk()

    private val payloadCodec: JointTransferPayloadCodec = mockk {
        every { encode(any()) } returns SafeInnerCall(to = FIXTURE_RECIPIENT, value = BigInteger.ONE, data = "0x")
    }

    private val yieldIntentFactory: JointYieldIntentFactory = mockk()
    private val yieldCodec: JointYieldPayloadCodec = mockk()

    private val delegate = JointSendDelegate(
        jointAccountListSupplier = jointAccountListSupplier,
        getAccountCurrencyStatusUseCase = getAccountCurrencyStatusUseCase,
        gasBuilder = gasBuilder,
        createJointOperationUseCase = createJointOperationUseCase,
        payloadCodec = payloadCodec,
        networkReader = networkReader,
        gasTokenResolver = gasTokenResolver,
        yieldIntentFactory = yieldIntentFactory,
        yieldCodec = yieldCodec,
    )

    private val userWalletId = UserWalletId("0011223344556677")

    @BeforeEach
    fun resetMocks() {
        clearMocks(
            jointAccountListSupplier,
            getAccountCurrencyStatusUseCase,
            gasBuilder,
            createJointOperationUseCase,
            gasTokenResolver,
            yieldIntentFactory,
            yieldCodec,
        )
    }

    @Test
    fun `GIVEN a complete form WHEN the operation is created THEN the intent goes to the use case`() = runTest {
        // Arrange
        val account = jointAccount()
        val expectedIntent = JointTransferIntent.Native(
            recipient = FIXTURE_RECIPIENT,
            amountWei = BigInteger("1000000000000000000"),
        )
        val prepared = prepared(verdict = JointOperationBlockaidGate.Verdict.Safe)
        coEvery {
            createJointOperationUseCase.prepare(account, fixtureCoin.network, expectedIntent, SafeGasToken.Coin)
        } returns prepared.right()

        // Act
        val actual = delegate.prepareOperation(
            account = account,
            currencyStatus = coinStatus(BigDecimal.TEN),
            amount = BigDecimal.ONE,
            destinationUM = createDestinationContent(),
            feeTokenStatus = null,
        )

        // Assert
        assertThat(actual).isEqualTo(prepared.right())
        coVerify(exactly = 1) {
            createJointOperationUseCase.prepare(account, fixtureCoin.network, expectedIntent, SafeGasToken.Coin)
        }
        coVerify(exactly = 0) { createJointOperationUseCase.submit(any()) }
    }

    @Test
    fun `GIVEN a prepared operation WHEN it is submitted THEN the use case submits exactly it`() = runTest {
        // Arrange
        val prepared = prepared(verdict = JointOperationBlockaidGate.Verdict.Warning)
        coEvery { createJointOperationUseCase.submit(prepared) } returns JointOperationCreateError.Malicious.left()

        // Act
        val actual = delegate.submitOperation(prepared = prepared)

        // Assert
        assertThat(actual).isEqualTo(JointOperationCreateError.Malicious.left())
        coVerify(exactly = 1) { createJointOperationUseCase.submit(prepared) }
    }

    @Test
    fun `GIVEN an incomplete form WHEN the operation is created THEN the payload is rejected without a use case call`() =
        runTest {
            // Act
            val actual = delegate.prepareOperation(
                account = jointAccount(),
                currencyStatus = coinStatus(BigDecimal.TEN),
                amount = BigDecimal.ONE,
                destinationUM = DestinationUM.Empty(),
                feeTokenStatus = null,
            )

            // Assert
            assertThat(actual).isEqualTo(JointOperationCreateError.InvalidPayload.left())
            coVerify(exactly = 0) { createJointOperationUseCase.prepare(any(), any(), any(), any()) }
        }

    @Test
    fun `GIVEN a complete form WHEN the fee is loaded THEN the safe tx is mapped to a single fee`() = runTest {
        // Arrange
        val safeTx = createSafeTx()
        coEvery { gasBuilder.build(userWalletId, fixtureCoin.network, any(), SafeGasToken.Coin) } returns safeTx.right()

        // Act
        val actual = delegate.loadFee(
            userWalletId = userWalletId,
            currencyStatus = coinStatus(BigDecimal.TEN),
            amountUM = createAmountData(crypto = BigDecimal.ONE),
            destinationUM = createDestinationContent(),
        )

        // Assert
        assertThat(actual).isEqualTo(JointSendFeeConverter(network = fixtureCoin.network).convert(safeTx).right())
    }

    @Test
    fun `GIVEN an incomplete form WHEN the fee is loaded THEN a data error is returned without a build`() = runTest {
        // Act
        val actual = delegate.loadFee(
            userWalletId = userWalletId,
            currencyStatus = coinStatus(BigDecimal.TEN),
            amountUM = AmountState.Empty,
            destinationUM = createDestinationContent(),
        )

        // Assert
        assertThat(actual.leftOrNull()).isInstanceOf(GetFeeError.DataError::class.java)
    }

    @Test
    fun `GIVEN the build fails WHEN the fee is loaded THEN the cause is wrapped into a data error`() = runTest {
        // Arrange
        val cause = IllegalStateException("node is down")
        coEvery { gasBuilder.build(userWalletId, fixtureCoin.network, any(), SafeGasToken.Coin) } returns cause.left()

        // Act
        val actual = delegate.loadFee(
            userWalletId = userWalletId,
            currencyStatus = coinStatus(BigDecimal.TEN),
            amountUM = createAmountData(crypto = BigDecimal.ONE),
            destinationUM = createDestinationContent(),
        )

        // Assert
        assertThat(actual).isEqualTo(GetFeeError.DataError(cause).left())
    }

    @Test
    fun `GIVEN no fee token picked WHEN the extended fee is loaded THEN the coin pays it and is the native fee`() =
        runTest {
            // Arrange
            val safeTx = createSafeTx()
            coEvery { gasBuilder.build(userWalletId, fixtureUsdc.network, any(), SafeGasToken.Coin) } returns
                safeTx.right()

            // Act
            val actual = loadFeeExtended(feeCurrencyStatus = null)

            // Assert
            val coinFee = JointSendFeeConverter(network = fixtureUsdc.network).convert(safeTx)
            val expected = TransactionFeeExtended(
                transactionFee = coinFee,
                feeTokenId = fixtureCoin.id,
                nativeFee = coinFee,
            )
            assertThat(actual).isEqualTo(expected.right())
        }

    @Test
    fun `GIVEN a smart gas token picked WHEN the extended fee is loaded THEN the refund is quoted in it`() = runTest {
        // Arrange
        val safeTx = createSafeTx(gasPrice = BigInteger.valueOf(20_000_000_000))
        coEvery { gasBuilder.build(userWalletId, fixtureUsdc.network, any(), SafeGasToken.Coin) } returns safeTx.right()
        coEvery {
            gasTokenResolver.resolve(fixtureUsdc.network, fixtureUsdc.contractAddress, fixtureUsdc.id.rawCurrencyId)
        } returns USDC_GAS_TOKEN.right()

        // Act
        val actual = loadFeeExtended(feeCurrencyStatus = usdcStatus(balance = BigDecimal("100")))

        // Assert
        val fee = actual.getOrNull()!!
        assertThat(fee.feeTokenId).isEqualTo(fixtureUsdc.id)
        assertThat(fee.nativeFee).isEqualTo(JointSendFeeConverter(network = fixtureUsdc.network).convert(safeTx))
        val tokenFee = fee.transactionFee.normal as Fee.Ethereum.TokenCurrency
        // 20 gwei × 2 000 USDC per coin = 40 base units per gas; (150 000 + 110 000) × 40 = 10.4 USDC
        assertThat(tokenFee.amount.value).isEqualTo(BigDecimal("10.400000"))
        assertThat(tokenFee.amount.currencySymbol).isEqualTo(fixtureUsdc.symbol)
    }

    @Test
    fun `GIVEN token balance below the token fee WHEN the extended fee is loaded THEN not enough funds`() = runTest {
        // Arrange
        coEvery { gasBuilder.build(userWalletId, fixtureUsdc.network, any(), SafeGasToken.Coin) } returns
            createSafeTx(gasPrice = BigInteger.valueOf(20_000_000_000)).right()
        coEvery { gasTokenResolver.resolve(any(), any(), any()) } returns USDC_GAS_TOKEN.right()

        // Act
        val actual = loadFeeExtended(feeCurrencyStatus = usdcStatus(balance = BigDecimal("10")))

        // Assert
        assertThat(actual).isEqualTo(GetFeeError.GaslessError.NotEnoughFunds.left())
    }

    @Test
    fun `GIVEN a token outside smart gas WHEN the extended fee is loaded THEN a gasless error`() = runTest {
        // Arrange
        coEvery { gasBuilder.build(userWalletId, fixtureUsdc.network, any(), SafeGasToken.Coin) } returns
            createSafeTx().right()
        coEvery { gasTokenResolver.resolve(any(), any(), any()) } returns null.right()

        // Act
        val actual = loadFeeExtended(feeCurrencyStatus = usdcStatus(balance = BigDecimal("100")))

        // Assert
        assertThat(actual.leftOrNull()).isInstanceOf(GetFeeError.GaslessError.DataError::class.java)
    }

    @Test
    fun `GIVEN nothing picked and too little coin WHEN the extended fee is loaded THEN a smart gas token pays it`() =
        runTest {
            // Arrange
            val safeTx = createSafeTx(gasPrice = BigInteger.valueOf(20_000_000_000))
            coEvery { gasBuilder.build(userWalletId, fixtureUsdc.network, any(), SafeGasToken.Coin) } returns
                safeTx.right()
            coEvery { gasTokenResolver.resolve(any(), any(), any()) } returns USDC_GAS_TOKEN.right()
            val account = stubJointAccount(usdcStatus(balance = BigDecimal("100")))

            // Act
            val actual = loadFeeExtended(feeCurrencyStatus = null, coinBalance = BigDecimal.ZERO, account = account)

            // Assert
            val fee = actual.getOrNull()!!
            assertThat(fee.feeTokenId).isEqualTo(fixtureUsdc.id)
            assertThat(fee.nativeFee).isEqualTo(JointSendFeeConverter(network = fixtureUsdc.network).convert(safeTx))
        }

    @Test
    fun `GIVEN nothing picked and no token covers the fee WHEN the extended fee is loaded THEN the coin stays`() =
        runTest {
            // Arrange
            val safeTx = createSafeTx(gasPrice = BigInteger.valueOf(20_000_000_000))
            coEvery { gasBuilder.build(userWalletId, fixtureUsdc.network, any(), SafeGasToken.Coin) } returns
                safeTx.right()
            coEvery { gasTokenResolver.resolve(any(), any(), any()) } returns USDC_GAS_TOKEN.right()
            val account = stubJointAccount(usdcStatus(balance = BigDecimal("10")))

            // Act
            val actual = loadFeeExtended(feeCurrencyStatus = null, coinBalance = BigDecimal.ZERO, account = account)

            // Assert
            assertThat(actual.getOrNull()?.feeTokenId).isEqualTo(fixtureCoin.id)
        }

    @Test
    fun `GIVEN several tokens WHEN the extended fee is loaded THEN the largest balance smart gas token that covers it pays`() =
        runTest {
            // Arrange
            val dai = createTestToken(id = "dai", contractAddress = "0x6b175474e89094c44da98b954eedeac495271d0f")
            val usdt = createTestToken(id = "tether", contractAddress = "0xdac17f958d2ee523a2c4ec7cd6994597ae4a7c55")
            coEvery { gasBuilder.build(userWalletId, fixtureUsdc.network, any(), SafeGasToken.Coin) } returns
                createSafeTx(gasPrice = BigInteger.valueOf(20_000_000_000)).right()
            coEvery { gasTokenResolver.resolve(any(), dai.contractAddress, any()) } returns null.right()
            coEvery { gasTokenResolver.resolve(any(), fixtureUsdc.contractAddress, any()) } returns
                USDC_GAS_TOKEN.right()
            coEvery { gasTokenResolver.resolve(any(), usdt.contractAddress, any()) } returns
                USDC_GAS_TOKEN.copy(address = usdt.contractAddress).right()
            val account = stubJointAccount(
                tokenStatus(token = usdt, balance = BigDecimal("50")),
                tokenStatus(token = dai, balance = BigDecimal("1000")),
                usdcStatus(balance = BigDecimal("100")),
            )

            // Act
            val actual = loadFeeExtended(feeCurrencyStatus = null, coinBalance = BigDecimal.ZERO, account = account)

            // Assert
            assertThat(actual.getOrNull()?.feeTokenId).isEqualTo(fixtureUsdc.id)
        }

    @Test
    fun `GIVEN only another account holds enough of the token WHEN the extended fee is loaded THEN the coin stays`() =
        runTest {
            // Arrange
            coEvery { gasBuilder.build(userWalletId, fixtureUsdc.network, any(), SafeGasToken.Coin) } returns
                createSafeTx(gasPrice = BigInteger.valueOf(20_000_000_000)).right()
            coEvery { gasTokenResolver.resolve(any(), any(), any()) } returns USDC_GAS_TOKEN.right()
            val account = stubJointAccount(
                usdcStatus(balance = BigDecimal("10")),
                otherAccountStatuses = listOf(usdcStatus(balance = BigDecimal("10000"))),
            )

            // Act
            val actual = loadFeeExtended(feeCurrencyStatus = null, coinBalance = BigDecimal.ZERO, account = account)

            // Assert
            assertThat(actual.getOrNull()?.feeTokenId).isEqualTo(fixtureCoin.id)
        }

    @Test
    fun `GIVEN the coin picked and too little coin WHEN the extended fee is loaded THEN the coin stays`() = runTest {
        // Arrange
        coEvery { gasBuilder.build(userWalletId, fixtureUsdc.network, any(), SafeGasToken.Coin) } returns
            createSafeTx().right()

        // Act
        val actual = loadFeeExtended(feeCurrencyStatus = coinStatus(BigDecimal.ZERO), coinBalance = BigDecimal.ZERO)

        // Assert
        assertThat(actual.getOrNull()?.feeTokenId).isEqualTo(fixtureCoin.id)
        coVerify(exactly = 0) { getAccountCurrencyStatusUseCase.invokeSync(any(), any<List<CryptoCurrency>>()) }
    }

    private suspend fun loadFeeExtended(
        feeCurrencyStatus: CryptoCurrencyStatus?,
        coinBalance: BigDecimal = BigDecimal("1000"),
        account: Account.Joint = stubJointAccount(),
    ) = delegate.loadFeeExtended(
        userWalletId = userWalletId,
        account = account,
        currencyStatus = usdcStatus(BigDecimal.TEN),
        feeCoinStatus = coinStatus(coinBalance),
        feeCurrencyStatus = feeCurrencyStatus,
        amountUM = createAmountData(crypto = BigDecimal.ONE),
        destinationUM = createDestinationContent(),
    )

    /** A joint account holding the coin and the tokens of [tokenStatuses], whose statuses the lookup returns */
    private fun stubJointAccount(
        vararg tokenStatuses: CryptoCurrencyStatus,
        otherAccountStatuses: List<CryptoCurrencyStatus> = emptyList(),
    ): Account.Joint {
        val tokens = tokenStatuses.map { it.currency }
        val jointAccountId: AccountId = mockk()
        val account: Account.Joint = mockk {
            every { accountId } returns jointAccountId
            every { cryptoCurrencies } returns listOf(fixtureCoin) + tokens
        }
        val otherAccount: Account.CryptoPortfolio = mockk { every { accountId } returns mockk() }
        coEvery { getAccountCurrencyStatusUseCase.invokeSync(userWalletId, any<List<CryptoCurrency>>()) } returns
            mapOf(otherAccount to otherAccountStatuses, account to tokenStatuses.toList()).some()
        return account
    }

    private fun createTestToken(id: String, contractAddress: String): CryptoCurrency.Token =
        MockCryptoCurrencyFactory().createToken(
            blockchain = Blockchain.Ethereum,
            id = id,
            contractAddress = contractAddress,
            symbol = id.uppercase(),
            decimals = 6,
        )

    private fun tokenStatus(
        token: CryptoCurrency.Token,
        balance: BigDecimal,
        yieldSupply: YieldSupplyStatus? = null,
    ): CryptoCurrencyStatus = status(currency = token, balance = balance, yieldSupply = yieldSupply)

    private fun coinStatus(balance: BigDecimal): CryptoCurrencyStatus = status(currency = fixtureCoin, balance = balance)

    private fun usdcStatus(balance: BigDecimal, yieldSupply: YieldSupplyStatus? = null): CryptoCurrencyStatus =
        status(currency = fixtureUsdc, balance = balance, yieldSupply = yieldSupply)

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

    @Test
    fun `GIVEN a smart gas token picked WHEN the operation is created THEN the use case gets it`() = runTest {
        // Arrange
        val account = jointAccount()
        val gasToken = USDC_GAS_TOKEN
        coEvery {
            gasTokenResolver.resolve(fixtureUsdc.network, fixtureUsdc.contractAddress, fixtureUsdc.id.rawCurrencyId)
        } returns gasToken.right()
        val prepared = prepared(verdict = JointOperationBlockaidGate.Verdict.Safe)
        coEvery { createJointOperationUseCase.prepare(account, fixtureUsdc.network, any(), gasToken) } returns
            prepared.right()

        // Act
        val actual = delegate.prepareOperation(
            account = account,
            currencyStatus = usdcStatus(BigDecimal.TEN),
            amount = BigDecimal.ONE,
            destinationUM = createDestinationContent(),
            feeTokenStatus = usdcStatus(BigDecimal.TEN),
        )

        // Assert
        assertThat(actual).isEqualTo(prepared.right())
        coVerify(exactly = 1) { createJointOperationUseCase.prepare(account, fixtureUsdc.network, any(), gasToken) }
    }

    @Test
    fun `GIVEN the store holds the account WHEN it is looked up THEN the match ignores the id case`() = runTest {
        // Arrange
        val account: Account.Joint = mockk()
        val accountId: AccountId = mockk()
        every { account.accountId } returns accountId
        every { accountId.value } returns "ABCDEF"
        val stored: JointAccount = mockk()
        every { stored.cryptoAccountId } returns "abcdef"
        every { jointAccountListSupplier(userWalletId) } returns flowOf(listOf(stored))

        // Act
        val actual = delegate.findJointAccount(userWalletId = userWalletId, account = account)

        // Assert
        assertThat(actual).isSameInstanceAs(stored)
    }

    @Test
    fun `GIVEN a token in Yield Mode WHEN the operation is created THEN it is sent through the module`() = runTest {
        // Arrange
        val account = jointAccount()
        val intent = stubYieldSend()
        val prepared = prepared(verdict = JointOperationBlockaidGate.Verdict.Safe)
        coEvery {
            createJointOperationUseCase.prepareYield(account, fixtureUsdc.network, intent, SafeGasToken.Coin)
        } returns prepared.right()

        // Act
        val actual = delegate.prepareOperation(
            account = account,
            currencyStatus = usdcStatus(balance = BigDecimal.TEN, yieldSupply = ACTIVE_YIELD_SUPPLY),
            amount = BigDecimal.ONE,
            destinationUM = createDestinationContent(),
            feeTokenStatus = null,
        )

        // Assert
        assertThat(actual).isEqualTo(prepared.right())
        coVerify(exactly = 1) {
            createJointOperationUseCase.prepareYield(account, fixtureUsdc.network, intent, SafeGasToken.Coin)
        }
        coVerify(exactly = 0) { createJointOperationUseCase.prepare(any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN the module address is not read WHEN the operation is created THEN the error is returned`() = runTest {
        // Arrange
        val error = JointOperationCreateError.Failed(cause = IllegalStateException())
        coEvery { yieldIntentFactory.send(any(), any(), any(), any()) } returns error.left()

        // Act
        val actual = delegate.prepareOperation(
            account = jointAccount(),
            currencyStatus = usdcStatus(balance = BigDecimal.TEN, yieldSupply = ACTIVE_YIELD_SUPPLY),
            amount = BigDecimal.ONE,
            destinationUM = createDestinationContent(),
            feeTokenStatus = null,
        )

        // Assert
        assertThat(actual).isEqualTo(error.left())
        coVerify(exactly = 0) { createJointOperationUseCase.prepareYield(any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN a token in Yield Mode WHEN the fee is loaded THEN the module call is estimated`() = runTest {
        // Arrange
        val intent = stubYieldSend()
        val moduleCall = SafeInnerCall(to = FIXTURE_MODULE, value = BigInteger.ZERO, data = "0x01")
        every { yieldCodec.encode(intent) } returns listOf(moduleCall)
        val safeTx = createSafeTx()
        coEvery { gasBuilder.build(userWalletId, fixtureUsdc.network, moduleCall, SafeGasToken.Coin, isGasSimulated = true) } returns
            safeTx.right()

        // Act
        val actual = delegate.loadFee(
            userWalletId = userWalletId,
            currencyStatus = usdcStatus(balance = BigDecimal.TEN, yieldSupply = ACTIVE_YIELD_SUPPLY),
            amountUM = createAmountData(crypto = BigDecimal.ONE),
            destinationUM = createDestinationContent(),
        )

        // Assert
        assertThat(actual).isEqualTo(JointSendFeeConverter(network = fixtureUsdc.network).convert(safeTx).right())
        coVerify(exactly = 1) { gasBuilder.build(userWalletId, fixtureUsdc.network, moduleCall, SafeGasToken.Coin, isGasSimulated = true) }
    }

    @Test
    fun `GIVEN the module address is not read WHEN the fee is loaded THEN a data error without a build`() = runTest {
        // Arrange
        coEvery { yieldIntentFactory.send(any(), any(), any(), any()) } returns
            JointOperationCreateError.Failed(cause = IllegalStateException()).left()

        // Act
        val actual = delegate.loadFee(
            userWalletId = userWalletId,
            currencyStatus = usdcStatus(balance = BigDecimal.TEN, yieldSupply = ACTIVE_YIELD_SUPPLY),
            amountUM = createAmountData(crypto = BigDecimal.ONE),
            destinationUM = createDestinationContent(),
        )

        // Assert
        assertThat(actual.leftOrNull()).isInstanceOf(GetFeeError.DataError::class.java)
        coVerify(exactly = 0) { gasBuilder.build(any(), any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN a fee token in Yield Mode WHEN the operation is created THEN the fee is withdrawn from its module`() =
        runTest {
            // Arrange
            val account = jointAccount()
            val gasToken = USDC_GAS_TOKEN
            coEvery {
                gasTokenResolver.resolve(fixtureCoin.network, fixtureUsdc.contractAddress, fixtureUsdc.id.rawCurrencyId)
            } returns gasToken.right()
            coEvery { networkReader.getYieldModuleAddress(userWalletId, fixtureCoin.network) } returns
                FIXTURE_MODULE.right()
            val prepared = prepared(verdict = JointOperationBlockaidGate.Verdict.Safe)
            coEvery {
                createJointOperationUseCase.prepare(account, fixtureCoin.network, any(), gasToken, FIXTURE_MODULE)
            } returns prepared.right()

            // Act
            val actual = delegate.prepareOperation(
                account = account,
                currencyStatus = coinStatus(BigDecimal.TEN),
                amount = BigDecimal.ONE,
                destinationUM = createDestinationContent(),
                feeTokenStatus = usdcStatus(balance = BigDecimal.TEN, yieldSupply = ACTIVE_YIELD_SUPPLY),
            )

            // Assert
            assertThat(actual).isEqualTo(prepared.right())
            coVerify(exactly = 1) {
                createJointOperationUseCase.prepare(account, fixtureCoin.network, any(), gasToken, FIXTURE_MODULE)
            }
        }

    @Test
    fun `GIVEN a fee token in Yield Mode WHEN the extended fee is loaded THEN the withdraw is part of the fee`() =
        runTest {
            // Arrange
            val coinSafeTx = createSafeTx()
            val tokenSafeTx = coinSafeTx.copy(
                safeTxGas = coinSafeTx.safeTxGas + BigInteger.valueOf(90_000),
                gasPrice = BigInteger.valueOf(120),
                gasToken = fixtureUsdc.contractAddress,
            )
            coEvery { gasBuilder.build(userWalletId, fixtureUsdc.network, any(), SafeGasToken.Coin) } returns
                coinSafeTx.right()
            coEvery {
                gasTokenResolver.resolve(fixtureUsdc.network, fixtureUsdc.contractAddress, fixtureUsdc.id.rawCurrencyId)
            } returns USDC_GAS_TOKEN.right()
            coEvery { networkReader.getYieldModuleAddress(userWalletId, fixtureUsdc.network) } returns
                FIXTURE_MODULE.right()
            coEvery {
                gasBuilder.buildWithFeeWithdraw(userWalletId, fixtureUsdc.network, any(), USDC_GAS_TOKEN, FIXTURE_MODULE)
            } returns tokenSafeTx.right()

            // Act
            val actual = loadFeeExtended(
                feeCurrencyStatus = usdcStatus(balance = BigDecimal("1000"), yieldSupply = ACTIVE_YIELD_SUPPLY),
            )

            // Assert
            val expectedFee = JointSendFeeConverter(
                network = fixtureUsdc.network,
                feeToken = fixtureUsdc,
                gasToken = USDC_GAS_TOKEN,
            ).convert(tokenSafeTx)
            assertThat(actual.getOrNull()?.transactionFee).isEqualTo(expectedFee)
        }

    private fun stubYieldSend(): JointYieldIntent.Send {
        val intent = JointYieldIntent.Send(
            tokenContract = fixtureUsdc.contractAddress,
            moduleAddress = FIXTURE_MODULE,
            recipient = FIXTURE_RECIPIENT,
            amountWei = BigInteger("1000000"),
        )
        coEvery {
            yieldIntentFactory.send(userWalletId, fixtureUsdc, FIXTURE_RECIPIENT, BigInteger("1000000"))
        } returns intent.right()
        return intent
    }

    private fun jointAccount(): Account.Joint = mockk {
        every { accountId } returns mockk { every { userWalletId } returns this@JointSendDelegateTest.userWalletId }
    }

    private fun prepared(verdict: JointOperationBlockaidGate.Verdict): PreparedJointOperation.Creation = mockk {
        every { this@mockk.verdict } returns verdict
    }

    private companion object {
        const val FIXTURE_MODULE = "0x00000000000000000000000000000000000000aa"
        val ACTIVE_YIELD_SUPPLY = YieldSupplyStatus(
            isActive = true,
            isInitialized = true,
            isAllowedToSpend = true,
            effectiveProtocolBalance = null,
        )
        val USDC_GAS_TOKEN = SafeGasToken.Token(
            address = fixtureUsdc.contractAddress,
            decimals = fixtureUsdc.decimals,
            coinDecimals = 18,
            nativeToTokenRate = BigDecimal("2000"),
        )
    }

}