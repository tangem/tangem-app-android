package com.tangem.features.tokenreceive.helper

import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Blockchain
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tokens.repository.CurrencyChecksRepository
import com.tangem.features.tokenreceive.createCoin
import com.tangem.features.tokenreceive.createToken
import com.tangem.test.core.ProvideTestModels
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class GetReceiveHelperReserveUseCaseTest {

    private val currencyChecksRepository: CurrencyChecksRepository = mockk()
    private val useCase = GetReceiveHelperReserveUseCase(
        currencyChecksRepository = currencyChecksRepository,
        dispatchers = TestingCoroutineDispatcherProvider(),
    )
    private val userWalletId = UserWalletId(stringValue = "1234")

    @BeforeEach
    fun resetMocks() {
        clearMocks(currencyChecksRepository)
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN XRP or XLM coin WHEN invoke THEN returns the reserve from the repository`(currency: CryptoCurrency) =
        runTest {
            // Arrange
            coEvery { currencyChecksRepository.getReserveAmount(userWalletId, currency.network) } returns BigDecimal.ONE

            // Act
            val actual = useCase(userWalletId, currency)

            // Assert
            assertThat(actual).isEqualTo(BigDecimal.ONE)
        }

    @Test
    fun `GIVEN token on XRP Ledger WHEN invoke THEN returns null without reading the reserve`() = runTest {
        // Arrange
        val token = createToken(Blockchain.XRP, Network.StandardType.Unspecified("XRP"))

        // Act
        val actual = useCase(userWalletId, token)

        // Assert
        assertThat(actual).isNull()
        coVerify(exactly = 0) { currencyChecksRepository.getReserveAmount(any(), any()) }
    }

    @Test
    fun `GIVEN coin without account reserve WHEN invoke THEN returns null without reading the reserve`() = runTest {
        // Act
        val actual = useCase(userWalletId, createCoin(Blockchain.Ethereum))

        // Assert
        assertThat(actual).isNull()
        coVerify(exactly = 0) { currencyChecksRepository.getReserveAmount(any(), any()) }
    }

    @Test
    fun `GIVEN repository throws WHEN invoke THEN returns null`() = runTest {
        // Arrange
        val xrp = createCoin(Blockchain.XRP)
        coEvery { currencyChecksRepository.getReserveAmount(any(), any()) } throws IllegalStateException("no manager")

        // Act
        val actual = useCase(userWalletId, xrp)

        // Assert
        assertThat(actual).isNull()
    }

    private fun provideTestModels() = listOf(createCoin(Blockchain.XRP), createCoin(Blockchain.Stellar))
}