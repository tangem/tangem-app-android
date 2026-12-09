package com.tangem.features.yield.supply.impl.common.joint

import arrow.core.left
import arrow.core.none
import arrow.core.right
import arrow.core.some
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.account.status.model.AccountCryptoCurrencyStatus
import com.tangem.domain.account.status.usecase.GetAccountCurrencyStatusUseCase
import com.tangem.domain.jointaccount.gas.JointGasTokenResolver
import com.tangem.domain.jointaccount.model.JointAccount
import com.tangem.domain.jointaccount.model.JointOperationCreateError
import com.tangem.domain.jointaccount.model.JointYieldIntent
import com.tangem.domain.jointaccount.model.PreparedJointOperation
import com.tangem.domain.jointaccount.model.SafeGasToken
import com.tangem.domain.jointaccount.model.SafeInnerCall
import com.tangem.domain.jointaccount.network.JointNetworkReader
import com.tangem.domain.jointaccount.safe.JointYieldIntentFactory
import com.tangem.domain.jointaccount.safe.JointYieldPayloadCodec
import com.tangem.domain.jointaccount.supplier.SingleJointAccountListSupplier
import com.tangem.domain.jointaccount.usecase.CreateJointOperationUseCase
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.account.AccountId
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.models.yield.supply.YieldSupplyContribution
import com.tangem.domain.models.yield.supply.YieldSupplyStatus
import com.tangem.domain.transaction.error.GetFeeError
import com.tangem.domain.transaction.models.TransactionFeeExtended
import com.tangem.domain.transaction.models.YieldModuleSameTokenRule
import com.tangem.domain.transaction.usecase.joint.EstimateJointOperationFeeUseCase
import com.tangem.domain.transaction.usecase.joint.PricedFee
import com.tangem.domain.transaction.usecase.joint.JointYieldSwitchFee
import com.tangem.features.yield.supply.impl.common.YieldSupplyCurrencyStatusResolver
import com.tangem.features.yield.supply.impl.common.joint.YieldSupplyJointOperations.Owner
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal
import java.math.BigInteger

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class YieldSupplyJointOperationsTest {

    private val currencyStatusResolver: YieldSupplyCurrencyStatusResolver = mockk()
    private val getAccountCurrencyStatusUseCase: GetAccountCurrencyStatusUseCase = mockk()
    private val jointAccountListSupplier: SingleJointAccountListSupplier = mockk()
    private val intentFactory: JointYieldIntentFactory = mockk()
    private val yieldCodec: JointYieldPayloadCodec = mockk()
    private val gasTokenResolver: JointGasTokenResolver = mockk()
    private val networkReader: JointNetworkReader = mockk()
    private val estimateJointOperationFeeUseCase: EstimateJointOperationFeeUseCase = mockk()
    private val createJointOperationUseCase: CreateJointOperationUseCase = mockk()

    private val operations = YieldSupplyJointOperations(
        currencyStatusResolver = currencyStatusResolver,
        getAccountCurrencyStatusUseCase = getAccountCurrencyStatusUseCase,
        jointAccountListSupplier = jointAccountListSupplier,
        intentFactory = intentFactory,
        yieldCodec = yieldCodec,
        gasTokenResolver = gasTokenResolver,
        networkReader = networkReader,
        estimateJointOperationFeeUseCase = estimateJointOperationFeeUseCase,
        createJointOperationUseCase = createJointOperationUseCase,
    )

    private val userWalletId = UserWalletId("0011223344556677")
    private val network: Network = mockk()
    private val tokenId: CryptoCurrency.ID = mockk()
    private val token: CryptoCurrency.Token = mockk {
        every { this@mockk.network } returns this@YieldSupplyJointOperationsTest.network
        every { id } returns tokenId
        every { contractAddress } returns TOKEN_CONTRACT
    }
    private val coin: CryptoCurrency.Coin = mockk {
        every { this@mockk.network } returns this@YieldSupplyJointOperationsTest.network
        every { id } returns mockk()
    }
    private val accountId: AccountId = mockk {
        every { value } returns ACCOUNT_ID
        every { userWalletId } returns this@YieldSupplyJointOperationsTest.userWalletId
    }
    private val account: Account.Joint = mockk {
        every { this@mockk.accountId } returns this@YieldSupplyJointOperationsTest.accountId
        every { cryptoCurrencies } returns listOf(coin, token)
    }
    private val owner = Owner(account = account, jointAccount = jointAccount())
    private val tokenStatus = status(currency = token)
    private val coinStatus = status(currency = coin)

    @BeforeEach
    fun resetMocks() {
        clearMocks(
            currencyStatusResolver,
            getAccountCurrencyStatusUseCase,
            jointAccountListSupplier,
            intentFactory,
            yieldCodec,
            gasTokenResolver,
            networkReader,
            estimateJointOperationFeeUseCase,
            createJointOperationUseCase,
        )
        coEvery { getAccountCurrencyStatusUseCase.invokeSync(userWalletId, coin) } returns
            mockk<AccountCryptoCurrencyStatus> {
                every { status } returns coinStatus
            }.some()
        coEvery { intentFactory.enable(userWalletId, token, SAFE_ADDRESS, MAX_NETWORK_FEE) } returns ENABLE.right()
        coEvery { intentFactory.disable(userWalletId, token) } returns DISABLE.right()
        every { yieldCodec.encode(any()) } returns CALLS
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class FindOwner {

        @Test
        fun `GIVEN the token of a joint account WHEN findOwner THEN the account comes with its composition`() =
            runTest {
                // Arrange
                val stored = jointAccount(cryptoAccountId = ACCOUNT_ID.uppercase())
                every { currencyStatusResolver.observeJointAccount(userWalletId, token) } returns flowOf(account)
                every { jointAccountListSupplier(userWalletId = userWalletId) } returns flowOf(listOf(stored))

                // Act
                val actual = operations.findOwner(userWalletId = userWalletId, token = token)

                // Assert
                assertThat(actual?.account).isEqualTo(account)
                assertThat(actual?.jointAccount).isEqualTo(stored)
            }

        @Test
        fun `GIVEN a token held elsewhere WHEN findOwner THEN null`() = runTest {
            // Arrange
            every { currencyStatusResolver.observeJointAccount(userWalletId, token) } returns flowOf(null)

            // Act
            val actual = operations.findOwner(userWalletId = userWalletId, token = token)

            // Assert
            assertThat(actual).isNull()
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class LoadFee {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a switch WHEN loadFee THEN its calls are priced by the rule of that switch`(model: SwitchModel) =
            runTest {
                // Arrange
                val fee = fee(feeTokenId = coin.id)
                stubEstimate(rule = model.rule, picked = null, result = fee)

                // Act
                val actual = loadFee(switch = model.switch)

                // Assert
                val loaded = actual.getOrNull()!!
                assertThat(loaded.fee).isEqualTo(fee)
                assertThat(loaded.feeCurrencyStatus).isEqualTo(coinStatus)
                assertThat(loaded.feeCoinStatus).isEqualTo(coinStatus)
                verifyIntent(switch = model.switch)
            }

        private fun provideTestModels() = listOf(
            SwitchModel(switch = YieldSupplyJointSwitch.Enable, rule = YieldModuleSameTokenRule.Enter),
            SwitchModel(switch = YieldSupplyJointSwitch.Disable, rule = YieldModuleSameTokenRule.Exit),
        )

        @Test
        fun `GIVEN a picked token pays WHEN loadFee THEN the fee currency is the picked one`() = runTest {
            // Arrange
            val fee = fee(feeTokenId = tokenId)
            stubEstimate(rule = YieldModuleSameTokenRule.Enter, picked = tokenStatus, result = fee)

            // Act
            val actual = loadFee(pickedFeeCurrencyStatus = tokenStatus)

            // Assert
            assertThat(actual.getOrNull()?.feeCurrencyStatus).isEqualTo(tokenStatus)
        }

        @Test
        fun `GIVEN a picked token short of the fee WHEN loadFee THEN the fee is kept as not covered`() = runTest {
            // Arrange
            val fee = fee(feeTokenId = tokenId)
            stubEstimate(
                rule = YieldModuleSameTokenRule.Enter,
                picked = tokenStatus,
                result = fee,
                isCovered = false,
            )

            // Act
            val actual = loadFee(pickedFeeCurrencyStatus = tokenStatus)

            // Assert
            val loaded = actual.getOrNull()!!
            assertThat(loaded.fee).isEqualTo(fee)
            assertThat(loaded.isCovered).isFalse()
        }

        @Test
        fun `GIVEN the estimate switched to another token WHEN loadFee THEN its status is read from the account`() =
            runTest {
                // Arrange
                val otherId: CryptoCurrency.ID = mockk()
                val otherStatus = status(currency = mockk<CryptoCurrency.Token>())
                stubEstimate(rule = YieldModuleSameTokenRule.Enter, picked = null, result = fee(feeTokenId = otherId))
                coEvery { getAccountCurrencyStatusUseCase.invokeSync(userWalletId, otherId, network) } returns
                    mockk<AccountCryptoCurrencyStatus> {
                        every { status } returns otherStatus
                    }.some()

                // Act
                val actual = loadFee()

                // Assert
                assertThat(actual.getOrNull()?.feeCurrencyStatus).isEqualTo(otherStatus)
            }

        @Test
        fun `GIVEN the request cannot be built WHEN loadFee THEN a data error without an estimate`() = runTest {
            // Arrange
            coEvery { intentFactory.enable(any(), any(), any(), any()) } returns
                JointOperationCreateError.YieldStateReached.left()

            // Act
            val actual = loadFee()

            // Assert
            assertThat(actual.leftOrNull()).isInstanceOf(GetFeeError.DataError::class.java)
            coVerify(exactly = 0) {
                estimateJointOperationFeeUseCase.priced(any(), any(), any(), any(), any(), any(), any(), any())
            }
        }

        @Test
        fun `GIVEN the account holds no coin of the network WHEN loadFee THEN a data error`() = runTest {
            // Arrange
            coEvery { getAccountCurrencyStatusUseCase.invokeSync(userWalletId, coin) } returns none()

            // Act
            val actual = loadFee()

            // Assert
            assertThat(actual.leftOrNull()).isInstanceOf(GetFeeError.DataError::class.java)
        }

        @Test
        fun `GIVEN the estimate fails WHEN loadFee THEN its error is returned`() = runTest {
            // Arrange
            coEvery {
                estimateJointOperationFeeUseCase.priced(any(), any(), any(), any(), any(), any(), any(), any())
            } returns GetFeeError.GaslessError.NotEnoughFunds.left()

            // Act
            val actual = loadFee()

            // Assert
            assertThat(actual).isEqualTo(GetFeeError.GaslessError.NotEnoughFunds.left())
        }

        private suspend fun loadFee(
            switch: YieldSupplyJointSwitch = YieldSupplyJointSwitch.Enable,
            pickedFeeCurrencyStatus: CryptoCurrencyStatus? = null,
        ) = operations.loadFee(
            switch = switch,
            owner = owner,
            tokenStatus = tokenStatus,
            maxNetworkFee = MAX_NETWORK_FEE,
            pickedFeeCurrencyStatus = pickedFeeCurrencyStatus,
        )

        private fun stubEstimate(
            rule: YieldModuleSameTokenRule,
            picked: CryptoCurrencyStatus?,
            result: TransactionFeeExtended,
            isCovered: Boolean = true,
        ) {
            coEvery {
                estimateJointOperationFeeUseCase.priced(
                    userWalletId = userWalletId,
                    account = account,
                    network = network,
                    calls = CALLS,
                    isGasSimulated = true,
                    feeCoinStatus = coinStatus,
                    pickedFeeCurrencyStatus = picked,
                    yieldSwitch = JointYieldSwitchFee(tokenId = tokenId, rule = rule),
                )
            } returns PricedFee(fee = result, isCovered = isCovered).right()
        }

        private fun verifyIntent(switch: YieldSupplyJointSwitch) {
            when (switch) {
                YieldSupplyJointSwitch.Enable ->
                    coVerify(exactly = 1) { intentFactory.enable(userWalletId, token, SAFE_ADDRESS, MAX_NETWORK_FEE) }
                YieldSupplyJointSwitch.Disable -> coVerify(exactly = 1) { intentFactory.disable(userWalletId, token) }
            }
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Prepare {

        private val prepared: PreparedJointOperation.Creation = mockk()

        @Test
        fun `GIVEN the coin pays WHEN prepare THEN the request is built with the coin and no fee module`() = runTest {
            // Arrange
            coEvery {
                createJointOperationUseCase.prepareYield(account, network, ENABLE, SafeGasToken.Coin, null)
            } returns prepared.right()

            // Act
            val actual = prepare(feeCurrencyStatus = coinStatus)

            // Assert
            assertThat(actual).isEqualTo(prepared.right())
        }

        @Test
        fun `GIVEN a fee token in Yield Mode WHEN prepare THEN the fee is withdrawn from its module`() = runTest {
            // Arrange
            val feeToken: CryptoCurrency.Token = mockk {
                every { contractAddress } returns FEE_TOKEN_CONTRACT
                every { id } returns mockk { every { rawCurrencyId } returns null }
            }
            coEvery { gasTokenResolver.resolve(network, FEE_TOKEN_CONTRACT, null) } returns GAS_TOKEN.right()
            coEvery { networkReader.getYieldModuleAddress(userWalletId, network) } returns MODULE.right()
            coEvery {
                createJointOperationUseCase.prepareYield(account, network, ENABLE, GAS_TOKEN, MODULE)
            } returns prepared.right()

            // Act
            val actual = prepare(feeCurrencyStatus = status(currency = feeToken, yieldSupply = ACTIVE_YIELD_SUPPLY))

            // Assert
            assertThat(actual).isEqualTo(prepared.right())
        }

        @Test
        fun `GIVEN the account has no Safe yet WHEN prepare to enable THEN the account is not ready`() = runTest {
            // Act
            val actual = operations.prepare(
                switch = YieldSupplyJointSwitch.Enable,
                owner = Owner(account = account, jointAccount = jointAccount(safeAddress = null)),
                tokenStatus = tokenStatus,
                maxNetworkFee = MAX_NETWORK_FEE,
                feeCurrencyStatus = coinStatus,
            )

            // Assert
            assertThat(actual).isEqualTo(JointOperationCreateError.AccountNotReady.left())
        }

        @Test
        fun `GIVEN a prepared request WHEN submit THEN the use case submits exactly it`() = runTest {
            // Arrange
            val result = CreateJointOperationUseCase.SubmitResult.Created
            coEvery { createJointOperationUseCase.submit(prepared = prepared) } returns result.right()

            // Act
            val actual = operations.submit(prepared = prepared)

            // Assert
            assertThat(actual).isEqualTo(result.right())
        }

        private suspend fun prepare(feeCurrencyStatus: CryptoCurrencyStatus) = operations.prepare(
            switch = YieldSupplyJointSwitch.Enable,
            owner = owner,
            tokenStatus = tokenStatus,
            maxNetworkFee = MAX_NETWORK_FEE,
            feeCurrencyStatus = feeCurrencyStatus,
        )
    }

    private fun fee(feeTokenId: CryptoCurrency.ID): TransactionFeeExtended = mockk {
        every { this@mockk.feeTokenId } returns feeTokenId
    }

    private fun status(currency: CryptoCurrency, yieldSupply: YieldSupplyStatus? = null): CryptoCurrencyStatus = mockk {
        every { this@mockk.currency } returns currency
        every { value } returns mockk<CryptoCurrencyStatus.Loaded> {
            every { contributions } returns listOfNotNull(
                yieldSupply?.let { YieldSupplyContribution(status = it, source = StatusSource.ACTUAL) },
            )
        }
    }

    private fun jointAccount(cryptoAccountId: String = ACCOUNT_ID, safeAddress: String? = SAFE_ADDRESS) = JointAccount(
        cryptoAccountId = cryptoAccountId,
        membersCount = 3,
        threshold = 2,
        safeAddress = safeAddress,
        status = JointAccount.Status.ACTIVE,
        members = emptyList(),
        source = StatusSource.ACTUAL,
    )

    class SwitchModel(val switch: YieldSupplyJointSwitch, val rule: YieldModuleSameTokenRule) {
        override fun toString(): String = switch.name
    }

    private companion object {
        const val ACCOUNT_ID = "abcdef"
        const val SAFE_ADDRESS = "0x5afe000000000000000000000000000000000001"
        const val MODULE = "0x00000000000000000000000000000000000000aa"
        const val TOKEN_CONTRACT = "0x3333333333333333333333333333333333333333"
        const val FEE_TOKEN_CONTRACT = "0x4444444444444444444444444444444444444444"
        val MAX_NETWORK_FEE: BigInteger = BigInteger.valueOf(1_500_000)
        val CALLS = listOf(SafeInnerCall(to = MODULE, value = BigInteger.ZERO, data = "0x01"))
        val ENABLE = JointYieldIntent.Enable(
            tokenContract = TOKEN_CONTRACT,
            moduleAddress = MODULE,
            maxNetworkFee = MAX_NETWORK_FEE,
            activation = JointYieldIntent.Activation.Init,
        )
        val DISABLE = JointYieldIntent.Disable(tokenContract = TOKEN_CONTRACT, moduleAddress = MODULE)
        val GAS_TOKEN = SafeGasToken.Token(
            address = FEE_TOKEN_CONTRACT,
            decimals = 6,
            coinDecimals = 18,
            nativeToTokenRate = BigDecimal("2000"),
        )
        val ACTIVE_YIELD_SUPPLY = YieldSupplyStatus(
            isActive = true,
            isInitialized = true,
            isAllowedToSpend = true,
            effectiveProtocolBalance = null,
        )
    }
}