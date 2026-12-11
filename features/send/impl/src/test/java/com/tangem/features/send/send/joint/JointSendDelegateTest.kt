package com.tangem.features.send.send.joint

import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.transaction.models.TransactionFeeExtended
import com.tangem.blockchain.common.transaction.TransactionFee
import arrow.core.left
import arrow.core.right
import com.tangem.domain.models.currency.CryptoCurrency
import com.google.common.truth.Truth.assertThat
import com.tangem.common.ui.amountScreen.models.AmountState
import com.tangem.features.send.api.subcomponents.destination.entity.DestinationUM
import com.tangem.domain.account.status.usecase.GetAccountCurrencyStatusUseCase
import com.tangem.domain.jointaccount.blockaid.JointOperationBlockaidGate
import com.tangem.domain.jointaccount.gas.JointGasTokenResolver
import com.tangem.domain.jointaccount.model.PreparedJointOperation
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
import com.tangem.domain.transaction.usecase.joint.EstimateJointOperationFeeUseCase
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
    private val estimateJointOperationFeeUseCase: EstimateJointOperationFeeUseCase = mockk()
    private val createJointOperationUseCase: CreateJointOperationUseCase = mockk()
    private val networkReader: JointNetworkReader = mockk()
    private val gasTokenResolver: JointGasTokenResolver = mockk()

    private val payloadCodec: JointTransferPayloadCodec = mockk {
        every { encode(any()) } returns TRANSFER_CALL
    }

    private val yieldIntentFactory: JointYieldIntentFactory = mockk()
    private val yieldCodec: JointYieldPayloadCodec = mockk()

    private val delegate = JointSendDelegate(
        jointAccountListSupplier = jointAccountListSupplier,
        getAccountCurrencyStatusUseCase = getAccountCurrencyStatusUseCase,
        estimateJointOperationFeeUseCase = estimateJointOperationFeeUseCase,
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
            estimateJointOperationFeeUseCase,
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
    fun `GIVEN a complete form WHEN the fee is loaded THEN the call of the form is priced in the coin`() = runTest {
        // Arrange
        val fee: TransactionFee = mockk()
        coEvery {
            estimateJointOperationFeeUseCase.inCoin(userWalletId, fixtureCoin.network, listOf(TRANSFER_CALL), false)
        } returns fee.right()

        // Act
        val actual = delegate.loadFee(
            userWalletId = userWalletId,
            currencyStatus = coinStatus(BigDecimal.TEN),
            amountUM = createAmountData(crypto = BigDecimal.ONE),
            destinationUM = createDestinationContent(),
        )

        // Assert
        assertThat(actual).isEqualTo(fee.right())
    }

    @Test
    fun `GIVEN an incomplete form WHEN the fee is loaded THEN a data error is returned without an estimate`() =
        runTest {
            // Act
            val actual = delegate.loadFee(
                userWalletId = userWalletId,
                currencyStatus = coinStatus(BigDecimal.TEN),
                amountUM = AmountState.Empty,
                destinationUM = createDestinationContent(),
            )

            // Assert
            assertThat(actual.leftOrNull()).isInstanceOf(GetFeeError.DataError::class.java)
            coVerify(exactly = 0) { estimateJointOperationFeeUseCase.inCoin(any(), any(), any(), any()) }
        }

    @Test
    fun `GIVEN a fee currency picked WHEN the extended fee is loaded THEN the estimate gets the call and the pick`() =
        runTest {
            // Arrange
            val account = jointAccount()
            val feeCoinStatus = coinStatus(BigDecimal.TEN)
            val feeCurrencyStatus = usdcStatus(balance = BigDecimal("100"))
            val fee: TransactionFeeExtended = mockk()
            coEvery {
                estimateJointOperationFeeUseCase(
                    userWalletId = userWalletId,
                    account = account,
                    network = fixtureUsdc.network,
                    calls = listOf(TRANSFER_CALL),
                    isGasSimulated = false,
                    feeCoinStatus = feeCoinStatus,
                    pickedFeeCurrencyStatus = feeCurrencyStatus,
                )
            } returns fee.right()

            // Act
            val actual = delegate.loadFeeExtended(
                userWalletId = userWalletId,
                account = account,
                currencyStatus = usdcStatus(BigDecimal.TEN),
                feeCoinStatus = feeCoinStatus,
                feeCurrencyStatus = feeCurrencyStatus,
                amountUM = createAmountData(crypto = BigDecimal.ONE),
                destinationUM = createDestinationContent(),
            )

            // Assert
            assertThat(actual).isEqualTo(fee.right())
        }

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
    fun `GIVEN a token in Yield Mode WHEN the fee is loaded THEN the module call is priced by the simulation`() =
        runTest {
            // Arrange
            val intent = stubYieldSend()
            val moduleCall = SafeInnerCall(to = FIXTURE_MODULE, value = BigInteger.ZERO, data = "0x01")
            every { yieldCodec.encode(intent) } returns listOf(moduleCall)
            val fee: TransactionFee = mockk()
            coEvery {
                estimateJointOperationFeeUseCase.inCoin(userWalletId, fixtureUsdc.network, listOf(moduleCall), true)
            } returns fee.right()

            // Act
            val actual = delegate.loadFee(
                userWalletId = userWalletId,
                currencyStatus = usdcStatus(balance = BigDecimal.TEN, yieldSupply = ACTIVE_YIELD_SUPPLY),
                amountUM = createAmountData(crypto = BigDecimal.ONE),
                destinationUM = createDestinationContent(),
            )

            // Assert
            assertThat(actual).isEqualTo(fee.right())
        }

    @Test
    fun `GIVEN the module address is not read WHEN the fee is loaded THEN a data error without an estimate`() =
        runTest {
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
            coVerify(exactly = 0) { estimateJointOperationFeeUseCase.inCoin(any(), any(), any(), any()) }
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
        val TRANSFER_CALL = SafeInnerCall(to = FIXTURE_RECIPIENT, value = BigInteger.ONE, data = "0x")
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