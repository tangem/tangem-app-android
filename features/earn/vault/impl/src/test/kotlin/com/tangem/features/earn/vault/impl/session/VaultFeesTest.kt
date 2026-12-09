package com.tangem.features.earn.vault.impl.session

import arrow.core.Either
import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Amount
import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchain.common.transaction.Fee
import com.tangem.blockchain.common.transaction.TransactionFee
import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.tangem.common.test.domain.wallet.MockUserWalletFactory
import com.tangem.domain.transaction.error.GetFeeError
import com.tangem.domain.transaction.usecase.GetEthSpecificFeeUseCase
import com.tangem.features.earn.vault.impl.transaction.VaultBatchTestFactory.createStepTransaction
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import java.math.BigDecimal
import java.math.BigInteger

internal class VaultFeesTest {

    private val getEthSpecificFee: GetEthSpecificFeeUseCase = mockk()
    private val fees = VaultFees(getEthSpecificFee)

    private val wallet = MockUserWalletFactory.create()
    private val currencyFactory = MockCryptoCurrencyFactory()

    @BeforeEach
    fun resetMocks() {
        clearMocks(getEthSpecificFee)
    }

    @ParameterizedTest
    @EnumSource(value = Blockchain::class, names = ["Ethereum", "Base", "Optimism"])
    fun `GIVEN batch WHEN levels THEN priced for summed gas limit`(blockchain: Blockchain) = runTest {
        // Arrange
        val coin = currencyFactory.createCoin(blockchain)
        val expected = TransactionFee.Choosable(
            normal = legacy(3, 310_000),
            minimum = legacy(2, 310_000),
            priority = legacy(4, 310_000),
        )
        coEvery { getEthSpecificFee(wallet, coin, any(), any()) } returns Either.Right(expected)
        val steps = listOf(
            createStepTransaction(gasLimit = 50_000),
            createStepTransaction(gasLimit = 60_000),
            createStepTransaction(gasLimit = 200_000),
        )

        // Act
        val actual = fees.levels(wallet, coin, steps)

        // Assert
        assertThat(actual).isEqualTo(Either.Right(expected))
        coVerify(exactly = 1) { getEthSpecificFee(wallet, coin, 310_000.toBigInteger(), null) }
    }

    @Test
    fun `GIVEN gas margin WHEN levels THEN priced for summed gas limit plus margin`() = runTest {
        // Arrange
        val eth = currencyFactory.createCoin(Blockchain.Ethereum)
        val expected = TransactionFee.Choosable(
            normal = legacy(3, 311_000),
            minimum = legacy(2, 311_000),
            priority = legacy(4, 311_000),
        )
        coEvery { getEthSpecificFee(wallet, eth, any(), any()) } returns Either.Right(expected)
        val steps = listOf(createStepTransaction(gasLimit = 110_000), createStepTransaction(gasLimit = 200_000))

        // Act
        val actual = fees.levels(wallet, eth, steps, gasMargin = 1_000.toBigInteger())

        // Assert
        assertThat(actual).isEqualTo(Either.Right(expected))
        coVerify(exactly = 1) { getEthSpecificFee(wallet, eth, 311_000.toBigInteger(), null) }
    }

    @Test
    fun `GIVEN step without gas limit WHEN levels THEN left`() = runTest {
        // Arrange
        val eth = currencyFactory.createCoin(Blockchain.Ethereum)

        // Act
        val actual = fees.levels(wallet, eth, listOf(createStepTransaction(fee = null)))

        // Assert
        assertThat(actual).isEqualTo(Either.Left(GetFeeError.UnknownError))
        coVerify(exactly = 0) { getEthSpecificFee(any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN pricing fails WHEN levels THEN left`() = runTest {
        // Arrange
        val eth = currencyFactory.createCoin(Blockchain.Ethereum)
        val error = GetFeeError.DataError(cause = null)
        coEvery { getEthSpecificFee(wallet, eth, any(), any()) } returns Either.Left(error)

        // Act
        val actual = fees.levels(wallet, eth, listOf(createStepTransaction()))

        // Assert
        assertThat(actual).isEqualTo(Either.Left(error))
    }

    @Test
    fun `GIVEN no steps WHEN levels THEN left`() = runTest {
        // Arrange
        val eth = currencyFactory.createCoin(Blockchain.Ethereum)

        // Act
        val actual = fees.levels(wallet, eth, emptyList())

        // Assert
        assertThat(actual).isEqualTo(Either.Left(GetFeeError.UnknownError))
    }

    @Test
    fun `GIVEN fee levels WHEN cheapestUnwrapFee THEN minimum level for the unwrap gas`() = runTest {
        // Arrange
        val eth = currencyFactory.createCoin(Blockchain.Ethereum)
        coEvery { getEthSpecificFee(wallet, eth, 45_000.toBigInteger(), null) } returns Either.Right(
            TransactionFee.Choosable(normal = legacy(3, 45_000), minimum = legacy(2, 45_000), priority = legacy(4, 45_000)),
        )

        // Act
        val actual = fees.cheapestUnwrapFee(wallet, eth, 45_000.toBigInteger())

        // Assert
        assertThat(actual).isEqualTo(BigDecimal.valueOf(2))
    }

    @Test
    fun `GIVEN pricing fails WHEN cheapestUnwrapFee THEN null`() = runTest {
        // Arrange
        val eth = currencyFactory.createCoin(Blockchain.Ethereum)
        coEvery { getEthSpecificFee(wallet, eth, any(), any()) } returns Either.Left(GetFeeError.DataError(cause = null))

        // Act
        val actual = fees.cheapestUnwrapFee(wallet, eth, 45_000.toBigInteger())

        // Assert
        assertThat(actual).isNull()
    }

    private fun legacy(value: Long, gasLimit: Long) = Fee.Ethereum.Legacy(
        amount = Amount(value = BigDecimal.valueOf(value), blockchain = Blockchain.Ethereum),
        gasLimit = gasLimit.toBigInteger(),
        gasPrice = BigInteger.valueOf(value),
    )
}