package com.tangem.features.earn.vault.impl.session

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import arrow.core.some
import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Amount
import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchain.common.transaction.Fee
import com.tangem.blockchain.common.transaction.TransactionFee
import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.tangem.common.test.domain.wallet.MockUserWalletFactory
import com.tangem.domain.account.models.AccountStatusList
import com.tangem.domain.account.status.supplier.SingleAccountStatusListSupplier
import com.tangem.domain.account.status.utils.CryptoCurrencyStatusOperations
import com.tangem.domain.transaction.error.GetFeeError
import com.tangem.domain.transaction.models.GaslessProtocolData
import com.tangem.domain.transaction.models.TransactionFeeExtended
import com.tangem.domain.transaction.models.YieldModuleSameTokenRule
import com.tangem.domain.transaction.models.paidIn
import com.tangem.domain.transaction.usecase.gasless.EstimateFeeForGaslessBatchUseCase
import com.tangem.features.earn.vault.impl.transaction.VaultBatchTestFactory.createStepTransaction
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.mock.yield.MockYieldSupply
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal
import java.math.BigInteger

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class VaultGaslessFeesTest {

    private val estimateFeeForGaslessBatch: EstimateFeeForGaslessBatchUseCase = mockk()
    private val singleAccountStatusListSupplier: SingleAccountStatusListSupplier = mockk()
    private val gaslessFees = VaultGaslessFees(estimateFeeForGaslessBatch, singleAccountStatusListSupplier)

    private val userWallet = MockUserWalletFactory.create()
    private val currencies = MockCryptoCurrencyFactory()
    private val eth = currencies.createCoin(Blockchain.Ethereum)
    private val usdc = currencies.createToken(
        blockchain = Blockchain.Ethereum,
        contractAddress = "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48",
        symbol = "USDC",
        decimals = 6,
    )
    private val ethStatus = MockYieldSupply.loadedStatus(currency = eth)
    private val usdcStatus = MockYieldSupply.loadedStatus(currency = usdc, amount = BigDecimal("25"))
    private val accountList: AccountStatusList = mockk()
    private val steps = listOf(
        createStepTransaction(gasLimit = 200_000),
        createStepTransaction(gasLimit = 45_000),
    )
    private val levels = TransactionFee.Single(
        normal = Fee.Ethereum.Legacy(
            amount = Amount(currencySymbol = "ETH", value = BigDecimal("0.001"), decimals = 18),
            gasLimit = BigInteger.valueOf(245_000),
            gasPrice = BigInteger.valueOf(4_000_000_000),
        ),
    )

    @BeforeAll
    fun mockOperations() {
        mockkObject(CryptoCurrencyStatusOperations)
    }

    @AfterAll
    fun unmockOperations() {
        unmockkObject(CryptoCurrencyStatusOperations)
    }

    @BeforeEach
    fun resetMocks() {
        clearMocks(estimateFeeForGaslessBatch, singleAccountStatusListSupplier)
        coEvery { singleAccountStatusListSupplier.getSyncOrNull(userWallet.walletId) } returns accountList
        every { with(CryptoCurrencyStatusOperations) { accountList.getCoinStatus(eth.network) } } returns ethStatus.some()
    }

    @Test
    fun `GIVEN token pays WHEN quote THEN token quote carries the coin levels`() = runTest {
        // Arrange
        givenEstimate(tokenQuote().right())

        // Act
        val actual = gaslessFees.quote(userWallet, eth, levels, steps, feeToken = usdcStatus)

        // Assert
        assertThat(actual).isEqualTo(tokenQuote().copy(nativeFee = levels).right())
        coVerify(exactly = 1) {
            estimateFeeForGaslessBatch(
                userWallet = userWallet,
                operationTokenStatus = ethStatus,
                calls = steps.map { it.transaction },
                sameTokenRule = YieldModuleSameTokenRule.Exit,
                isOperationTokenExcluded = false,
                feeCurrencyStatus = usdcStatus,
                isYieldModuleFeeAllowed = false,
            )
        }
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN no gasless quote WHEN quote THEN the session levels in the coin`(model: CoinPaysModel) = runTest {
        // Arrange
        givenEstimate(model.estimate.right())

        // Act
        val actual = gaslessFees.quote(userWallet, eth, levels, steps, feeToken = null)

        // Assert
        assertThat(actual).isEqualTo(levels.paidIn(eth).right())
    }

    @Test
    fun `GIVEN estimation fails WHEN quote THEN left`() = runTest {
        // Arrange
        givenEstimate(GetFeeError.GaslessError.NotEnoughFunds.left())

        // Act
        val actual = gaslessFees.quote(userWallet, eth, levels, steps, feeToken = usdcStatus)

        // Assert
        assertThat(actual).isEqualTo(GetFeeError.GaslessError.NotEnoughFunds.left())
    }

    @Test
    fun `GIVEN no account statuses WHEN quote THEN left without estimating`() = runTest {
        // Arrange
        coEvery { singleAccountStatusListSupplier.getSyncOrNull(userWallet.walletId) } returns null

        // Act
        val actual = gaslessFees.quote(userWallet, eth, levels, steps, feeToken = usdcStatus)

        // Assert
        assertThat(actual).isEqualTo(GetFeeError.UnknownError.left())
        coVerify(exactly = 0) { estimateFeeForGaslessBatch(any(), any(), any(), any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN token fee WHEN balanceOf THEN the fee token amount`() = runTest {
        // Arrange
        every {
            with(CryptoCurrencyStatusOperations) { accountList.getCryptoCurrencyStatus(currencyId = usdc.id, network = null) }
        } returns usdcStatus.some()

        // Act
        val actual = gaslessFees.balanceOf(userWallet.walletId, tokenQuote())

        // Assert
        assertThat(actual).isEqualTo(BigDecimal("25"))
    }

    private fun provideTestModels() = listOf(
        CoinPaysModel(name = "no quote", estimate = null),
        CoinPaysModel(name = "not gasless", estimate = tokenQuote().copy(gaslessProtocolData = null)),
    )

    internal data class CoinPaysModel(val name: String, val estimate: TransactionFeeExtended?) {
        override fun toString() = name
    }

    private fun givenEstimate(result: Either<GetFeeError, TransactionFeeExtended?>) {
        coEvery {
            estimateFeeForGaslessBatch(
                userWallet = any(),
                operationTokenStatus = any(),
                calls = any(),
                sameTokenRule = any(),
                isOperationTokenExcluded = any(),
                feeCurrencyStatus = any(),
                isYieldModuleFeeAllowed = any(),
            )
        } returns result
    }

    private fun tokenQuote() = TransactionFeeExtended(
        transactionFee = TransactionFee.Single(
            normal = Fee.Common(Amount(currencySymbol = "USDC", value = BigDecimal("1.5"), decimals = 6)),
        ),
        feeTokenId = usdc.id,
        callGasLimits = listOf(BigInteger.valueOf(210_000), BigInteger.valueOf(50_000)),
        gaslessProtocolData = GaslessProtocolData.Evm,
    )
}