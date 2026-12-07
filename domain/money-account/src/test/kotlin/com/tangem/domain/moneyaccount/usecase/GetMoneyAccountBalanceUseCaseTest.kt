package com.tangem.domain.moneyaccount.usecase

import arrow.core.right
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.domain.models.account.MoneyAccountStatusValue
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.network.NetworkAddress
import com.tangem.domain.models.network.NetworkStatus
import com.tangem.domain.models.quote.QuoteStatus
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.networks.single.SingleNetworkStatusFetcher
import com.tangem.domain.networks.single.SingleNetworkStatusProducer
import com.tangem.domain.networks.single.SingleNetworkStatusSupplier
import com.tangem.domain.moneyaccount.currency.MoneyAccountCurrencyFactory
import com.tangem.domain.quotes.single.SingleQuoteStatusFetcher
import com.tangem.domain.quotes.single.SingleQuoteStatusProducer
import com.tangem.domain.quotes.single.SingleQuoteStatusSupplier
import com.google.common.truth.Truth
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class GetMoneyAccountBalanceUseCaseTest {

    private val singleNetworkStatusFetcher: SingleNetworkStatusFetcher = mockk()
    private val singleNetworkStatusSupplier: SingleNetworkStatusSupplier = mockk()
    private val singleQuoteStatusFetcher: SingleQuoteStatusFetcher = mockk()
    private val singleQuoteStatusSupplier: SingleQuoteStatusSupplier = mockk()

    private val useCase = GetMoneyAccountBalanceUseCase(
        singleNetworkStatusFetcher = singleNetworkStatusFetcher,
        singleNetworkStatusSupplier = singleNetworkStatusSupplier,
        singleQuoteStatusFetcher = singleQuoteStatusFetcher,
        singleQuoteStatusSupplier = singleQuoteStatusSupplier,
    )

    private val userWalletId = UserWalletId("011")
    private val network: Network = mockk()
    private val tokenId: CryptoCurrency.ID = mockk()
    private val token: CryptoCurrency.Token = mockk {
        every { this@mockk.network } returns this@GetMoneyAccountBalanceUseCaseTest.network
        every { id } returns tokenId
    }
    private val networkParams = SingleNetworkStatusProducer.Params(userWalletId, network)
    private val quoteParams = SingleQuoteStatusProducer.Params(rawCurrencyId = MoneyAccountCurrencyFactory.USD_TOKEN_ID)

    @BeforeEach
    fun resetMocks() {
        clearMocks(
            singleNetworkStatusFetcher,
            singleNetworkStatusSupplier,
            singleQuoteStatusFetcher,
            singleQuoteStatusSupplier,
        )
        coEvery { singleNetworkStatusFetcher(any()) } returns Unit.right()
        coEvery { singleQuoteStatusFetcher(any()) } returns Unit.right()
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN verified status and quote of the account currency WHEN invoke THEN balance in that currency returned`(
        model: CurrencyModel,
    ) = runTest {
        // Arrange
        val amount = BigDecimal("12.34")
        val fiatRate = BigDecimal("0.92")
        val fiatRateUSD = BigDecimal("1.08")
        val accountQuoteParams = SingleQuoteStatusProducer.Params(rawCurrencyId = model.rawCurrencyId)
        coEvery { singleNetworkStatusSupplier.getSyncOrNull(networkParams) } returns
            networkStatusWith(NetworkStatus.Amount.Loaded(amount))
        coEvery { singleQuoteStatusSupplier.getSyncOrNull(accountQuoteParams) } returns
            quoteStatusWith(rawCurrencyId = model.rawCurrencyId, fiatRate = fiatRate, fiatRateUSD = fiatRateUSD)

        // Act
        val actual = useCase(userWalletId, model.currency, token)

        // Assert
        Truth.assertThat(actual.getOrNull()).isEqualTo(
            expectedBalance(
                amount = amount,
                fiatRate = fiatRate,
                fiatRateUSD = fiatRateUSD,
                currencyCode = model.currencyCode,
            ),
        )
        coVerify(exactly = 1) {
            singleNetworkStatusFetcher(
                SingleNetworkStatusFetcher.Params(
                    userWalletId = userWalletId,
                    network = network,
                    extraTokens = setOf(token),
                ),
            )
            singleQuoteStatusFetcher(
                SingleQuoteStatusFetcher.Params(rawCurrencyId = model.rawCurrencyId, appCurrencyId = null),
            )
        }
    }

    @Test
    fun `GIVEN verified status without quote WHEN invoke THEN balance without both rates returned`() = runTest {
        // Arrange
        val amount = BigDecimal("12.34")
        coEvery { singleNetworkStatusSupplier.getSyncOrNull(networkParams) } returns
            networkStatusWith(NetworkStatus.Amount.Loaded(amount))
        coEvery { singleQuoteStatusSupplier.getSyncOrNull(quoteParams) } returns null

        // Act
        val actual = useCase(userWalletId, MoneyAccountCurrency.USD, token)

        // Assert
        Truth.assertThat(actual.getOrNull()).isEqualTo(
            expectedBalance(amount = amount, fiatRate = null, fiatRateUSD = null),
        )
    }

    @Test
    fun `GIVEN no verified status WHEN invoke THEN left returned`() = runTest {
        // Arrange
        coEvery { singleNetworkStatusSupplier.getSyncOrNull(networkParams) } returns null
        coEvery { singleQuoteStatusSupplier.getSyncOrNull(quoteParams) } returns null

        // Act
        val actual = useCase(userWalletId, MoneyAccountCurrency.USD, token)

        // Assert
        Truth.assertThat(actual.isLeft()).isTrue()
    }

    @Test
    fun `GIVEN token amount not loaded WHEN invoke THEN left returned`() = runTest {
        // Arrange
        coEvery { singleNetworkStatusSupplier.getSyncOrNull(networkParams) } returns
            networkStatusWith(NetworkStatus.Amount.NotFound)
        coEvery { singleQuoteStatusSupplier.getSyncOrNull(quoteParams) } returns null

        // Act
        val actual = useCase(userWalletId, MoneyAccountCurrency.USD, token)

        // Assert
        Truth.assertThat(actual.isLeft()).isTrue()
    }

    private fun expectedBalance(
        amount: BigDecimal,
        fiatRate: BigDecimal?,
        fiatRateUSD: BigDecimal?,
        currencyCode: String = "USD",
    ) = MoneyAccountStatusValue.Balance(
        cryptoAmount = amount,
        depositAddress = DEPOSIT_ADDRESS,
        currencyCode = currencyCode,
        fiatRate = fiatRate,
        fiatRateUSD = fiatRateUSD,
    )

    private fun networkStatusWith(amount: NetworkStatus.Amount): NetworkStatus {
        val verified: NetworkStatus.Verified = mockk {
            every { amounts } returns mapOf(tokenId to amount)
            every { address } returns NetworkAddress.Single(
                defaultAddress = NetworkAddress.Address(
                    type = NetworkAddress.Address.Type.Primary,
                    value = DEPOSIT_ADDRESS,
                ),
            )
        }
        return mockk { every { value } returns verified }
    }

    private fun quoteStatusWith(
        rawCurrencyId: CryptoCurrency.RawID,
        fiatRate: BigDecimal,
        fiatRateUSD: BigDecimal,
    ) = QuoteStatus(
        rawCurrencyId = rawCurrencyId,
        value = QuoteStatus.Data(
            source = StatusSource.ACTUAL,
            fiatRate = fiatRate,
            fiatRateUSD = fiatRateUSD,
            priceChange = BigDecimal.ZERO,
        ),
    )

    private fun provideTestModels() = listOf(
        CurrencyModel(
            currency = MoneyAccountCurrency.USD,
            rawCurrencyId = CryptoCurrency.RawID("usd-coin"),
            currencyCode = "USD",
        ),
        CurrencyModel(
            currency = MoneyAccountCurrency.EUR,
            rawCurrencyId = CryptoCurrency.RawID("euro-coin"),
            currencyCode = "EUR",
        ),
    )

    data class CurrencyModel(
        val currency: MoneyAccountCurrency,
        val rawCurrencyId: CryptoCurrency.RawID,
        val currencyCode: String,
    )

    private companion object {
        const val DEPOSIT_ADDRESS = "0xdeposit"
    }
}