package com.tangem.feature.swap

import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchainsdk.utils.toNetworkId
import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.features.swap.SwapFeatureEntry.AccountFlow
import com.tangem.domain.account.models.AccountStatusList
import com.tangem.domain.account.status.producer.SingleAccountStatusListProducer
import com.tangem.domain.account.status.supplier.SingleAccountStatusListSupplier
import com.tangem.domain.core.lce.Lce
import com.tangem.domain.exchange.RampStateManager
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.TokensGroupType
import com.tangem.domain.models.TokensSortType
import com.tangem.domain.models.TotalFiatBalance
import com.tangem.domain.models.account.*
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.quote.PriceChange
import com.tangem.domain.models.tokenlist.TokenList
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.usecase.GetPredictionDepositCurrencyStatusesUseCase
import com.tangem.domain.polymarket.usecase.GetPredictionWithdrawSourceStatusUseCase
import com.tangem.domain.tokens.model.ScenarioUnavailabilityReason
import com.tangem.domain.wallets.usecase.GetUserWalletUseCase
import com.tangem.feature.swap.domain.account.AccountUnderlyingCurrencies
import com.tangem.feature.swap.model.InitialCurrenciesResolver
import com.tangem.features.swap.SwapComponent.Params.CurrencyPosition
import com.tangem.test.mock.MockAccounts
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import java.math.BigDecimal

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class DefaultInitialCurrenciesResolverTest {

    private val getUserWalletUseCase = mockk<GetUserWalletUseCase>()
    private val singleAccountStatusListSupplier = mockk<SingleAccountStatusListSupplier>()
    private val rampStateManager = mockk<RampStateManager>()
    private val accountUnderlyingCurrencies = mockk<AccountUnderlyingCurrencies>()
    private val getPredictionDepositCurrencyStatusesUseCase = mockk<GetPredictionDepositCurrencyStatusesUseCase>()
    private val getPredictionWithdrawSourceStatusUseCase = mockk<GetPredictionWithdrawSourceStatusUseCase>()

    private val userWalletId = UserWalletId("0011")
    private val userWallet = mockk<UserWallet> {
        every { walletId } returns userWalletId
    }

    private val resolver = InitialCurrenciesResolver(
        getUserWalletUseCase = getUserWalletUseCase,
        singleAccountStatusListSupplier = singleAccountStatusListSupplier,
        rampStateManager = rampStateManager,
        accountUnderlyingCurrencies = accountUnderlyingCurrencies,
        getPredictionDepositCurrencyStatusesUseCase = getPredictionDepositCurrencyStatusesUseCase,
        getPredictionWithdrawSourceStatusUseCase = getPredictionWithdrawSourceStatusUseCase,
    )

    private var uniqueIndex = 0

    @BeforeEach
    fun setup() {
        coEvery { getUserWalletUseCase(userWalletId) } returns userWallet.right()
        coEvery { accountUnderlyingCurrencies.get(any()) } returns emptyList()
        coEvery { getPredictionDepositCurrencyStatusesUseCase(any()) } returns emptyList()
        coEvery { getPredictionWithdrawSourceStatusUseCase(userWalletId, any()) } coAnswers {
            (secondArg<PredictionAccountStatusValue>() as? PredictionAccountStatusValue.Active)?.cryptoCurrencyStatus
        }
    }

    // region no initial currency

    @Test
    fun `GIVEN available tokens with balance WHEN no initial currency THEN returns available token with max fiat balance`() =
        runTest {
            val currency1 = mockCryptoCurrency()
            val currency2 = mockCryptoCurrency()
            val currency3 = mockCryptoCurrency()

            val status1 = createCurrencyStatus(currency1, fiatAmount = BigDecimal("100"))
            val status2 = createCurrencyStatus(currency2, fiatAmount = BigDecimal("300"))
            val status3 = createCurrencyStatus(currency3, fiatAmount = BigDecimal("500"))

            val accountStatus = createCryptoPortfolioAccountStatus(listOf(status1, status2, status3))
            setupSupplier(listOf(accountStatus))

            setupAvailability(linkedMapOf(currency1 to true, currency2 to true, currency3 to false))

            val (from, to) = resolver.invoke(
                userWalletId,
                initialCryptoCurrency = null,
                swapCurrencyPosition = CurrencyPosition.ANY,
                accountFlow = null,
            )

            assertThat(from?.status).isSameInstanceAs(status2)
            assertThat(to).isNull()
        }

    @Test
    fun `GIVEN available tokens without balance WHEN no initial currency THEN returns first token from first account`() =
        runTest {
            val currency1 = mockCryptoCurrency()
            val currency2 = mockCryptoCurrency()

            val status1 = createCurrencyStatus(currency1, fiatAmount = BigDecimal.ZERO)
            val status2 = createCurrencyStatus(currency2, fiatAmount = null)

            val accountStatus = createCryptoPortfolioAccountStatus(listOf(status1, status2))
            setupSupplier(listOf(accountStatus))

            setupAvailability(linkedMapOf(currency1 to true, currency2 to true))

            val (from, to) = resolver.invoke(
                userWalletId,
                initialCryptoCurrency = null,
                swapCurrencyPosition = CurrencyPosition.ANY,
                accountFlow = null,
            )

            assertThat(from?.status).isSameInstanceAs(status1)
            assertThat(to).isNull()
        }

    @Test
    fun `GIVEN no available tokens with balance WHEN no initial currency THEN returns token with max fiat balance`() =
        runTest {
            val currency1 = mockCryptoCurrency()
            val currency2 = mockCryptoCurrency()

            val status1 = createCurrencyStatus(currency1, fiatAmount = BigDecimal("100"))
            val status2 = createCurrencyStatus(currency2, fiatAmount = BigDecimal("200"))

            val accountStatus = createCryptoPortfolioAccountStatus(listOf(status1, status2))
            setupSupplier(listOf(accountStatus))

            setupAvailability(linkedMapOf(currency1 to false, currency2 to false))

            val (from, to) = resolver.invoke(
                userWalletId,
                initialCryptoCurrency = null,
                swapCurrencyPosition = CurrencyPosition.ANY,
                accountFlow = null,
            )

            assertThat(from?.status).isSameInstanceAs(status2)
            assertThat(to).isNull()
        }

    @Test
    fun `GIVEN no available tokens without balance WHEN no initial currency THEN returns first token from first account`() =
        runTest {
            val currency1 = mockCryptoCurrency()
            val currency2 = mockCryptoCurrency()

            val status1 = createCurrencyStatus(currency1, fiatAmount = BigDecimal.ZERO)
            val status2 = createCurrencyStatus(currency2, fiatAmount = null)

            val accountStatus = createCryptoPortfolioAccountStatus(listOf(status1, status2))
            setupSupplier(listOf(accountStatus))

            setupAvailability(linkedMapOf(currency1 to false, currency2 to false))

            val (from, to) = resolver.invoke(
                userWalletId,
                initialCryptoCurrency = null,
                swapCurrencyPosition = CurrencyPosition.ANY,
                accountFlow = null,
            )

            assertThat(from?.status).isSameInstanceAs(status1)
            assertThat(to).isNull()
        }

    @Test
    fun `GIVEN empty accounts WHEN no initial currency THEN returns null pair`() = runTest {
        setupSupplier(emptyList())

        val (from, to) = resolver.invoke(
            userWalletId,
            initialCryptoCurrency = null,
            swapCurrencyPosition = CurrencyPosition.ANY,
            accountFlow = null,
        )

        assertThat(from).isNull()
        assertThat(to).isNull()
    }

    @Test
    fun `GIVEN multiple accounts WHEN fallback to first THEN returns first token from first account`() =
        runTest {
            val currency1 = mockCryptoCurrency()
            val currency2 = mockCryptoCurrency()

            val status1 = createCurrencyStatus(currency1, fiatAmount = null)
            val status2 = createCurrencyStatus(currency2, fiatAmount = null)

            val account1Status = createCryptoPortfolioAccountStatus(listOf(status1))
            val account2Status = createCryptoPortfolioAccountStatus(listOf(status2))
            setupSupplier(listOf(account1Status, account2Status))

            setupAvailability(linkedMapOf(currency1 to true))
            setupAvailability(linkedMapOf(currency2 to true))

            val (from, to) = resolver.invoke(
                userWalletId,
                initialCryptoCurrency = null,
                swapCurrencyPosition = CurrencyPosition.ANY,
                accountFlow = null,
            )

            assertThat(from?.status).isSameInstanceAs(status1)
            assertThat(to).isNull()
        }

    @Test
    fun `GIVEN mixed availability and balance across accounts WHEN no initial currency THEN returns best available with balance`() =
        runTest {
            val currency1 = mockCryptoCurrency()
            val currency2 = mockCryptoCurrency()
            val currency3 = mockCryptoCurrency()

            val status1 = createCurrencyStatus(currency1, fiatAmount = BigDecimal("50"))
            val status2 = createCurrencyStatus(currency2, fiatAmount = BigDecimal("200"))
            val status3 = createCurrencyStatus(currency3, fiatAmount = BigDecimal("100"))

            val account1Status = createCryptoPortfolioAccountStatus(listOf(status1))
            val account2Status = createCryptoPortfolioAccountStatus(listOf(status2, status3))
            setupSupplier(listOf(account1Status, account2Status))

            setupAvailability(linkedMapOf(currency1 to true))
            setupAvailability(linkedMapOf(currency2 to false, currency3 to true))

            val (from, to) = resolver.invoke(
                userWalletId,
                initialCryptoCurrency = null,
                swapCurrencyPosition = CurrencyPosition.ANY,
                accountFlow = null,
            )

            assertThat(from?.status).isSameInstanceAs(status3)
            assertThat(to).isNull()
        }

    @Test
    fun `GIVEN Token on ETH network with higher fiat vs Coin on BTC network with lower fiat WHEN no initial currency THEN Token is selected as FROM`() =
        runTest {
            val ethTokenId = mockCurrencyId(rawNetworkId = "ethereum", contractAddress = "0xUSDT")
            val btcCoinId = mockCurrencyId(rawNetworkId = "bitcoin", contractAddress = "")

            val ethToken = mockk<CryptoCurrency.Token>(relaxed = true) {
                every { id } returns ethTokenId
            }
            val btcCoin = mockk<CryptoCurrency.Coin>(relaxed = true) {
                every { id } returns btcCoinId
            }

            val tokenStatus = createCurrencyStatus(ethToken, fiatAmount = BigDecimal("500"))
            val coinStatus = createCurrencyStatus(btcCoin, fiatAmount = BigDecimal("100"))

            // currencies list order must match the order passed to setupAvailability
            val accountStatus = createCryptoPortfolioAccountStatus(listOf(coinStatus, tokenStatus))
            setupSupplier(listOf(accountStatus))

            setupAvailability(linkedMapOf(btcCoin to true, ethToken to true))

            val (from, to) = resolver.invoke(
                userWalletId,
                initialCryptoCurrency = null,
                swapCurrencyPosition = CurrencyPosition.ANY,
                accountFlow = null,
            )

            assertThat(from?.status).isSameInstanceAs(tokenStatus)
            assertThat(to).isNull()
        }

    @Test
    fun `GIVEN Token on ETH with highest fiat vs Coin on BTC with mid fiat vs Coin on SOL with lowest fiat WHEN no initial currency THEN Token is selected as FROM`() =
        runTest {
            val usdtId = mockCurrencyId(rawNetworkId = "ethereum", contractAddress = "0xUSDT")
            val btcId = mockCurrencyId(rawNetworkId = "bitcoin", contractAddress = "")
            val solId = mockCurrencyId(rawNetworkId = "solana", contractAddress = "")

            val usdtToken = mockk<CryptoCurrency.Token>(relaxed = true) {
                every { id } returns usdtId
            }
            val btcCoin = mockk<CryptoCurrency.Coin>(relaxed = true) {
                every { id } returns btcId
            }
            val solCoin = mockk<CryptoCurrency.Coin>(relaxed = true) {
                every { id } returns solId
            }

            val usdtStatus = createCurrencyStatus(usdtToken, fiatAmount = BigDecimal("1000"))
            val btcStatus = createCurrencyStatus(btcCoin, fiatAmount = BigDecimal("500"))
            val solStatus = createCurrencyStatus(solCoin, fiatAmount = BigDecimal("100"))

            // list order: btcStatus, solStatus, usdtStatus → setupAvailability must match
            val accountStatus = createCryptoPortfolioAccountStatus(listOf(btcStatus, solStatus, usdtStatus))
            setupSupplier(listOf(accountStatus))

            setupAvailability(linkedMapOf(btcCoin to true, solCoin to true, usdtToken to true))

            val (from, to) = resolver.invoke(
                userWalletId,
                initialCryptoCurrency = null,
                swapCurrencyPosition = CurrencyPosition.ANY,
                accountFlow = null,
            )

            assertThat(from?.status).isSameInstanceAs(usdtStatus)
            assertThat(to).isNull()
        }

    @Test
    fun `GIVEN Coin on BTC with highest fiat vs Token on ETH with mid fiat vs Token on SOL with lowest fiat WHEN no initial currency THEN Coin is selected as FROM`() =
        runTest {
            val btcId = mockCurrencyId(rawNetworkId = "bitcoin", contractAddress = "")
            val usdtId = mockCurrencyId(rawNetworkId = "ethereum", contractAddress = "0xUSDT")
            val usdcId = mockCurrencyId(rawNetworkId = "solana", contractAddress = "EPjFWdd5")

            val btcCoin = mockk<CryptoCurrency.Coin>(relaxed = true) {
                every { id } returns btcId
            }
            val usdtToken = mockk<CryptoCurrency.Token>(relaxed = true) {
                every { id } returns usdtId
            }
            val usdcToken = mockk<CryptoCurrency.Token>(relaxed = true) {
                every { id } returns usdcId
            }

            val btcStatus = createCurrencyStatus(btcCoin, fiatAmount = BigDecimal("2000"))
            val usdtStatus = createCurrencyStatus(usdtToken, fiatAmount = BigDecimal("600"))
            val usdcStatus = createCurrencyStatus(usdcToken, fiatAmount = BigDecimal("150"))

            // list order: usdtStatus, usdcStatus, btcStatus → setupAvailability must match
            val accountStatus = createCryptoPortfolioAccountStatus(listOf(usdtStatus, usdcStatus, btcStatus))
            setupSupplier(listOf(accountStatus))

            setupAvailability(linkedMapOf(usdtToken to true, usdcToken to true, btcCoin to true))

            val (from, to) = resolver.invoke(
                userWalletId,
                initialCryptoCurrency = null,
                swapCurrencyPosition = CurrencyPosition.ANY,
                accountFlow = null,
            )

            assertThat(from?.status).isSameInstanceAs(btcStatus)
            assertThat(to).isNull()
        }

    // endregion

    // region initial currency tests

    @Test
    fun `GIVEN initial currency not found WHEN invoke THEN returns null pair`() = runTest {
        val initialCurrency = mockCryptoCurrency()
        val otherCurrency = mockCryptoCurrency()

        val status = createCurrencyStatus(otherCurrency, fiatAmount = BigDecimal("100"))
        val accountStatus = createCryptoPortfolioAccountStatus(listOf(status))
        setupSupplier(listOf(accountStatus))
        setupAvailability(linkedMapOf(otherCurrency to true))

        val (from, to) = resolver.invoke(
            userWalletId,
            initialCryptoCurrency = initialCurrency,
            swapCurrencyPosition = CurrencyPosition.ANY,
            accountFlow = null,
        )

        assertThat(from).isNull()
        assertThat(to).isNull()
    }

    @Test
    fun `GIVEN initial currency available with balance WHEN invoke THEN returns it as from`() = runTest {
        val sharedId = mockk<CryptoCurrency.ID>(relaxed = true)
        val initialCurrency = mockCryptoCurrency(id = sharedId)
        val accountCurrency = mockCryptoCurrency(id = sharedId)

        val status = createCurrencyStatus(accountCurrency, fiatAmount = BigDecimal("100"))
        val accountStatus = createCryptoPortfolioAccountStatus(listOf(status))
        setupSupplier(listOf(accountStatus))
        setupAvailability(linkedMapOf(accountCurrency to true))

        val (from, to) = resolver.invoke(
            userWalletId,
            initialCryptoCurrency = initialCurrency,
            swapCurrencyPosition = CurrencyPosition.ANY,
            accountFlow = null,
        )

        assertThat(from?.status).isSameInstanceAs(status)
        assertThat(to).isNull()
    }

    @Test
    fun `GIVEN initial currency available without balance WHEN invoke THEN returns it as to and best as from`() =
        runTest {
            val sharedId = mockk<CryptoCurrency.ID>(relaxed = true)
            val initialCurrency = mockCryptoCurrency(id = sharedId)
            val accountCurrency = mockCryptoCurrency(id = sharedId)
            val otherCurrency = mockCryptoCurrency()

            val initialStatus = createCurrencyStatus(accountCurrency, fiatAmount = BigDecimal.ZERO)
            val otherStatus = createCurrencyStatus(otherCurrency, fiatAmount = BigDecimal("200"))
            val accountStatus = createCryptoPortfolioAccountStatus(listOf(initialStatus, otherStatus))
            setupSupplier(listOf(accountStatus))

            setupAvailability(linkedMapOf(accountCurrency to true, otherCurrency to true))

            val (from, to) = resolver.invoke(
                userWalletId,
                initialCryptoCurrency = initialCurrency,
                swapCurrencyPosition = CurrencyPosition.ANY,
                accountFlow = null,
            )

            assertThat(from?.status).isSameInstanceAs(otherStatus)
            assertThat(to?.status).isSameInstanceAs(initialStatus)
        }

    @Test
    fun `GIVEN initial currency available without balance and is only token WHEN invoke THEN returns it as to and from is null`() =
        runTest {
            val sharedId = mockk<CryptoCurrency.ID>(relaxed = true)
            val initialCurrency = mockCryptoCurrency(id = sharedId)
            val accountCurrency = mockCryptoCurrency(id = sharedId)

            val status = createCurrencyStatus(accountCurrency, fiatAmount = BigDecimal.ZERO)
            val accountStatus = createCryptoPortfolioAccountStatus(listOf(status))
            setupSupplier(listOf(accountStatus))
            setupAvailability(linkedMapOf(accountCurrency to true))

            val (from, to) = resolver.invoke(
                userWalletId,
                initialCryptoCurrency = initialCurrency,
                swapCurrencyPosition = CurrencyPosition.ANY,
                accountFlow = null,
            )

            assertThat(from).isNull()
            assertThat(to?.status).isSameInstanceAs(status)
        }

    @Test
    fun `GIVEN initial currency not available with balance WHEN invoke THEN returns it as from`() = runTest {
        val sharedId = mockk<CryptoCurrency.ID>(relaxed = true)
        val initialCurrency = mockCryptoCurrency(id = sharedId)
        val accountCurrency = mockCryptoCurrency(id = sharedId)

        val status = createCurrencyStatus(accountCurrency, fiatAmount = BigDecimal("100"))
        val accountStatus = createCryptoPortfolioAccountStatus(listOf(status))
        setupSupplier(listOf(accountStatus))
        setupAvailability(linkedMapOf(accountCurrency to false))

        val (from, to) = resolver.invoke(
            userWalletId,
            initialCryptoCurrency = initialCurrency,
            swapCurrencyPosition = CurrencyPosition.ANY,
            accountFlow = null,
        )

        assertThat(from?.status).isSameInstanceAs(status)
        assertThat(to).isNull()
    }

    @Test
    fun `GIVEN initial currency not available with balance and other available with higher balance WHEN invoke THEN returns initial as from`() =
        runTest {
            val sharedId = mockk<CryptoCurrency.ID>(relaxed = true)
            val initialCurrency = mockCryptoCurrency(id = sharedId)
            val accountCurrency = mockCryptoCurrency(id = sharedId)
            val otherCurrency = mockCryptoCurrency()

            val initialStatus = createCurrencyStatus(accountCurrency, fiatAmount = BigDecimal("100"))
            val otherStatus = createCurrencyStatus(otherCurrency, fiatAmount = BigDecimal("500"))
            val accountStatus = createCryptoPortfolioAccountStatus(listOf(initialStatus, otherStatus))
            setupSupplier(listOf(accountStatus))

            setupAvailability(linkedMapOf(accountCurrency to false, otherCurrency to true))

            val (from, to) = resolver.invoke(
                userWalletId,
                initialCryptoCurrency = initialCurrency,
                swapCurrencyPosition = CurrencyPosition.ANY,
                accountFlow = null,
            )

            assertThat(from?.status).isSameInstanceAs(initialStatus)
            assertThat(to).isNull()
        }

    @Test
    fun `GIVEN initial currency not available without balance and other available with balance WHEN invoke THEN returns best available as from`() =
        runTest {
            val sharedId = mockk<CryptoCurrency.ID>(relaxed = true)
            val initialCurrency = mockCryptoCurrency(id = sharedId)
            val accountCurrency = mockCryptoCurrency(id = sharedId)
            val other1 = mockCryptoCurrency()
            val other2 = mockCryptoCurrency()

            val initialStatus = createCurrencyStatus(accountCurrency, fiatAmount = null)
            val other1Status = createCurrencyStatus(other1, fiatAmount = BigDecimal("100"))
            val other2Status = createCurrencyStatus(other2, fiatAmount = BigDecimal("300"))
            val accountStatus = createCryptoPortfolioAccountStatus(
                listOf(initialStatus, other1Status, other2Status),
            )
            setupSupplier(listOf(accountStatus))

            setupAvailability(linkedMapOf(accountCurrency to false, other1 to true, other2 to true))

            val (from, to) = resolver.invoke(
                userWalletId,
                initialCryptoCurrency = initialCurrency,
                swapCurrencyPosition = CurrencyPosition.ANY,
                accountFlow = null,
            )

            assertThat(from?.status).isSameInstanceAs(other2Status)
            assertThat(to?.status).isSameInstanceAs(initialStatus)
        }

    @Test
    fun `GIVEN initial currency not available without balance and other available without balance WHEN invoke THEN returns first token as from`() =
        runTest {
            val sharedId = mockk<CryptoCurrency.ID>(relaxed = true)
            val initialCurrency = mockCryptoCurrency(id = sharedId)
            val accountCurrency = mockCryptoCurrency(id = sharedId)
            val otherCurrency = mockCryptoCurrency()

            val initialStatus = createCurrencyStatus(accountCurrency, fiatAmount = null)
            val otherStatus = createCurrencyStatus(otherCurrency, fiatAmount = BigDecimal.ZERO)
            val accountStatus = createCryptoPortfolioAccountStatus(listOf(otherStatus, initialStatus))
            setupSupplier(listOf(accountStatus))

            setupAvailability(linkedMapOf(otherCurrency to true, accountCurrency to false))

            val (from, to) = resolver.invoke(
                userWalletId,
                initialCryptoCurrency = initialCurrency,
                swapCurrencyPosition = CurrencyPosition.ANY,
                accountFlow = null,
            )

            assertThat(from?.status).isSameInstanceAs(otherStatus)
            assertThat(to?.status).isSameInstanceAs(initialStatus)
        }

    @Test
    fun `GIVEN initial currency not available without balance and no available tokens with balance WHEN invoke THEN returns best by balance as from`() =
        runTest {
            val sharedId = mockk<CryptoCurrency.ID>(relaxed = true)
            val initialCurrency = mockCryptoCurrency(id = sharedId)
            val accountCurrency = mockCryptoCurrency(id = sharedId)
            val otherCurrency = mockCryptoCurrency()

            val initialStatus = createCurrencyStatus(accountCurrency, fiatAmount = null)
            val otherStatus = createCurrencyStatus(otherCurrency, fiatAmount = BigDecimal("200"))
            val accountStatus = createCryptoPortfolioAccountStatus(listOf(initialStatus, otherStatus))
            setupSupplier(listOf(accountStatus))

            setupAvailability(linkedMapOf(accountCurrency to false, otherCurrency to false))

            val (from, to) = resolver.invoke(
                userWalletId,
                initialCryptoCurrency = initialCurrency,
                swapCurrencyPosition = CurrencyPosition.ANY,
                accountFlow = null,
            )

            assertThat(from?.status).isSameInstanceAs(otherStatus)
            assertThat(to?.status).isSameInstanceAs(initialStatus)
        }

    @Test
    fun `GIVEN initial currency not available without balance and no available tokens without balance WHEN invoke THEN returns first token as from`() =
        runTest {
            val sharedId = mockk<CryptoCurrency.ID>(relaxed = true)
            val initialCurrency = mockCryptoCurrency(id = sharedId)
            val accountCurrency = mockCryptoCurrency(id = sharedId)
            val otherCurrency = mockCryptoCurrency()

            val initialStatus = createCurrencyStatus(accountCurrency, fiatAmount = null)
            val otherStatus = createCurrencyStatus(otherCurrency, fiatAmount = BigDecimal.ZERO)
            val accountStatus = createCryptoPortfolioAccountStatus(listOf(otherStatus, initialStatus))
            setupSupplier(listOf(accountStatus))

            setupAvailability(linkedMapOf(otherCurrency to false, accountCurrency to false))

            val (from, to) = resolver.invoke(
                userWalletId,
                initialCryptoCurrency = initialCurrency,
                swapCurrencyPosition = CurrencyPosition.ANY,
                accountFlow = null,
            )

            assertThat(from?.status).isSameInstanceAs(otherStatus)
            assertThat(to?.status).isSameInstanceAs(initialStatus)
        }

    @Test
    fun `GIVEN initial currency not available without balance and is only token WHEN invoke THEN returns it as to and from is null`() =
        runTest {
            val sharedId = mockk<CryptoCurrency.ID>(relaxed = true)
            val initialCurrency = mockCryptoCurrency(id = sharedId)
            val accountCurrency = mockCryptoCurrency(id = sharedId)

            val status = createCurrencyStatus(accountCurrency, fiatAmount = null)
            val accountStatus = createCryptoPortfolioAccountStatus(listOf(status))
            setupSupplier(listOf(accountStatus))
            setupAvailability(linkedMapOf(accountCurrency to false))

            val (from, to) = resolver.invoke(
                userWalletId,
                initialCryptoCurrency = initialCurrency,
                swapCurrencyPosition = CurrencyPosition.ANY,
                accountFlow = null,
            )

            assertThat(from).isNull()
            assertThat(to?.status).isSameInstanceAs(status)
        }

    @Test
    fun `GIVEN initial from second account without balance and same token in main with balance WHEN invoke THEN does not pick same token as from`() =
        runTest {
            val sharedNetworkId = "ethereum"
            val sharedContractAddress = "0xUSDT"

            // Same token (same network + contract), different ids (simulates different derivations)
            val idInSecondary = mockCurrencyId(sharedNetworkId, sharedContractAddress)
            val idInMain = mockCurrencyId(sharedNetworkId, sharedContractAddress)
            val initialCurrency = mockCryptoCurrency(id = idInSecondary)
            val usdtInSecondary = mockCryptoCurrency(id = idInSecondary)
            val usdtInMain = mockCryptoCurrency(id = idInMain)

            val statusInSecondary = createCurrencyStatus(usdtInSecondary, fiatAmount = null)
            val statusInMain = createCurrencyStatus(usdtInMain, fiatAmount = BigDecimal("1000"))

            val accountStatus = createCryptoPortfolioAccountStatus(listOf(statusInMain, statusInSecondary))
            setupSupplier(listOf(accountStatus))

            setupAvailability(linkedMapOf(usdtInMain to true, usdtInSecondary to true))

            val (from, to) = resolver.invoke(
                userWalletId,
                initialCryptoCurrency = initialCurrency,
                swapCurrencyPosition = CurrencyPosition.ANY,
                accountFlow = null,
            )

            // Selected goes to TO; FROM must not be the same token from another account
            assertThat(from).isNull()
            assertThat(to?.status).isSameInstanceAs(statusInSecondary)
        }

    @Test
    fun `GIVEN initial from second account with balance WHEN invoke THEN returns it as from`() = runTest {
        val idInSecondary = mockCurrencyId("ethereum", "0xUSDT")
        val initialCurrency = mockCryptoCurrency(id = idInSecondary)
        val usdtInSecondary = mockCryptoCurrency(id = idInSecondary)
        val otherCurrency = mockCryptoCurrency()

        val statusInSecondary = createCurrencyStatus(usdtInSecondary, fiatAmount = BigDecimal("200"))
        val otherStatus = createCurrencyStatus(otherCurrency, fiatAmount = BigDecimal("500"))

        val accountStatus = createCryptoPortfolioAccountStatus(listOf(otherStatus, statusInSecondary))
        setupSupplier(listOf(accountStatus))

        setupAvailability(linkedMapOf(otherCurrency to true, usdtInSecondary to true))

        val (from, to) = resolver.invoke(
            userWalletId,
            initialCryptoCurrency = initialCurrency,
            swapCurrencyPosition = CurrencyPosition.ANY,
            accountFlow = null,
        )

        assertThat(from?.status).isSameInstanceAs(statusInSecondary)
        assertThat(to).isNull()
    }

    @Test
    fun `GIVEN initial in secondary account placed in TO WHEN invoke THEN FROM is picked only from same account`() =
        runTest {
            // Main account has a high-balance available currency.
            val mainOnlyCurrency = mockCryptoCurrency()
            val mainStatus = createCurrencyStatus(mainOnlyCurrency, fiatAmount = BigDecimal("10000"))
            val mainAccount = createCryptoPortfolioAccountStatus(
                currencies = listOf(mainStatus),
                derivationIndexValue = 0,
            )

            // Secondary account holds the initial currency (available, zero balance → TO)
            // plus another available currency with balance.
            val initialId = mockCurrencyId("ethereum", "0xUSDT")
            val initialCurrency = mockCryptoCurrency(id = initialId)
            val initialInSecondary = mockCryptoCurrency(id = initialId)
            val secondaryCompanion = mockCryptoCurrency()

            val initialStatus = createCurrencyStatus(initialInSecondary, fiatAmount = BigDecimal.ZERO)
            val secondaryStatus = createCurrencyStatus(secondaryCompanion, fiatAmount = BigDecimal("50"))

            val secondaryAccount = createCryptoPortfolioAccountStatus(
                currencies = listOf(initialStatus, secondaryStatus),
                derivationIndexValue = 1,
            )

            setupSupplier(listOf(mainAccount, secondaryAccount))

            setupAvailability(linkedMapOf(mainOnlyCurrency to true))
            setupAvailability(linkedMapOf(initialInSecondary to true, secondaryCompanion to true))

            val (from, to) = resolver.invoke(
                userWalletId,
                initialCryptoCurrency = initialCurrency,
                swapCurrencyPosition = CurrencyPosition.ANY,
                accountFlow = null,
            )

            // FROM must come from secondary account only — never the main account's high-balance currency.
            assertThat(from?.status).isSameInstanceAs(secondaryStatus)
            assertThat(to?.status).isSameInstanceAs(initialStatus)
        }

    @Test
    fun `GIVEN initial in secondary account is only token in that account WHEN invoke THEN FROM is null`() =
        runTest {
            // Main account has candidates that must NOT be picked as FROM.
            val mainOnlyCurrency = mockCryptoCurrency()
            val mainStatus = createCurrencyStatus(mainOnlyCurrency, fiatAmount = BigDecimal("500"))
            val mainAccount = createCryptoPortfolioAccountStatus(
                currencies = listOf(mainStatus),
                derivationIndexValue = 0,
            )

            // Secondary account has only the initial currency (available, no balance → TO).
            val initialId = mockCurrencyId("ethereum", "0xUSDT")
            val initialCurrency = mockCryptoCurrency(id = initialId)
            val initialInSecondary = mockCryptoCurrency(id = initialId)

            val initialStatus = createCurrencyStatus(initialInSecondary, fiatAmount = BigDecimal.ZERO)
            val secondaryAccount = createCryptoPortfolioAccountStatus(
                currencies = listOf(initialStatus),
                derivationIndexValue = 1,
            )

            setupSupplier(listOf(mainAccount, secondaryAccount))

            setupAvailability(linkedMapOf(mainOnlyCurrency to true))
            setupAvailability(linkedMapOf(initialInSecondary to true))

            val (from, to) = resolver.invoke(
                userWalletId,
                initialCryptoCurrency = initialCurrency,
                swapCurrencyPosition = CurrencyPosition.ANY,
                accountFlow = null,
            )

            // Secondary account has no other candidates; FROM must be null, not pulled from main.
            assertThat(from).isNull()
            assertThat(to?.status).isSameInstanceAs(initialStatus)
        }

    // endregion

    // region currency position FROM

    @Test
    fun `GIVEN position FROM and available with balance WHEN invoke THEN returns selected as from`() = runTest {
        val sharedId = mockk<CryptoCurrency.ID>(relaxed = true)
        val initialCurrency = mockCryptoCurrency(id = sharedId)
        val accountCurrency = mockCryptoCurrency(id = sharedId)

        val status = createCurrencyStatus(accountCurrency, fiatAmount = BigDecimal("100"))
        val accountStatus = createCryptoPortfolioAccountStatus(listOf(status))
        setupSupplier(listOf(accountStatus))
        setupAvailability(linkedMapOf(accountCurrency to true))

        val (from, to) = resolver.invoke(
            userWalletId,
            initialCryptoCurrency = initialCurrency,
            swapCurrencyPosition = CurrencyPosition.FROM,
            accountFlow = null,
        )

        assertThat(from?.status).isSameInstanceAs(status)
        assertThat(to).isNull()
    }

    @Test
    fun `GIVEN position FROM and not available without balance WHEN invoke THEN still returns selected as from`() =
        runTest {
            val sharedId = mockk<CryptoCurrency.ID>(relaxed = true)
            val initialCurrency = mockCryptoCurrency(id = sharedId)
            val accountCurrency = mockCryptoCurrency(id = sharedId)

            val status = createCurrencyStatus(accountCurrency, fiatAmount = null)
            val accountStatus = createCryptoPortfolioAccountStatus(listOf(status))
            setupSupplier(listOf(accountStatus))
            setupAvailability(linkedMapOf(accountCurrency to false))

            val (from, to) = resolver.invoke(
                userWalletId,
                initialCryptoCurrency = initialCurrency,
                swapCurrencyPosition = CurrencyPosition.FROM,
                accountFlow = null,
            )

            assertThat(from?.status).isSameInstanceAs(status)
            assertThat(to).isNull()
        }

    // endregion

    // region currency position TO

    @Test
    fun `GIVEN position TO and available with balance WHEN invoke THEN returns selected as to`() = runTest {
        val sharedId = mockk<CryptoCurrency.ID>(relaxed = true)
        val initialCurrency = mockCryptoCurrency(id = sharedId)
        val accountCurrency = mockCryptoCurrency(id = sharedId)

        val status = createCurrencyStatus(accountCurrency, fiatAmount = BigDecimal("100"))
        val accountStatus = createCryptoPortfolioAccountStatus(listOf(status))
        setupSupplier(listOf(accountStatus))
        setupAvailability(linkedMapOf(accountCurrency to true))

        val (from, to) = resolver.invoke(
            userWalletId,
            initialCryptoCurrency = initialCurrency,
            swapCurrencyPosition = CurrencyPosition.TO,
            accountFlow = null,
        )

        assertThat(from).isNull()
        assertThat(to?.status).isSameInstanceAs(status)
    }

    @Test
    fun `GIVEN position TO and not available without balance WHEN invoke THEN still returns selected as to`() =
        runTest {
            val sharedId = mockk<CryptoCurrency.ID>(relaxed = true)
            val initialCurrency = mockCryptoCurrency(id = sharedId)
            val accountCurrency = mockCryptoCurrency(id = sharedId)

            val status = createCurrencyStatus(accountCurrency, fiatAmount = null)
            val accountStatus = createCryptoPortfolioAccountStatus(listOf(status))
            setupSupplier(listOf(accountStatus))
            setupAvailability(linkedMapOf(accountCurrency to false))

            val (from, to) = resolver.invoke(
                userWalletId,
                initialCryptoCurrency = initialCurrency,
                swapCurrencyPosition = CurrencyPosition.TO,
                accountFlow = null,
            )

            assertThat(from).isNull()
            assertThat(to?.status).isSameInstanceAs(status)
        }

    // endregion

    // region multi-account balance selection (no initial currency)

    @Test
    fun `GIVEN two accounts where secondary has higher balance WHEN no initial currency THEN picks token from secondary account`() =
        runTest {
            // Main account: currency with low balance.
            val mainCurrency = mockCryptoCurrency()
            val mainStatus = createCurrencyStatus(mainCurrency, fiatAmount = BigDecimal("10"))
            val mainAccount = createCryptoPortfolioAccountStatus(
                currencies = listOf(mainStatus),
                derivationIndexValue = 0,
            )

            // Secondary account: currency with higher balance.
            val secondaryCurrency = mockCryptoCurrency()
            val secondaryStatus = createCurrencyStatus(secondaryCurrency, fiatAmount = BigDecimal("500"))
            val secondaryAccount = createCryptoPortfolioAccountStatus(
                currencies = listOf(secondaryStatus),
                derivationIndexValue = 1,
            )

            setupSupplier(listOf(mainAccount, secondaryAccount))
            setupAvailability(linkedMapOf(mainCurrency to true))
            setupAvailability(linkedMapOf(secondaryCurrency to true))

            val (from, to) = resolver.invoke(
                userWalletId,
                initialCryptoCurrency = null,
                swapCurrencyPosition = CurrencyPosition.ANY,
                accountFlow = null,
            )

            // Global max-balance candidate lives in the secondary account.
            assertThat(from?.status).isSameInstanceAs(secondaryStatus)
            assertThat(to).isNull()
        }

    @Test
    fun `GIVEN two accounts each with several currencies where highest fiat token is in account 2 WHEN no initial currency THEN that token wins`() =
        runTest {
            val c1 = mockCryptoCurrency()
            val c2 = mockCryptoCurrency()
            val c3 = mockCryptoCurrency()
            val c4 = mockCryptoCurrency()

            val s1 = createCurrencyStatus(c1, fiatAmount = BigDecimal("100"))
            val s2 = createCurrencyStatus(c2, fiatAmount = BigDecimal("200"))
            // c3 is a Token in account 2 with the highest fiat.
            val s3 = createCurrencyStatus(c3, fiatAmount = BigDecimal("999"))
            val s4 = createCurrencyStatus(c4, fiatAmount = BigDecimal("50"))

            val account1 = createCryptoPortfolioAccountStatus(
                currencies = listOf(s1, s2),
                derivationIndexValue = 0,
            )
            val account2 = createCryptoPortfolioAccountStatus(
                currencies = listOf(s4, s3),
                derivationIndexValue = 1,
            )

            setupSupplier(listOf(account1, account2))
            setupAvailability(linkedMapOf(c1 to true, c2 to true))
            setupAvailability(linkedMapOf(c4 to true, c3 to true))

            val (from, to) = resolver.invoke(
                userWalletId,
                initialCryptoCurrency = null,
                swapCurrencyPosition = CurrencyPosition.ANY,
                accountFlow = null,
            )

            assertThat(from?.status).isSameInstanceAs(s3)
            assertThat(to).isNull()
        }

    @Test
    fun `GIVEN two accounts all balances are zero or null WHEN no initial currency THEN falls back to first currency of first account`() =
        runTest {
            val c1 = mockCryptoCurrency()
            val c2 = mockCryptoCurrency()

            val s1 = createCurrencyStatus(c1, fiatAmount = BigDecimal.ZERO)
            val s2 = createCurrencyStatus(c2, fiatAmount = null)

            val account1 = createCryptoPortfolioAccountStatus(
                currencies = listOf(s1),
                derivationIndexValue = 0,
            )
            val account2 = createCryptoPortfolioAccountStatus(
                currencies = listOf(s2),
                derivationIndexValue = 1,
            )

            setupSupplier(listOf(account1, account2))
            setupAvailability(linkedMapOf(c1 to true))
            setupAvailability(linkedMapOf(c2 to true))

            val (from, to) = resolver.invoke(
                userWalletId,
                initialCryptoCurrency = null,
                swapCurrencyPosition = CurrencyPosition.ANY,
                accountFlow = null,
            )

            // cryptoPortfolioAccountsMap.entries.firstOrNull()?.value?.firstOrNull() = s1.
            assertThat(from?.status).isSameInstanceAs(s1)
            assertThat(to).isNull()
        }

    @Test
    fun `GIVEN first account is empty and second account has currencies with balance WHEN no initial currency THEN picks highest balance from second account`() =
        runTest {
            val c1 = mockCryptoCurrency()
            val c2 = mockCryptoCurrency()

            val s1 = createCurrencyStatus(c1, fiatAmount = BigDecimal("150"))
            val s2 = createCurrencyStatus(c2, fiatAmount = BigDecimal("300"))

            // account1 has no currencies at all.
            val account1 = createCryptoPortfolioAccountStatus(
                currencies = emptyList(),
                derivationIndexValue = 0,
            )
            val account2 = createCryptoPortfolioAccountStatus(
                currencies = listOf(s1, s2),
                derivationIndexValue = 1,
            )

            setupSupplier(listOf(account1, account2))
            // account1 is empty so rampStateManager is called with an empty list for it.
            coEvery { rampStateManager.availableForSwap(userWalletId, emptyList()) } returns emptyMap()
            setupAvailability(linkedMapOf(c1 to true, c2 to true))

            val (from, to) = resolver.invoke(
                userWalletId,
                initialCryptoCurrency = null,
                swapCurrencyPosition = CurrencyPosition.ANY,
                accountFlow = null,
            )

            assertThat(from?.status).isSameInstanceAs(s2)
            assertThat(to).isNull()
        }

    // endregion

    // region initial currency + CurrencyPosition.ANY going to TO, scoped to same account

    @Test
    fun `GIVEN selected zero-balance currency in account 1 goes to TO WHEN account 2 has higher-balance currency THEN FROM is picked only from account 1`() =
        runTest {
            // Account 1: the initial currency (available, zero balance → TO) + a companion.
            val initialId = mockCurrencyId("ethereum", "0xDAI")
            val initialCurrency = mockCryptoCurrency(id = initialId)
            val initialInAccount1 = mockCryptoCurrency(id = initialId)
            val companion1 = mockCryptoCurrency()

            val initialStatus = createCurrencyStatus(initialInAccount1, fiatAmount = BigDecimal.ZERO)
            val companionStatus = createCurrencyStatus(companion1, fiatAmount = BigDecimal("75"))

            val account1 = createCryptoPortfolioAccountStatus(
                currencies = listOf(initialStatus, companionStatus),
                derivationIndexValue = 0,
            )

            // Account 2: has a currency with much higher balance that must NOT be chosen as FROM.
            val highBalanceCurrency = mockCryptoCurrency()
            val highBalanceStatus = createCurrencyStatus(highBalanceCurrency, fiatAmount = BigDecimal("9999"))
            val account2 = createCryptoPortfolioAccountStatus(
                currencies = listOf(highBalanceStatus),
                derivationIndexValue = 1,
            )

            setupSupplier(listOf(account1, account2))
            setupAvailability(linkedMapOf(initialInAccount1 to true, companion1 to true))
            setupAvailability(linkedMapOf(highBalanceCurrency to true))

            val (from, to) = resolver.invoke(
                userWalletId,
                initialCryptoCurrency = initialCurrency,
                swapCurrencyPosition = CurrencyPosition.ANY,
                accountFlow = null,
            )

            // FROM must be from account1, never the high-balance token from account2.
            assertThat(from?.status).isSameInstanceAs(companionStatus)
            assertThat(to?.status).isSameInstanceAs(initialStatus)
        }

    @Test
    fun `GIVEN selected zero-balance currency goes to TO WHEN same account has multiple currencies THEN FROM is the highest-balance one within same account`() =
        runTest {
            val initialId = mockCurrencyId("solana", "")
            val initialCurrency = mockCryptoCurrency(id = initialId)
            val initialInAccount = mockCryptoCurrency(id = initialId)

            val lowBalance = mockCryptoCurrency()
            val midBalance = mockCryptoCurrency()
            val highBalance = mockCryptoCurrency()

            val initialStatus = createCurrencyStatus(initialInAccount, fiatAmount = BigDecimal.ZERO)
            val lowStatus = createCurrencyStatus(lowBalance, fiatAmount = BigDecimal("10"))
            val midStatus = createCurrencyStatus(midBalance, fiatAmount = BigDecimal("100"))
            val highStatus = createCurrencyStatus(highBalance, fiatAmount = BigDecimal("500"))

            val account1 = createCryptoPortfolioAccountStatus(
                currencies = listOf(initialStatus, lowStatus, midStatus, highStatus),
                derivationIndexValue = 0,
            )

            // Account 2 has an even higher balance that must NOT be picked.
            val outsiderCurrency = mockCryptoCurrency()
            val outsiderStatus = createCurrencyStatus(outsiderCurrency, fiatAmount = BigDecimal("10000"))
            val account2 = createCryptoPortfolioAccountStatus(
                currencies = listOf(outsiderStatus),
                derivationIndexValue = 1,
            )

            setupSupplier(listOf(account1, account2))
            setupAvailability(
                linkedMapOf(
                    initialInAccount to true,
                    lowBalance to true,
                    midBalance to true,
                    highBalance to true
                )
            )
            setupAvailability(linkedMapOf(outsiderCurrency to true))

            val (from, to) = resolver.invoke(
                userWalletId,
                initialCryptoCurrency = initialCurrency,
                swapCurrencyPosition = CurrencyPosition.ANY,
                accountFlow = null,
            )

            // FROM must be the highest-balance token within account 1 only.
            assertThat(from?.status).isSameInstanceAs(highStatus)
            assertThat(to?.status).isSameInstanceAs(initialStatus)
        }

    // endregion

    // region isSameTokenAs dedupe across accounts

    @Test
    fun `GIVEN same token in two accounts where selected is in account 1 WHEN going to TO THEN duplicate in account 2 is not considered and FROM is other account 1 currency`() =
        runTest {
            val sharedNetworkId = "polygon"
            val sharedContract = "0xUSDC"

            // Same token in two accounts (different IDs due to different derivations).
            val idInAccount1 = mockCurrencyId(sharedNetworkId, sharedContract)
            val idInAccount2 = mockCurrencyId(sharedNetworkId, sharedContract)

            val initialCurrency = mockCryptoCurrency(id = idInAccount1)
            val usdcInAccount1 = mockCryptoCurrency(id = idInAccount1)
            val usdcInAccount2 = mockCryptoCurrency(id = idInAccount2)

            // Account 1 also has a distinct companion currency.
            val account1Companion = mockCryptoCurrency()

            val initialStatus = createCurrencyStatus(usdcInAccount1, fiatAmount = BigDecimal.ZERO)
            val companionStatus = createCurrencyStatus(account1Companion, fiatAmount = BigDecimal("200"))

            val account1 = createCryptoPortfolioAccountStatus(
                currencies = listOf(initialStatus, companionStatus),
                derivationIndexValue = 0,
            )

            // Account 2 has the duplicate token with a large balance — must NOT be picked.
            val duplicateStatus = createCurrencyStatus(usdcInAccount2, fiatAmount = BigDecimal("5000"))
            val account2 = createCryptoPortfolioAccountStatus(
                currencies = listOf(duplicateStatus),
                derivationIndexValue = 1,
            )

            setupSupplier(listOf(account1, account2))
            setupAvailability(linkedMapOf(usdcInAccount1 to true, account1Companion to true))
            setupAvailability(linkedMapOf(usdcInAccount2 to true))

            val (from, to) = resolver.invoke(
                userWalletId,
                initialCryptoCurrency = initialCurrency,
                swapCurrencyPosition = CurrencyPosition.ANY,
                accountFlow = null,
            )

            // FROM must be the account1 companion (scoped to account1, duplicate in account2 excluded).
            assertThat(from?.status).isSameInstanceAs(companionStatus)
            assertThat(to?.status).isSameInstanceAs(initialStatus)
        }

    // endregion

    // region explicit TO currency

    @Test
    fun `GIVEN explicit TO currency present in portfolio WHEN invoke with position FROM THEN it is placed as TO`() =
        runTest {
            val fromId = mockk<CryptoCurrency.ID>(relaxed = true)
            val initialFrom = mockCryptoCurrency(id = fromId)
            val accountFrom = mockCryptoCurrency(id = fromId)

            // Same token (network + contract), different id instance from the passed one.
            val accountTo = mockCryptoCurrency(id = mockCurrencyId("ethereum", "0xUSDT"))
            val explicitTo = mockCryptoCurrency(id = mockCurrencyId("ethereum", "0xUSDT"))

            val fromStatus = createCurrencyStatus(accountFrom, fiatAmount = BigDecimal("100"))
            val toStatus = createCurrencyStatus(accountTo, fiatAmount = BigDecimal("50"))
            val accountStatus = createCryptoPortfolioAccountStatus(listOf(fromStatus, toStatus))
            setupSupplier(listOf(accountStatus))
            setupAvailability(linkedMapOf(accountFrom to true, accountTo to true))

            val (from, to) = resolver.invoke(
                userWalletId,
                initialCryptoCurrency = initialFrom,
                swapCurrencyPosition = CurrencyPosition.FROM,
                accountFlow = null,
                initialToCryptoCurrency = explicitTo,
            )

            assertThat(from?.status).isSameInstanceAs(fromStatus)
            assertThat(to?.status).isSameInstanceAs(toStatus)
        }

    @Test
    fun `GIVEN explicit TO currency not present in portfolio WHEN invoke THEN TO stays null`() = runTest {
        val fromId = mockk<CryptoCurrency.ID>(relaxed = true)
        val initialFrom = mockCryptoCurrency(id = fromId)
        val accountFrom = mockCryptoCurrency(id = fromId)

        val explicitTo = mockCryptoCurrency(id = mockCurrencyId("ethereum", "0xNOT_IN_WALLET"))

        val fromStatus = createCurrencyStatus(accountFrom, fiatAmount = BigDecimal("100"))
        val accountStatus = createCryptoPortfolioAccountStatus(listOf(fromStatus))
        setupSupplier(listOf(accountStatus))
        setupAvailability(linkedMapOf(accountFrom to true))

        val (from, to) = resolver.invoke(
            userWalletId,
            initialCryptoCurrency = initialFrom,
            swapCurrencyPosition = CurrencyPosition.FROM,
            accountFlow = null,
            initialToCryptoCurrency = explicitTo,
        )

        assertThat(from?.status).isSameInstanceAs(fromStatus)
        assertThat(to).isNull()
    }

    @Test
    fun `GIVEN explicit TO currency is the same token as FROM WHEN invoke THEN TO stays null`() = runTest {
        val sharedId = mockCurrencyId("ethereum", "0xUSDT")
        val initialFrom = mockCryptoCurrency(id = sharedId)
        val accountFrom = mockCryptoCurrency(id = sharedId)
        // Passed TO is the same token as FROM (different id instance, same network + contract).
        val explicitTo = mockCryptoCurrency(id = mockCurrencyId("ethereum", "0xUSDT"))

        val fromStatus = createCurrencyStatus(accountFrom, fiatAmount = BigDecimal("100"))
        val accountStatus = createCryptoPortfolioAccountStatus(listOf(fromStatus))
        setupSupplier(listOf(accountStatus))
        setupAvailability(linkedMapOf(accountFrom to true))

        val (from, to) = resolver.invoke(
            userWalletId,
            initialCryptoCurrency = initialFrom,
            swapCurrencyPosition = CurrencyPosition.FROM,
            accountFlow = null,
            initialToCryptoCurrency = explicitTo,
        )

        assertThat(from?.status).isSameInstanceAs(fromStatus)
        assertThat(to).isNull()
    }

    @Test
    fun `GIVEN TO slot already filled by position TO WHEN explicit TO provided THEN explicit TO is ignored`() =
        runTest {
            val sharedId = mockk<CryptoCurrency.ID>(relaxed = true)
            val initialCurrency = mockCryptoCurrency(id = sharedId)
            val accountCurrency = mockCryptoCurrency(id = sharedId)

            // A different token that exists in the portfolio and would match the explicit TO.
            val otherTo = mockCryptoCurrency(id = mockCurrencyId("ethereum", "0xUSDT"))
            val explicitTo = mockCryptoCurrency(id = mockCurrencyId("ethereum", "0xUSDT"))

            val status = createCurrencyStatus(accountCurrency, fiatAmount = BigDecimal("100"))
            val otherStatus = createCurrencyStatus(otherTo, fiatAmount = BigDecimal("50"))
            val accountStatus = createCryptoPortfolioAccountStatus(listOf(status, otherStatus))
            setupSupplier(listOf(accountStatus))
            setupAvailability(linkedMapOf(accountCurrency to true, otherTo to true))

            val (from, to) = resolver.invoke(
                userWalletId,
                initialCryptoCurrency = initialCurrency,
                swapCurrencyPosition = CurrencyPosition.TO,
                accountFlow = null,
                initialToCryptoCurrency = explicitTo,
            )

            // Position TO already placed the selected currency in TO; explicit TO must not override it.
            assertThat(from).isNull()
            assertThat(to?.status).isSameInstanceAs(status)
        }

    @Test
    fun `GIVEN explicit TO currency exists in multiple accounts WHEN invoke THEN instance from FROM account is used`() =
        runTest {
            // FROM lives in account 1.
            val fromId = mockk<CryptoCurrency.ID>(relaxed = true)
            val initialFrom = mockCryptoCurrency(id = fromId)
            val accountFrom = mockCryptoCurrency(id = fromId)

            // Same TO token present in both accounts (different id instances).
            val toInAccount1 = mockCryptoCurrency(id = mockCurrencyId("ethereum", "0xUSDT"))
            val toInAccount2 = mockCryptoCurrency(id = mockCurrencyId("ethereum", "0xUSDT"))
            val explicitTo = mockCryptoCurrency(id = mockCurrencyId("ethereum", "0xUSDT"))

            val fromStatus = createCurrencyStatus(accountFrom, fiatAmount = BigDecimal("100"))
            val toInAccount1Status = createCurrencyStatus(toInAccount1, fiatAmount = BigDecimal("10"))
            val toInAccount2Status = createCurrencyStatus(toInAccount2, fiatAmount = BigDecimal("5000"))

            val account1 = createCryptoPortfolioAccountStatus(
                currencies = listOf(fromStatus, toInAccount1Status),
                derivationIndexValue = 0,
            )
            val account2 = createCryptoPortfolioAccountStatus(
                currencies = listOf(toInAccount2Status),
                derivationIndexValue = 1,
            )
            setupSupplier(listOf(account1, account2))
            setupAvailability(linkedMapOf(accountFrom to true, toInAccount1 to true))
            setupAvailability(linkedMapOf(toInAccount2 to true))

            val (from, to) = resolver.invoke(
                userWalletId,
                initialCryptoCurrency = initialFrom,
                swapCurrencyPosition = CurrencyPosition.FROM,
                accountFlow = null,
                initialToCryptoCurrency = explicitTo,
            )

            // TO must be the instance from the FROM account, not the higher-balance duplicate in account 2.
            assertThat(from?.status).isSameInstanceAs(fromStatus)
            assertThat(to?.status).isSameInstanceAs(toInAccount1Status)
        }

    @Test
    fun `GIVEN an exact id match in another account WHEN invoke THEN it wins over the FROM account instance`() =
        runTest {
            // Arrange
            val fromId = mockCurrencyId("ethereum", "0xDAI")
            val initialFrom = mockCryptoCurrency(id = fromId)
            val accountFrom = mockCryptoCurrency(id = fromId)

            // The caller passes the very instance held by account 2; account 1 only holds the same token.
            val exactToId = mockCurrencyId("ethereum", "0xUSDT")
            val explicitTo = mockCryptoCurrency(id = exactToId)
            val toInAccount2 = mockCryptoCurrency(id = exactToId)
            val toInAccount1 = mockCryptoCurrency(id = mockCurrencyId("ethereum", "0xUSDT"))

            val fromStatus = createCurrencyStatus(accountFrom, fiatAmount = BigDecimal("100"))
            val toInAccount1Status = createCurrencyStatus(toInAccount1, fiatAmount = BigDecimal("10"))
            val toInAccount2Status = createCurrencyStatus(toInAccount2, fiatAmount = BigDecimal("20"))

            setupSupplier(
                listOf(
                    createCryptoPortfolioAccountStatus(
                        currencies = listOf(fromStatus, toInAccount1Status),
                        derivationIndexValue = 0,
                    ),
                    createCryptoPortfolioAccountStatus(
                        currencies = listOf(toInAccount2Status),
                        derivationIndexValue = 1,
                    ),
                ),
            )
            setupAvailability(linkedMapOf(accountFrom to true, toInAccount1 to true))
            setupAvailability(linkedMapOf(toInAccount2 to true))

            // Act
            val (from, to) = resolver.invoke(
                userWalletId,
                initialCryptoCurrency = initialFrom,
                swapCurrencyPosition = CurrencyPosition.FROM,
                accountFlow = null,
                initialToCryptoCurrency = explicitTo,
            )

            // Assert
            assertThat(from?.status).isSameInstanceAs(fromStatus)
            assertThat(to?.status).isSameInstanceAs(toInAccount2Status)
        }

    @Test
    fun `GIVEN the same token as FROM in another account WHEN its exact id is passed THEN it becomes TO`() = runTest {
        // Arrange
        val fromId = mockCurrencyId("ethereum", "0xUSDT")
        val toId = mockCurrencyId("ethereum", "0xUSDT")
        val initialFrom = mockCryptoCurrency(id = fromId)
        val accountFrom = mockCryptoCurrency(id = fromId)
        val toInAccount2 = mockCryptoCurrency(id = toId)
        val explicitTo = mockCryptoCurrency(id = toId)

        val fromStatus = createCurrencyStatus(accountFrom, fiatAmount = BigDecimal("100"))
        val toStatus = createCurrencyStatus(toInAccount2, fiatAmount = BigDecimal("50"))

        setupSupplier(
            listOf(
                createCryptoPortfolioAccountStatus(currencies = listOf(fromStatus), derivationIndexValue = 0),
                createCryptoPortfolioAccountStatus(currencies = listOf(toStatus), derivationIndexValue = 1),
            ),
        )
        setupAvailability(linkedMapOf(accountFrom to true))
        setupAvailability(linkedMapOf(toInAccount2 to true))

        // Act
        val (from, to) = resolver.invoke(
            userWalletId,
            initialCryptoCurrency = initialFrom,
            swapCurrencyPosition = CurrencyPosition.FROM,
            accountFlow = null,
            initialToCryptoCurrency = explicitTo,
        )

        // Assert
        assertThat(from?.status).isSameInstanceAs(fromStatus)
        assertThat(to?.status).isSameInstanceAs(toStatus)
    }

    @Test
    fun `GIVEN no exact id match WHEN invoke THEN the soft comparison still resolves TO`() = runTest {
        // Arrange
        val fromId = mockCurrencyId("ethereum", "0xDAI")
        val initialFrom = mockCryptoCurrency(id = fromId)
        val accountFrom = mockCryptoCurrency(id = fromId)
        val accountTo = mockCryptoCurrency(id = mockCurrencyId("ethereum", "0xUSDT"))
        val explicitTo = mockCryptoCurrency(id = mockCurrencyId("ethereum", "0xUSDT"))

        val fromStatus = createCurrencyStatus(accountFrom, fiatAmount = BigDecimal("100"))
        val toStatus = createCurrencyStatus(accountTo, fiatAmount = BigDecimal("50"))
        setupSupplier(listOf(createCryptoPortfolioAccountStatus(listOf(fromStatus, toStatus))))
        setupAvailability(linkedMapOf(accountFrom to true, accountTo to true))

        // Act
        val (_, to) = resolver.invoke(
            userWalletId,
            initialCryptoCurrency = initialFrom,
            swapCurrencyPosition = CurrencyPosition.FROM,
            accountFlow = null,
            initialToCryptoCurrency = explicitTo,
        )

        // Assert
        assertThat(to?.status).isSameInstanceAs(toStatus)
    }

    @Test
    fun `GIVEN the explicit TO id is the FROM slot itself WHEN invoke THEN TO stays null`() = runTest {
        // Arrange - the caller passes back the very instance that ends up in FROM, so an exact id match would
        // resolve TO to the FROM slot and offer a swap of a token into itself.
        val fromId = mockCurrencyId("ethereum", "0xUSDT")
        val initialFrom = mockCryptoCurrency(id = fromId)
        val accountFrom = mockCryptoCurrency(id = fromId)
        val explicitTo = mockCryptoCurrency(id = fromId)

        val fromStatus = createCurrencyStatus(accountFrom, fiatAmount = BigDecimal("100"))
        setupSupplier(listOf(createCryptoPortfolioAccountStatus(listOf(fromStatus))))
        setupAvailability(linkedMapOf(accountFrom to true))

        // Act
        val (from, to) = resolver.invoke(
            userWalletId,
            initialCryptoCurrency = initialFrom,
            swapCurrencyPosition = CurrencyPosition.FROM,
            accountFlow = null,
            initialToCryptoCurrency = explicitTo,
        )

        // Assert
        assertThat(from?.status).isSameInstanceAs(fromStatus)
        assertThat(to).isNull()
    }

    // endregion

    // region account top-up FROM auto-fill priority

    @Test
    fun `GIVEN topup and wallet holds account currency funded WHEN resolve THEN that token is FROM`() = runTest {
        val usdcPolygonId = mockCurrencyId(rawNetworkId = "polygon", contractAddress = "0xUSDC")
        val usdcPolygonInWallet = mockCryptoCurrency(id = usdcPolygonId)
        val usdcPolygonInAccount = mockCryptoCurrency(
            id = mockCurrencyId(rawNetworkId = "polygon", contractAddress = "0xUSDC"),
        )
        val btc = mockCryptoCurrency()

        // Small, but funded, balance for the account's own currency; a much richer BTC alongside it.
        val usdcPolygonStatus = createCurrencyStatus(usdcPolygonInWallet, fiatAmount = BigDecimal("5"))
        val btcStatus = createCurrencyStatus(btc, fiatAmount = BigDecimal("1000"))
        val accountStatus = createCryptoPortfolioAccountStatus(listOf(usdcPolygonStatus, btcStatus))
        setupSupplier(listOf(accountStatus))
        setupAvailability(linkedMapOf(usdcPolygonInWallet to true, btc to true))

        val accountUnderlyingStatus = createCurrencyStatus(usdcPolygonInAccount, fiatAmount = BigDecimal.ZERO)
        coEvery { accountUnderlyingCurrencies.get(userWalletId) } returns listOf(accountUnderlyingStatus)

        val (from, _) = resolver.invoke(
            userWalletId,
            initialCryptoCurrency = null,
            swapCurrencyPosition = CurrencyPosition.ANY,
            accountFlow = AccountFlow.TopUp,
        )

        // Prefers the account's own currency (becomes a transfer), not the richer BTC.
        assertThat(from?.status).isSameInstanceAs(usdcPolygonStatus)
    }

    @Test
    fun `GIVEN topup and account currency has zero balance WHEN resolve THEN most-funded wallet token is FROM`() =
        runTest {
            val usdcPolygonId = mockCurrencyId(rawNetworkId = "polygon", contractAddress = "0xUSDC")
            val usdcPolygonInWallet = mockCryptoCurrency(id = usdcPolygonId)
            val usdcPolygonInAccount = mockCryptoCurrency(
                id = mockCurrencyId(rawNetworkId = "polygon", contractAddress = "0xUSDC"),
            )
            val btc = mockCryptoCurrency()

            // Account's own currency in the wallet has zero balance; BTC is the most-funded wallet token.
            val usdcPolygonStatus = createCurrencyStatus(
                currency = usdcPolygonInWallet,
                fiatAmount = BigDecimal.ZERO,
                amount = BigDecimal.ZERO,
            )
            val btcStatus = createCurrencyStatus(btc, fiatAmount = BigDecimal("1000"))
            val accountStatus = createCryptoPortfolioAccountStatus(listOf(usdcPolygonStatus, btcStatus))
            setupSupplier(listOf(accountStatus))
            setupAvailability(linkedMapOf(usdcPolygonInWallet to true, btc to true))

            val accountUnderlyingStatus = createCurrencyStatus(usdcPolygonInAccount, fiatAmount = BigDecimal.ZERO)
            coEvery { accountUnderlyingCurrencies.get(userWalletId) } returns listOf(accountUnderlyingStatus)

            val (from, _) = resolver.invoke(
                userWalletId,
                initialCryptoCurrency = null,
                swapCurrencyPosition = CurrencyPosition.ANY,
                accountFlow = AccountFlow.TopUp,
            )

            assertThat(from?.status).isSameInstanceAs(btcStatus)
        }

    @Test
    fun `GIVEN topup and account currency funded without quote WHEN resolve THEN that token is FROM`() = runTest {
        // Arrange
        val usdcPolygonId = mockCurrencyId(rawNetworkId = "polygon", contractAddress = "0xUSDC")
        val usdcPolygonInWallet = mockCryptoCurrency(id = usdcPolygonId)
        val usdcPolygonInAccount = mockCryptoCurrency(
            id = mockCurrencyId(rawNetworkId = "polygon", contractAddress = "0xUSDC"),
        )
        val btc = mockCryptoCurrency()

        // The quote for the account's own currency has not arrived, so it reports no fiat value at all.
        val usdcPolygonStatus = createCurrencyStatus(
            currency = usdcPolygonInWallet,
            fiatAmount = null,
            amount = BigDecimal("3"),
        )
        val btcStatus = createCurrencyStatus(btc, fiatAmount = BigDecimal("1000"))
        val accountStatus = createCryptoPortfolioAccountStatus(listOf(usdcPolygonStatus, btcStatus))
        setupSupplier(listOf(accountStatus))
        setupAvailability(linkedMapOf(usdcPolygonInWallet to true, btc to true))

        val accountUnderlyingStatus = createCurrencyStatus(usdcPolygonInAccount, fiatAmount = BigDecimal.ZERO)
        coEvery { accountUnderlyingCurrencies.get(userWalletId) } returns listOf(accountUnderlyingStatus)

        // Act
        val (from, _) = resolver.invoke(
            userWalletId,
            initialCryptoCurrency = null,
            swapCurrencyPosition = CurrencyPosition.ANY,
            accountFlow = AccountFlow.TopUp,
        )

        // Assert
        assertThat(from?.status).isSameInstanceAs(usdcPolygonStatus)
    }

    @Test
    fun `GIVEN topup and two account currencies WHEN resolve THEN fiat value outranks a larger unquoted amount`() =
        runTest {
            // Arrange
            val usdcPolygonInWallet = mockCryptoCurrency(
                id = mockCurrencyId(rawNetworkId = "polygon", contractAddress = "0xUSDC"),
            )
            val usdtPolygonInWallet = mockCryptoCurrency(
                id = mockCurrencyId(rawNetworkId = "polygon", contractAddress = "0xUSDT"),
            )
            val usdcPolygonInAccount = mockCryptoCurrency(
                id = mockCurrencyId(rawNetworkId = "polygon", contractAddress = "0xUSDC"),
            )
            val usdtPolygonInAccount = mockCryptoCurrency(
                id = mockCurrencyId(rawNetworkId = "polygon", contractAddress = "0xUSDT"),
            )

            val usdcPolygonStatus = createCurrencyStatus(
                currency = usdcPolygonInWallet,
                fiatAmount = BigDecimal("5"),
                amount = BigDecimal("5"),
            )
            val usdtPolygonStatus = createCurrencyStatus(
                currency = usdtPolygonInWallet,
                fiatAmount = null,
                amount = BigDecimal("100"),
            )
            val accountStatus = createCryptoPortfolioAccountStatus(listOf(usdcPolygonStatus, usdtPolygonStatus))
            setupSupplier(listOf(accountStatus))
            setupAvailability(linkedMapOf(usdcPolygonInWallet to true, usdtPolygonInWallet to true))

            coEvery { accountUnderlyingCurrencies.get(userWalletId) } returns listOf(
                createCurrencyStatus(usdcPolygonInAccount, fiatAmount = BigDecimal.ZERO),
                createCurrencyStatus(usdtPolygonInAccount, fiatAmount = BigDecimal.ZERO),
            )

            // Act
            val (from, _) = resolver.invoke(
                userWalletId,
                initialCryptoCurrency = null,
                swapCurrencyPosition = CurrencyPosition.ANY,
                accountFlow = AccountFlow.TopUp,
            )

            // Assert
            assertThat(from?.status).isSameInstanceAs(usdcPolygonStatus)
        }

    @Test
    fun `GIVEN topup and account currency worth zero fiat WHEN resolve THEN that token is FROM`() = runTest {
        // Arrange
        val usdcPolygonInWallet = mockCryptoCurrency(
            id = mockCurrencyId(rawNetworkId = "polygon", contractAddress = "0xUSDC"),
        )
        val usdcPolygonInAccount = mockCryptoCurrency(
            id = mockCurrencyId(rawNetworkId = "polygon", contractAddress = "0xUSDC"),
        )
        val btc = mockCryptoCurrency()

        val usdcPolygonStatus = createCurrencyStatus(
            currency = usdcPolygonInWallet,
            fiatAmount = BigDecimal.ZERO,
            amount = BigDecimal("5"),
        )
        val btcStatus = createCurrencyStatus(btc, fiatAmount = BigDecimal("1000"))
        setupSupplier(listOf(createCryptoPortfolioAccountStatus(listOf(usdcPolygonStatus, btcStatus))))
        setupAvailability(linkedMapOf(usdcPolygonInWallet to true, btc to true))

        val accountUnderlyingStatus = createCurrencyStatus(usdcPolygonInAccount, fiatAmount = BigDecimal.ZERO)
        coEvery { accountUnderlyingCurrencies.get(userWalletId) } returns listOf(accountUnderlyingStatus)

        // Act
        val (from, _) = resolver.invoke(
            userWalletId,
            initialCryptoCurrency = null,
            swapCurrencyPosition = CurrencyPosition.ANY,
            accountFlow = AccountFlow.TopUp,
        )

        // Assert
        assertThat(from?.status).isSameInstanceAs(usdcPolygonStatus)
    }

    @Test
    fun `GIVEN topup and account currency is not swappable WHEN resolve THEN it is still FROM`() = runTest {
        // Arrange — a hood match becomes a same-wallet transfer, which needs neither a quote nor swap
        // availability, so an unavailable account currency still outranks a richer swappable token.
        val usdcPolygonInWallet = mockCryptoCurrency(
            id = mockCurrencyId(rawNetworkId = "polygon", contractAddress = "0xUSDC"),
        )
        val usdcPolygonInAccount = mockCryptoCurrency(
            id = mockCurrencyId(rawNetworkId = "polygon", contractAddress = "0xUSDC"),
        )
        val btc = mockCryptoCurrency()

        val usdcPolygonStatus = createCurrencyStatus(usdcPolygonInWallet, fiatAmount = BigDecimal("5"))
        val btcStatus = createCurrencyStatus(btc, fiatAmount = BigDecimal("1000"))
        setupSupplier(listOf(createCryptoPortfolioAccountStatus(listOf(usdcPolygonStatus, btcStatus))))
        setupAvailability(linkedMapOf(usdcPolygonInWallet to false, btc to true))

        val accountUnderlyingStatus = createCurrencyStatus(usdcPolygonInAccount, fiatAmount = BigDecimal.ZERO)
        coEvery { accountUnderlyingCurrencies.get(userWalletId) } returns listOf(accountUnderlyingStatus)

        // Act
        val (from, _) = resolver.invoke(
            userWalletId,
            initialCryptoCurrency = null,
            swapCurrencyPosition = CurrencyPosition.ANY,
            accountFlow = AccountFlow.TopUp,
        )

        // Assert
        assertThat(from?.status).isSameInstanceAs(usdcPolygonStatus)
    }

    @Test
    fun `GIVEN withdraw flow WHEN resolve THEN priority is not applied`() = runTest {
        val usdcPolygonId = mockCurrencyId(rawNetworkId = "polygon", contractAddress = "0xUSDC")
        val usdcPolygonInWallet = mockCryptoCurrency(id = usdcPolygonId)
        val usdcPolygonInAccount = mockCryptoCurrency(
            id = mockCurrencyId(rawNetworkId = "polygon", contractAddress = "0xUSDC"),
        )
        val btc = mockCryptoCurrency()

        val usdcPolygonStatus = createCurrencyStatus(usdcPolygonInWallet, fiatAmount = BigDecimal("5"))
        val btcStatus = createCurrencyStatus(btc, fiatAmount = BigDecimal("1000"))
        val accountStatus = createCryptoPortfolioAccountStatus(listOf(usdcPolygonStatus, btcStatus))
        setupSupplier(listOf(accountStatus))
        setupAvailability(linkedMapOf(usdcPolygonInWallet to true, btc to true))

        val accountUnderlyingStatus = createCurrencyStatus(usdcPolygonInAccount, fiatAmount = BigDecimal.ZERO)
        coEvery { accountUnderlyingCurrencies.get(userWalletId) } returns listOf(accountUnderlyingStatus)

        val (from, _) = resolver.invoke(
            userWalletId,
            initialCryptoCurrency = null,
            swapCurrencyPosition = CurrencyPosition.ANY,
            accountFlow = AccountFlow.Withdraw,
        )

        // AccountFlow.Withdraw is not TopUp → priority does not apply, plain most-funded selection wins.
        assertThat(from?.status).isSameInstanceAs(btcStatus)
    }

    // endregion

    // region helpers

    @Test
    fun `GIVEN top up and the account currency is not an issued network WHEN resolve THEN TO is an account token`() =
        runTest {
            // Arrange — Add funds passes the account's legacy currency into the TO slot; a multichain account
            // may not hold it at all.
            val legacyCurrency = mockCryptoCurrency()
            val legacyStatus = createCurrencyStatus(legacyCurrency, fiatAmount = BigDecimal.ZERO)
            val issuedStatus = createCurrencyStatus(mockCryptoCurrency(), fiatAmount = BigDecimal("40"))
            val walletStatus = createCurrencyStatus(mockCryptoCurrency(), fiatAmount = BigDecimal("100"))
            setupSupplier(
                listOf(
                    createPaymentAccountStatus(legacyStatus, listOf(issuedStatus)),
                    createCryptoPortfolioAccountStatus(listOf(walletStatus)),
                ),
            )
            setupAvailabilityForAnyCurrency()
            coEvery { accountUnderlyingCurrencies.get(userWalletId) } returns listOf(issuedStatus)

            // Act
            val (_, to) = resolver.invoke(
                userWalletId,
                initialCryptoCurrency = legacyCurrency,
                swapCurrencyPosition = CurrencyPosition.TO,
                accountFlow = AccountFlow.TopUp,
            )

            // Assert
            assertThat(to?.status).isSameInstanceAs(issuedStatus)
        }

    @Test
    fun `GIVEN withdraw and account issued on several networks WHEN resolve THEN most funded account token is FROM`() =
        runTest {
            // Arrange — the entry point passes the account's legacy currency, which no issued network provides.
            val legacyCurrency = mockCryptoCurrency()
            val baseCurrency = mockCryptoCurrency()
            val ethereumCurrency = mockCryptoCurrency()
            val baseStatus = createCurrencyStatus(baseCurrency, fiatAmount = BigDecimal("30"))
            val ethereumStatus = createCurrencyStatus(ethereumCurrency, fiatAmount = BigDecimal("50"))
            val legacyStatus = createCurrencyStatus(legacyCurrency, fiatAmount = BigDecimal.ZERO)
            setupSupplier(listOf(createPaymentAccountStatus(legacyStatus, listOf(baseStatus, ethereumStatus))))
            setupAvailabilityForAnyCurrency()

            // Act
            val (from, _) = resolver.invoke(
                userWalletId,
                initialCryptoCurrency = legacyCurrency,
                swapCurrencyPosition = CurrencyPosition.FROM,
                accountFlow = AccountFlow.Withdraw,
            )

            // Assert
            assertThat(from?.status).isSameInstanceAs(ethereumStatus)
        }

    @Test
    fun `GIVEN withdraw and no quotes WHEN resolve THEN the token holding the most crypto is FROM`() = runTest {
        // Arrange — without quotes every fiat amount is null, so the crypto balance decides.
        val legacyStatus = createCurrencyStatus(mockCryptoCurrency(), fiatAmount = null, amount = BigDecimal.ZERO)
        val emptyStatus = createCurrencyStatus(mockCryptoCurrency(), fiatAmount = null, amount = BigDecimal.ZERO)
        val fundedStatus = createCurrencyStatus(mockCryptoCurrency(), fiatAmount = null, amount = BigDecimal("7"))
        setupSupplier(listOf(createPaymentAccountStatus(legacyStatus, listOf(emptyStatus, fundedStatus))))
        setupAvailabilityForAnyCurrency()

        // Act
        val (from, _) = resolveWithdraw(legacyStatus.currency)

        // Assert
        assertThat(from?.status).isSameInstanceAs(fundedStatus)
    }

    @Test
    fun `GIVEN withdraw and the richest token is not swappable WHEN resolve THEN a swappable one is FROM`() = runTest {
        // Arrange — picking an unswappable token would leave the user on a dead-end screen.
        val legacyStatus = createCurrencyStatus(mockCryptoCurrency(), fiatAmount = BigDecimal.ZERO)
        val unswappableStatus = createCurrencyStatus(mockCryptoCurrency(), fiatAmount = BigDecimal("50"))
        val swappableStatus = createCurrencyStatus(mockCryptoCurrency(), fiatAmount = BigDecimal("30"))
        setupSupplier(
            listOf(createPaymentAccountStatus(legacyStatus, listOf(unswappableStatus, swappableStatus))),
        )
        setupAvailability(
            linkedMapOf(unswappableStatus.currency to false, swappableStatus.currency to true),
        )

        // Act
        val (from, _) = resolveWithdraw(legacyStatus.currency)

        // Assert
        assertThat(from?.status).isSameInstanceAs(swappableStatus)
    }

    private suspend fun resolveWithdraw(initialCryptoCurrency: CryptoCurrency) = resolver.invoke(
        userWalletId,
        initialCryptoCurrency = initialCryptoCurrency,
        swapCurrencyPosition = CurrencyPosition.FROM,
        accountFlow = AccountFlow.Withdraw,
    )

    @Test
    fun `GIVEN withdraw and a single account currency WHEN resolve THEN that currency is FROM`() = runTest {
        // Arrange — multichain off: the account exposes only its legacy currency.
        val legacyCurrency = mockCryptoCurrency()
        val legacyStatus = createCurrencyStatus(legacyCurrency, fiatAmount = BigDecimal("10"))
        setupSupplier(listOf(createPaymentAccountStatus(legacyStatus)))
        setupAvailabilityForAnyCurrency()

        // Act
        val (from, _) = resolver.invoke(
            userWalletId,
            initialCryptoCurrency = legacyCurrency,
            swapCurrencyPosition = CurrencyPosition.FROM,
            accountFlow = AccountFlow.Withdraw,
        )

        // Assert
        assertThat(from?.status).isSameInstanceAs(legacyStatus)
    }

    /** Availability stub that survives the resolver widening the currency set it asks about. */
    private fun setupAvailabilityForAnyCurrency() {
        coEvery { rampStateManager.availableForSwap(any(), any<List<CryptoCurrency>>()) } answers {
            secondArg<List<CryptoCurrency>>().associateWith { ScenarioUnavailabilityReason.None }
        }
    }

    private fun createPaymentAccountStatus(
        primaryStatus: CryptoCurrencyStatus,
        issuedNetworkStatuses: List<CryptoCurrencyStatus> = listOf(primaryStatus),
    ): AccountStatus.Payment {
        val statusValue = mockk<PaymentAccountStatusValue.Loaded>(relaxed = true) {
            every { cryptoCurrencyStatuses } returns issuedNetworkStatuses
        }
        return AccountStatus.Payment(account = Account.Payment(userWalletId), value = statusValue)
    }

    @ParameterizedTest
    @MethodSource("provideTargetAccountTopUps")
    fun `GIVEN a target account WHEN its top-up flow opens THEN it lands as TO with a portfolio FROM`(
        topUp: AccountTokenCase,
    ) = runTest {
        // Arrange
        val walletStatus = createCurrencyStatus(mockCryptoCurrency(), fiatAmount = BigDecimal("100"))
        val targetCurrency = mockAccountToken()
        val (targetStatus, expectedToStatus) = topUp.createSource(targetCurrency)
        setupSupplier(listOf(createCryptoPortfolioAccountStatus(listOf(walletStatus)), targetStatus))
        setupAvailabilityForAnyCurrency()

        // Act
        val (from, to) = resolver.invoke(
            userWalletId,
            initialCryptoCurrency = targetCurrency,
            swapCurrencyPosition = CurrencyPosition.TO,
            accountFlow = topUp.accountFlow,
        )

        // Assert
        assertThat(to?.account).isEqualTo(targetStatus.account)
        assertThat(to?.status).isEqualTo(expectedToStatus)
        assertThat(from?.status).isSameInstanceAs(walletStatus)
    }

    @ParameterizedTest
    @MethodSource("provideTargetAccountTopUps")
    fun `GIVEN a funded target token in the wallet WHEN its top-up flow opens THEN it is FROM over a richer token`(
        topUp: AccountTokenCase,
    ) = runTest {
        // Arrange
        val richStatus = createCurrencyStatus(mockCryptoCurrency(), fiatAmount = BigDecimal("500"))
        val walletUsdc = mockCryptoCurrency(id = mockCurrencyId(SOLANA_NETWORK_ID, SOLANA_USDC_MINT))
        val walletUsdcStatus = createCurrencyStatus(walletUsdc, fiatAmount = BigDecimal("50"))
        val targetCurrency = mockAccountToken(id = mockCurrencyId(SOLANA_NETWORK_ID, SOLANA_USDC_MINT))
        setupSupplier(
            listOf(
                createCryptoPortfolioAccountStatus(listOf(richStatus, walletUsdcStatus)),
                topUp.createSource(targetCurrency).first,
            ),
        )
        setupAvailabilityForAnyCurrency()

        // Act
        val (from, to) = resolver.invoke(
            userWalletId,
            initialCryptoCurrency = targetCurrency,
            swapCurrencyPosition = CurrencyPosition.TO,
            accountFlow = topUp.accountFlow,
        )

        // Assert
        assertThat(from?.status).isSameInstanceAs(walletUsdcStatus)
        assertThat(to?.currency).isSameInstanceAs(targetCurrency)
    }

    @ParameterizedTest
    @MethodSource("provideTargetAccountTopUps")
    fun `GIVEN an empty target token in the wallet WHEN its top-up flow opens THEN FROM is the most-funded token`(
        topUp: AccountTokenCase,
    ) = runTest {
        // Arrange
        val richStatus = createCurrencyStatus(mockCryptoCurrency(), fiatAmount = BigDecimal("500"))
        val walletUsdc = mockCryptoCurrency(id = mockCurrencyId(SOLANA_NETWORK_ID, SOLANA_USDC_MINT))
        val walletUsdcStatus = createCurrencyStatus(walletUsdc, fiatAmount = BigDecimal.ZERO)
        val targetCurrency = mockAccountToken(id = mockCurrencyId(SOLANA_NETWORK_ID, SOLANA_USDC_MINT))
        setupSupplier(
            listOf(
                createCryptoPortfolioAccountStatus(listOf(richStatus, walletUsdcStatus)),
                topUp.createSource(targetCurrency).first,
            ),
        )
        setupAvailabilityForAnyCurrency()

        // Act
        val (from, _) = resolver.invoke(
            userWalletId,
            initialCryptoCurrency = targetCurrency,
            swapCurrencyPosition = CurrencyPosition.TO,
            accountFlow = topUp.accountFlow,
        )

        // Assert
        assertThat(from?.status).isSameInstanceAs(richStatus)
    }

    private fun provideTargetAccountTopUps() = listOf(
        AccountTokenCase(accountFlow = AccountFlow.CollectiblesTopUp, source = "collectibles") { token ->
            val vaultStatus = createCurrencyStatus(token, fiatAmount = BigDecimal.ZERO)
            createCollectiblesAccountStatus(vaultStatus) to vaultStatus
        },
        AccountTokenCase(accountFlow = AccountFlow.MoneyTopUp, source = "money") { token -> createMoneySource(token) },
    )

    @Test
    fun `GIVEN a funded deposit token WHEN prediction top-up THEN it is FROM over a richer token`() = runTest {
        // Arrange
        val richCurrency = mockCryptoCurrency()
        val richStatus = createCurrencyStatus(richCurrency, fiatAmount = BigDecimal("500"))
        val arbitrumUsdc = mockToken(Blockchain.Arbitrum, ARBITRUM_USDC_CHECKSUM)
        val arbitrumUsdcStatus = createCurrencyStatus(arbitrumUsdc, fiatAmount = BigDecimal("50"))
        val collateral = mockCryptoCurrency()
        val collateralStatus = createCurrencyStatus(collateral, fiatAmount = BigDecimal.ZERO)
        setupSupplier(
            listOf(
                createCryptoPortfolioAccountStatus(listOf(richStatus, arbitrumUsdcStatus)),
                createPredictionAccountStatus(collateralStatus),
            ),
        )
        setupAvailabilityForAnyCurrency()
        coEvery { getPredictionDepositCurrencyStatusesUseCase(userWalletId) } returns listOf(
            createCurrencyStatus(mockToken(Blockchain.Arbitrum, ARBITRUM_USDC_CHECKSUM.lowercase()), BigDecimal.ZERO),
        )

        // Act
        val (from, to) = resolver.invoke(
            userWalletId,
            initialCryptoCurrency = collateral,
            swapCurrencyPosition = CurrencyPosition.TO,
            accountFlow = AccountFlow.PredictionTopUp,
        )

        // Assert
        assertThat(from?.status).isSameInstanceAs(arbitrumUsdcStatus)
        assertThat(to?.status).isSameInstanceAs(collateralStatus)
    }

    @Test
    fun `GIVEN no funded deposit token WHEN prediction top-up THEN FROM is the most-funded token`() = runTest {
        // Arrange
        val richCurrency = mockCryptoCurrency()
        val richStatus = createCurrencyStatus(richCurrency, fiatAmount = BigDecimal("500"))
        val arbitrumUsdc = mockToken(Blockchain.Arbitrum, ARBITRUM_USDC_CHECKSUM)
        val arbitrumUsdcStatus = createCurrencyStatus(arbitrumUsdc, fiatAmount = BigDecimal.ZERO)
        val collateral = mockCryptoCurrency()
        setupSupplier(
            listOf(
                createCryptoPortfolioAccountStatus(listOf(richStatus, arbitrumUsdcStatus)),
                createPredictionAccountStatus(createCurrencyStatus(collateral, fiatAmount = BigDecimal.ZERO)),
            ),
        )
        setupAvailabilityForAnyCurrency()
        coEvery { getPredictionDepositCurrencyStatusesUseCase(userWalletId) } returns listOf(
            createCurrencyStatus(mockToken(Blockchain.Arbitrum, ARBITRUM_USDC_CHECKSUM.lowercase()), BigDecimal.ZERO),
        )

        // Act
        val (from, _) = resolver.invoke(
            userWalletId,
            initialCryptoCurrency = collateral,
            swapCurrencyPosition = CurrencyPosition.TO,
            accountFlow = AccountFlow.PredictionTopUp,
        )

        // Assert
        assertThat(from?.status).isSameInstanceAs(richStatus)
    }

    @Test
    fun `GIVEN the prediction collateral WHEN it is the initial currency THEN it lands as TO with a portfolio FROM`() =
        runTest {
            // Arrange
            val walletCurrency = mockCryptoCurrency()
            val walletStatus = createCurrencyStatus(walletCurrency, fiatAmount = BigDecimal("100"))
            val collateral = mockCryptoCurrency()
            val collateralStatus = createCurrencyStatus(collateral, fiatAmount = BigDecimal.ZERO)
            setupSupplier(
                listOf(
                    createCryptoPortfolioAccountStatus(listOf(walletStatus)),
                    createPredictionAccountStatus(collateralStatus),
                ),
            )
            setupAvailability(linkedMapOf(walletCurrency to true))
            setupAvailability(linkedMapOf(collateral to true))

            // Act
            val (from, to) = resolver.invoke(
                userWalletId,
                initialCryptoCurrency = collateral,
                swapCurrencyPosition = CurrencyPosition.TO,
                accountFlow = null,
            )

            // Assert
            assertThat(to?.status).isSameInstanceAs(collateralStatus)
            assertThat(from?.status).isSameInstanceAs(walletStatus)
        }

    @ParameterizedTest
    @MethodSource("provideAccountTokensOutsideTheirWithdrawal")
    fun `GIVEN an account token outside its withdrawal WHEN asked for as FROM THEN it still lands as TO`(
        case: AccountTokenCase,
    ) = runTest {
        // Arrange
        val walletStatus = createCurrencyStatus(mockCryptoCurrency(), fiatAmount = BigDecimal("100"))
        val accountToken = mockAccountToken()
        val (accountStatus, accountTokenStatus) = case.createSource(accountToken)
        setupSupplier(listOf(createCryptoPortfolioAccountStatus(listOf(walletStatus)), accountStatus))
        setupAvailabilityForAnyCurrency()

        // Act
        val (from, to) = resolver.invoke(
            userWalletId,
            initialCryptoCurrency = accountToken,
            swapCurrencyPosition = CurrencyPosition.FROM,
            accountFlow = case.accountFlow,
        )

        // Assert
        assertThat(to?.status).isEqualTo(accountTokenStatus)
        assertThat(from?.status).isSameInstanceAs(walletStatus)
    }

    @ParameterizedTest
    @MethodSource("provideAccountWithdrawals")
    fun `GIVEN an account withdrawal WHEN its token is asked for as FROM THEN it lands as FROM`(
        case: AccountTokenCase,
    ) = runTest {
        // Arrange
        val walletStatus = createCurrencyStatus(mockCryptoCurrency(), fiatAmount = BigDecimal("100"))
        val accountToken = mockAccountToken()
        val (accountStatus, accountTokenStatus) = case.createSource(accountToken)
        setupSupplier(listOf(createCryptoPortfolioAccountStatus(listOf(walletStatus)), accountStatus))
        setupAvailabilityForAnyCurrency()

        // Act
        val (from, to) = resolver.invoke(
            userWalletId,
            initialCryptoCurrency = accountToken,
            swapCurrencyPosition = CurrencyPosition.FROM,
            accountFlow = case.accountFlow,
        )

        // Assert
        assertThat(from?.account).isEqualTo(accountStatus.account)
        assertThat(from?.status).isEqualTo(accountTokenStatus)
        assertThat(to).isNull()
    }

    @ParameterizedTest
    @MethodSource("provideAccountWithdrawals")
    fun `GIVEN an account withdrawal and a payment account WHEN resolved THEN FROM is its token, not the payment token`(
        case: AccountTokenCase,
    ) = runTest {
        // Arrange
        val paymentTokenStatus = createCurrencyStatus(mockCryptoCurrency(), fiatAmount = BigDecimal("500"))
        val accountToken = mockAccountToken()
        val (accountStatus, accountTokenStatus) = case.createSource(accountToken)
        setupSupplier(listOf(createPaymentAccountStatus(paymentTokenStatus), accountStatus))
        setupAvailabilityForAnyCurrency()

        // Act
        val (from, _) = resolver.invoke(
            userWalletId,
            initialCryptoCurrency = accountToken,
            swapCurrencyPosition = CurrencyPosition.FROM,
            accountFlow = case.accountFlow,
        )

        // Assert
        assertThat(from?.status).isEqualTo(accountTokenStatus)
    }

    @Test
    fun `GIVEN a money withdrawal with a recent portfolio token WHEN resolved THEN that token is TO`() = runTest {
        // Arrange
        val walletCurrency = mockCryptoCurrency()
        val walletStatus = createCurrencyStatus(walletCurrency, fiatAmount = BigDecimal("100"))
        val accountToken = mockAccountToken()
        setupSupplier(
            listOf(createCryptoPortfolioAccountStatus(listOf(walletStatus)), createMoneyAccountStatus(accountToken)),
        )
        setupAvailabilityForAnyCurrency()

        // Act
        val (from, to) = resolver.invoke(
            userWalletId,
            initialCryptoCurrency = accountToken,
            swapCurrencyPosition = CurrencyPosition.FROM,
            accountFlow = USD_MONEY_WITHDRAW,
            initialToCryptoCurrency = walletCurrency,
        )

        // Assert
        assertThat(from?.account).isEqualTo(Account.Money(userWalletId))
        assertThat(to?.status).isSameInstanceAs(walletStatus)
    }

    @ParameterizedTest
    @MethodSource("provideMoneyWithdrawSourceModels")
    fun `GIVEN USD and EUR money accounts with funds WHEN money withdrawal resolved THEN FROM is its account's token`(
        model: MoneyWithdrawSourceModel,
    ) = runTest {
        // Arrange
        val tokens = MoneyAccountCurrency.entries.associateWith { mockAccountToken() }
        setupSupplier(
            listOf(
                createMoneyAccountStatus(
                    accountCurrency = tokens.getValue(MoneyAccountCurrency.USD),
                    currency = MoneyAccountCurrency.USD,
                    cryptoAmount = model.usdBalance,
                ),
                createMoneyAccountStatus(
                    accountCurrency = tokens.getValue(MoneyAccountCurrency.EUR),
                    currency = MoneyAccountCurrency.EUR,
                    cryptoAmount = model.eurBalance,
                ),
            ),
        )
        setupAvailabilityForAnyCurrency()
        val withdrawnToken = tokens.getValue(model.withdrawn)

        // Act
        val (from, _) = resolver.invoke(
            userWalletId,
            initialCryptoCurrency = if (model.passesLegacyToken) mockAccountToken() else withdrawnToken,
            swapCurrencyPosition = CurrencyPosition.FROM,
            accountFlow = AccountFlow.MoneyWithdraw(model.withdrawn),
        )

        // Assert
        assertThat(from?.account to from?.currency)
            .isEqualTo(Account.Money(userWalletId, model.withdrawn) to withdrawnToken)
    }

    @ParameterizedTest
    @MethodSource("provideEmptyAccountWithdrawals")
    fun `GIVEN an account withdrawal WHEN its empty token is asked for in any position THEN it lands as FROM only`(
        case: AccountTokenCase,
    ) = runTest {
        // Arrange
        val walletStatus = createCurrencyStatus(mockCryptoCurrency(), fiatAmount = BigDecimal("100"))
        val accountToken = mockAccountToken()
        val (accountStatus, accountTokenStatus) = case.createSource(accountToken)
        setupSupplier(listOf(createCryptoPortfolioAccountStatus(listOf(walletStatus)), accountStatus))
        setupAvailabilityForAnyCurrency()

        // Act
        val (from, to) = resolver.invoke(
            userWalletId,
            initialCryptoCurrency = accountToken,
            swapCurrencyPosition = CurrencyPosition.ANY,
            accountFlow = case.accountFlow,
        )

        // Assert
        assertThat(from?.status).isEqualTo(accountTokenStatus)
        assertThat(to).isNull()
    }

    @Test
    fun `GIVEN a money withdrawal while the account activates WHEN opened without a currency THEN FROM stays empty`() =
        runTest {
            // Arrange
            val walletStatus = createCurrencyStatus(mockCryptoCurrency(), fiatAmount = BigDecimal("100"))
            val activatingValue = MoneyAccountStatusValue.Onboarding.Activating(
                source = StatusSource.ACTUAL,
                customerId = "customer",
                step = MoneyAccountStatusValue.Onboarding.Activating.Step.ISSUING,
            )
            setupSupplier(
                listOf(
                    createCryptoPortfolioAccountStatus(listOf(walletStatus)),
                    AccountStatus.Money(account = Account.Money(userWalletId), value = activatingValue),
                ),
            )
            setupAvailabilityForAnyCurrency()

            // Act
            val (from, to) = resolver.invoke(
                userWalletId,
                initialCryptoCurrency = null,
                swapCurrencyPosition = CurrencyPosition.FROM,
                accountFlow = USD_MONEY_WITHDRAW,
            )

            // Assert
            assertThat(from).isNull()
            assertThat(to).isNull()
        }

    private fun provideMoneyWithdrawSourceModels() = listOf(
        MoneyWithdrawSourceModel(
            withdrawn = MoneyAccountCurrency.USD,
            usdBalance = BigDecimal("100"),
            eurBalance = BigDecimal("500"),
        ),
        MoneyWithdrawSourceModel(
            withdrawn = MoneyAccountCurrency.USD,
            usdBalance = BigDecimal("500"),
            eurBalance = BigDecimal("100"),
        ),
        MoneyWithdrawSourceModel(
            withdrawn = MoneyAccountCurrency.EUR,
            usdBalance = BigDecimal("500"),
            eurBalance = BigDecimal("100"),
        ),
        MoneyWithdrawSourceModel(
            withdrawn = MoneyAccountCurrency.EUR,
            usdBalance = BigDecimal("100"),
            eurBalance = BigDecimal("500"),
        ),
        MoneyWithdrawSourceModel(
            withdrawn = MoneyAccountCurrency.USD,
            usdBalance = BigDecimal("100"),
            eurBalance = BigDecimal("500"),
            passesLegacyToken = true,
        ),
    )

    private fun provideEmptyAccountWithdrawals() = listOf(
        AccountTokenCase(accountFlow = AccountFlow.PredictionWithdraw, source = "empty prediction") { token ->
            createPredictionSource(token, fiatAmount = BigDecimal.ZERO)
        },
        AccountTokenCase(accountFlow = USD_MONEY_WITHDRAW, source = "empty money") { token ->
            createMoneySource(token)
        },
        AccountTokenCase(accountFlow = AccountFlow.CollectiblesWithdraw, source = "empty collectibles") { token ->
            createCollectiblesSource(token, fiatAmount = BigDecimal.ZERO)
        },
    )

    private fun provideAccountWithdrawals() = listOf(
        AccountTokenCase(accountFlow = AccountFlow.PredictionWithdraw, source = "prediction") { token ->
            createPredictionSource(token)
        },
        AccountTokenCase(accountFlow = USD_MONEY_WITHDRAW, source = "money") { token ->
            createMoneySource(token)
        },
        AccountTokenCase(accountFlow = AccountFlow.CollectiblesWithdraw, source = "collectibles") { token ->
            createCollectiblesSource(token)
        },
    )

    private fun provideAccountTokensOutsideTheirWithdrawal() = listOf(
        AccountTokenCase(accountFlow = null, source = "prediction") { token -> createPredictionSource(token) },
        AccountTokenCase(accountFlow = null, source = "money") { token -> createMoneySource(token) },
        AccountTokenCase(accountFlow = null, source = "collectibles") { token -> createCollectiblesSource(token) },
        AccountTokenCase(accountFlow = AccountFlow.CollectiblesTopUp, source = "collectibles") { token ->
            createCollectiblesSource(token)
        },
        AccountTokenCase(accountFlow = USD_MONEY_WITHDRAW, source = "prediction") { token ->
            createPredictionSource(token)
        },
        AccountTokenCase(accountFlow = AccountFlow.PredictionWithdraw, source = "money") { token ->
            createMoneySource(token)
        },
    )

    private fun createPredictionSource(
        token: CryptoCurrency.Token,
        fiatAmount: BigDecimal = BigDecimal("50"),
    ): Pair<AccountStatus, CryptoCurrencyStatus> {
        val collateralStatus = createCurrencyStatus(token, fiatAmount = fiatAmount)
        return createPredictionAccountStatus(collateralStatus) to collateralStatus
    }

    private fun createCollectiblesSource(
        token: CryptoCurrency.Token,
        fiatAmount: BigDecimal = BigDecimal("50"),
    ): Pair<AccountStatus, CryptoCurrencyStatus> {
        val vaultStatus = createCurrencyStatus(token, fiatAmount = fiatAmount)
        return createCollectiblesAccountStatus(vaultStatus) to vaultStatus
    }

    private fun createMoneySource(token: CryptoCurrency.Token): Pair<AccountStatus, CryptoCurrencyStatus> {
        val accountValue = createActiveMoneyAccountValue(token)
        val accountStatus = AccountStatus.Money(account = Account.Money(userWalletId), value = accountValue)
        return accountStatus to requireNotNull(accountValue.cryptoCurrencyStatus)
    }

    data class MoneyWithdrawSourceModel(
        val withdrawn: MoneyAccountCurrency,
        val usdBalance: BigDecimal,
        val eurBalance: BigDecimal,
        val passesLegacyToken: Boolean = false,
    )

    class AccountTokenCase(
        val accountFlow: AccountFlow?,
        val source: String,
        val createSource: (CryptoCurrency.Token) -> Pair<AccountStatus, CryptoCurrencyStatus>,
    ) {
        override fun toString(): String = "$source token, $accountFlow"
    }

    @Test
    fun `GIVEN a prediction withdrawal without a bridge deposit address WHEN resolved THEN the deposit wallet is FROM`() =
        runTest {
            // Arrange
            val walletStatus = createCurrencyStatus(mockCryptoCurrency(), fiatAmount = BigDecimal("100"))
            val collateral = mockAccountToken()
            val depositWalletStatus = createCurrencyStatus(collateral, fiatAmount = BigDecimal("50"))
            val predictionStatus = createPredictionAccountStatus(collateralStatus = null)
            setupSupplier(listOf(createCryptoPortfolioAccountStatus(listOf(walletStatus)), predictionStatus))
            setupAvailabilityForAnyCurrency()
            coEvery {
                getPredictionWithdrawSourceStatusUseCase(userWalletId, predictionStatus.value)
            } returns depositWalletStatus

            // Act
            val (from, to) = resolver.invoke(
                userWalletId,
                initialCryptoCurrency = collateral,
                swapCurrencyPosition = CurrencyPosition.FROM,
                accountFlow = AccountFlow.PredictionWithdraw,
            )

            // Assert
            assertThat(from?.status).isSameInstanceAs(depositWalletStatus)
            assertThat(from?.account).isEqualTo(Account.Prediction(userWalletId))
            assertThat(to).isNull()
        }

    @Test
    fun `GIVEN a prediction withdrawal without a stored deposit wallet WHEN resolved THEN nothing resolves`() =
        runTest {
            // Arrange
            val walletStatus = createCurrencyStatus(mockCryptoCurrency(), fiatAmount = BigDecimal("100"))
            val collateral = mockAccountToken()
            val collateralStatus = createCurrencyStatus(collateral, fiatAmount = BigDecimal("50"))
            setupSupplier(
                listOf(
                    createCryptoPortfolioAccountStatus(listOf(walletStatus)),
                    createPredictionAccountStatus(collateralStatus = collateralStatus),
                ),
            )
            setupAvailabilityForAnyCurrency()
            coEvery { getPredictionWithdrawSourceStatusUseCase(userWalletId, any()) } returns null

            // Act
            val (from, to) = resolver.invoke(
                userWalletId,
                initialCryptoCurrency = collateral,
                swapCurrencyPosition = CurrencyPosition.FROM,
                accountFlow = AccountFlow.PredictionWithdraw,
            )

            // Assert
            assertThat(from).isNull()
            assertThat(to).isNull()
        }

    @Test
    fun `GIVEN a prediction account without a confirmed address WHEN the collateral is asked for THEN nothing resolves`() =
        runTest {
            // Arrange
            val walletCurrency = mockCryptoCurrency()
            val walletStatus = createCurrencyStatus(walletCurrency, fiatAmount = BigDecimal("100"))
            val collateral = mockCryptoCurrency()
            setupSupplier(
                listOf(
                    createCryptoPortfolioAccountStatus(listOf(walletStatus)),
                    createPredictionAccountStatus(collateralStatus = null),
                ),
            )
            setupAvailability(linkedMapOf(walletCurrency to true))
            coEvery { rampStateManager.availableForSwap(userWalletId, emptyList()) } returns emptyMap()

            // Act
            val (from, to) = resolver.invoke(
                userWalletId,
                initialCryptoCurrency = collateral,
                swapCurrencyPosition = CurrencyPosition.TO,
                accountFlow = null,
            )

            // Assert
            assertThat(from).isNull()
            assertThat(to).isNull()
        }

    @Test
    fun `GIVEN a joint token WHEN it is the initial currency THEN it lands as TO with a portfolio FROM`() = runTest {
        // Arrange
        val walletCurrency = mockCryptoCurrency()
        val walletStatus = createCurrencyStatus(walletCurrency, fiatAmount = BigDecimal("100"))
        val jointCurrency = mockCryptoCurrency()
        val jointStatus = createCurrencyStatus(jointCurrency, fiatAmount = BigDecimal("50"))
        setupSupplier(
            listOf(
                createCryptoPortfolioAccountStatus(listOf(walletStatus)),
                createJointAccountStatus(listOf(jointStatus)),
            ),
        )
        setupAvailability(linkedMapOf(walletCurrency to true))
        setupAvailability(linkedMapOf(jointCurrency to true))

        // Act
        val (from, to) = resolver.invoke(
            userWalletId,
            initialCryptoCurrency = jointCurrency,
            swapCurrencyPosition = CurrencyPosition.TO,
            accountFlow = null,
        )

        // Assert
        assertThat(to?.status).isSameInstanceAs(jointStatus)
        assertThat(from?.status).isSameInstanceAs(walletStatus)
    }

    @Test
    fun `GIVEN a joint token WHEN asked for as FROM THEN it still lands as TO`() = runTest {
        // Arrange
        val walletCurrency = mockCryptoCurrency()
        val walletStatus = createCurrencyStatus(walletCurrency, fiatAmount = BigDecimal("100"))
        val jointCurrency = mockCryptoCurrency()
        val jointStatus = createCurrencyStatus(jointCurrency, fiatAmount = BigDecimal("50"))
        setupSupplier(
            listOf(
                createCryptoPortfolioAccountStatus(listOf(walletStatus)),
                createJointAccountStatus(listOf(jointStatus)),
            ),
        )
        setupAvailability(linkedMapOf(walletCurrency to true))
        setupAvailability(linkedMapOf(jointCurrency to true))

        // Act
        val (from, to) = resolver.invoke(
            userWalletId,
            initialCryptoCurrency = jointCurrency,
            swapCurrencyPosition = CurrencyPosition.FROM,
            accountFlow = null,
        )

        // Assert
        assertThat(to?.status).isSameInstanceAs(jointStatus)
        assertThat(from?.status).isSameInstanceAs(walletStatus)
    }

    @Test
    fun `GIVEN a joint token with higher balance than any wallet token WHEN no initial currency THEN it is never auto-picked as FROM`() =
        runTest {
            // Arrange
            val walletCurrency = mockCryptoCurrency()
            val walletStatus = createCurrencyStatus(walletCurrency, fiatAmount = BigDecimal("1"))
            val jointCurrency = mockCryptoCurrency()
            val jointStatus = createCurrencyStatus(jointCurrency, fiatAmount = BigDecimal("1000"))
            setupSupplier(
                listOf(
                    createCryptoPortfolioAccountStatus(listOf(walletStatus)),
                    createJointAccountStatus(listOf(jointStatus)),
                ),
            )
            setupAvailability(linkedMapOf(walletCurrency to true))
            setupAvailability(linkedMapOf(jointCurrency to true))

            // Act
            val (from, to) = resolver.invoke(
                userWalletId,
                initialCryptoCurrency = null,
                swapCurrencyPosition = CurrencyPosition.ANY,
                accountFlow = null,
            )

            // Assert
            assertThat(from?.status).isSameInstanceAs(walletStatus)
            assertThat(to).isNull()
        }

    @Test
    fun `GIVEN the money account WHEN it is not active THEN its token is not found`() = runTest {
        // Arrange
        val walletCurrency = mockCryptoCurrency()
        val walletStatus = createCurrencyStatus(walletCurrency, fiatAmount = BigDecimal("100"))
        val accountCurrency = mockAccountToken()
        val inactiveStatus = AccountStatus.Money(
            account = Account.Money(userWalletId),
            value = MoneyAccountStatusValue.Empty,
        )
        setupSupplier(listOf(createCryptoPortfolioAccountStatus(listOf(walletStatus)), inactiveStatus))
        setupAvailability(linkedMapOf(walletCurrency to true))
        setupAvailability(linkedMapOf())

        // Act
        val (from, to) = resolver.invoke(
            userWalletId,
            initialCryptoCurrency = accountCurrency,
            swapCurrencyPosition = CurrencyPosition.TO,
            accountFlow = AccountFlow.MoneyTopUp,
        )

        // Assert
        assertThat(to).isNull()
        assertThat(from).isNull()
    }

    @Test
    fun `GIVEN the account token in the wallet with another address case WHEN money top-up THEN it is FROM`() =
        runTest {
            // Arrange
            val richStatus = createCurrencyStatus(mockCryptoCurrency(), fiatAmount = BigDecimal("500"))
            val walletUsdc = mockPolygonToken(contractAddress = POLYGON_USDC_CHECKSUM)
            val walletUsdcStatus = createCurrencyStatus(walletUsdc, fiatAmount = BigDecimal("50"))
            val accountToken = mockPolygonToken(contractAddress = POLYGON_USDC_CHECKSUM.lowercase())
            setupSupplier(
                listOf(
                    createCryptoPortfolioAccountStatus(listOf(richStatus, walletUsdcStatus)),
                    createMoneyAccountStatus(accountToken),
                ),
            )
            setupAvailabilityForAnyCurrency()

            // Act
            val (from, _) = resolver.invoke(
                userWalletId,
                initialCryptoCurrency = accountToken,
                swapCurrencyPosition = CurrencyPosition.TO,
                accountFlow = AccountFlow.MoneyTopUp,
            )

            // Assert
            assertThat(from?.status).isSameInstanceAs(walletUsdcStatus)
        }

    private fun mockPolygonToken(contractAddress: String): CryptoCurrency.Token = mockk(relaxed = true) {
        every { id } returns mockCurrencyId(
            rawNetworkId = Blockchain.Polygon.toNetworkId(),
            contractAddress = contractAddress,
        )
        every { network.rawId } returns Blockchain.Polygon.toNetworkId()
    }

    private fun createMoneyAccountStatus(
        accountCurrency: CryptoCurrency.Token,
        currency: MoneyAccountCurrency = MoneyAccountCurrency.USD,
        cryptoAmount: BigDecimal = BigDecimal.ZERO,
    ): AccountStatus.Money {
        return AccountStatus.Money(
            account = Account.Money(userWalletId, currency),
            value = createActiveMoneyAccountValue(accountCurrency, cryptoAmount),
        )
    }

    private fun createActiveMoneyAccountValue(
        accountCurrency: CryptoCurrency.Token,
        cryptoAmount: BigDecimal = BigDecimal.ZERO,
    ): MoneyAccountStatusValue.Account.Active = MoneyAccountStatusValue.Account.Active(
        source = StatusSource.ACTUAL,
        cryptoCurrency = accountCurrency,
        balance = MoneyAccountStatusValue.Balance(
            cryptoAmount = cryptoAmount,
            depositAddress = "0xdeposit",
            currencyCode = "USD",
            fiatRate = BigDecimal.ONE,
        ),
        customerId = "customer",
        productInstanceId = "instance",
        error = null,
        isKycAdditionalInfoRequired = false,
    )

    private fun createCollectiblesAccountStatus(vaultStatus: CryptoCurrencyStatus?): AccountStatus.Collectibles {
        val statusValue = mockk<CollectiblesAccountStatusValue.Onboarded>(relaxed = true) {
            every { cryptoCurrencyStatus } returns vaultStatus
        }
        return AccountStatus.Collectibles(account = Account.Collectibles(userWalletId), value = statusValue)
    }

    private fun createPredictionAccountStatus(collateralStatus: CryptoCurrencyStatus?): AccountStatus.Prediction {
        val statusValue = mockk<PredictionAccountStatusValue.Active>(relaxed = true) {
            every { cryptoCurrencyStatus } returns collateralStatus
        }
        return AccountStatus.Prediction(account = Account.Prediction(userWalletId), value = statusValue)
    }

    private fun mockCryptoCurrency(
        id: CryptoCurrency.ID = mockCurrencyId(),
    ): CryptoCurrency = mockk(relaxed = true) {
        every { this@mockk.id } returns id
    }

    private fun mockToken(blockchain: Blockchain, contractAddress: String): CryptoCurrency.Token = mockk(relaxed = true) {
        every { id } returns mockCurrencyId()
        every { network.rawId } returns blockchain.toNetworkId()
        every { this@mockk.contractAddress } returns contractAddress
    }

    private fun mockAccountToken(id: CryptoCurrency.ID = mockCurrencyId()): CryptoCurrency.Token =
        mockk(relaxed = true) { every { this@mockk.id } returns id }

    private fun mockCurrencyId(
        rawNetworkId: String = "net-${uniqueIndex++}",
        contractAddress: String = "contract-${uniqueIndex++}",
    ): CryptoCurrency.ID = mockk(relaxed = true) {
        every { this@mockk.rawNetworkId } returns rawNetworkId
        every { this@mockk.contractAddress } returns contractAddress
    }

    private fun createCurrencyStatus(
        currency: CryptoCurrency,
        fiatAmount: BigDecimal?,
        amount: BigDecimal? = null,
    ): CryptoCurrencyStatus {
        val value = mockk<CryptoCurrencyStatus.Value> {
            every { this@mockk.fiatAmount } returns fiatAmount
            every { this@mockk.amount } returns amount
        }
        return CryptoCurrencyStatus(currency = currency, value = value)
    }

    private fun createCryptoPortfolioAccountStatus(
        currencies: List<CryptoCurrencyStatus>,
    ): AccountStatus.CryptoPortfolio {
        val account = Account.Personal.createMainAccount(userWalletId = userWalletId)
        return AccountStatus.Personal(
            account = account,
            tokenList = TokenList.Ungrouped(
                totalFiatBalance = TotalFiatBalance.Loaded(
                    amount = BigDecimal.ZERO,
                    source = StatusSource.ACTUAL,
                ),
                sortedBy = TokensSortType.NONE,
                currencies = currencies,
            ),
            priceChangeLce = Lce.Content(PriceChange(value = BigDecimal.ZERO, source = StatusSource.ACTUAL)),
        )
    }

    private fun createJointAccountStatus(currencies: List<CryptoCurrencyStatus>): AccountStatus.Joint {
        return AccountStatus.Joint(
            account = MockAccounts.createJointAccount(userWalletId = userWalletId),
            value = JointAccountStatusValue.Active(
                source = StatusSource.ACTUAL,
                totalMembers = 2,
                safeAddress = "0x5afe000000000000000000000000000000000002",
                threshold = 2,
            ),
            tokenList = TokenList.Ungrouped(
                totalFiatBalance = TotalFiatBalance.Loaded(
                    amount = BigDecimal.ZERO,
                    source = StatusSource.ACTUAL,
                ),
                sortedBy = TokensSortType.NONE,
                currencies = currencies,
            ),
            priceChangeLce = Lce.Content(PriceChange(value = BigDecimal.ZERO, source = StatusSource.ACTUAL)),
        )
    }

    private fun createCryptoPortfolioAccountStatus(
        currencies: List<CryptoCurrencyStatus>,
        derivationIndexValue: Int,
    ): AccountStatus.CryptoPortfolio {
        val derivationIndex = requireNotNull(DerivationIndex(value = derivationIndexValue).getOrNull()) {
            "Invalid derivation index for test: $derivationIndexValue"
        }
        val accountId = AccountId.forCryptoPortfolio(
            userWalletId = userWalletId,
            derivationIndex = derivationIndex,
        )
        val accountName = if (derivationIndex.isMain) {
            AccountName.DefaultMain
        } else {
            requireNotNull(AccountName.Custom(value = "Account $derivationIndexValue").getOrNull()) {
                "Invalid account name for test"
            }
        }
        val account = Account.Personal(
            accountId = accountId,
            accountName = accountName,
            icon = CryptoPortfolioIcon.ofMainAccount(userWalletId),
            derivationIndex = derivationIndex,
        )
        return AccountStatus.Personal(
            account = account,
            tokenList = TokenList.Ungrouped(
                totalFiatBalance = TotalFiatBalance.Loaded(
                    amount = BigDecimal.ZERO,
                    source = StatusSource.ACTUAL,
                ),
                sortedBy = TokensSortType.NONE,
                currencies = currencies,
            ),
            priceChangeLce = Lce.Content(PriceChange(value = BigDecimal.ZERO, source = StatusSource.ACTUAL)),
        )
    }

    private fun setupSupplier(accountStatuses: List<AccountStatus>) {
        val accountStatusList = if (accountStatuses.isEmpty()) {
            null
        } else {
            AccountStatusList(
                userWalletId = userWalletId,
                accountStatuses = accountStatuses,
                totalAccounts = accountStatuses.size,
                totalArchivedAccounts = 0,
                totalFiatBalance = TotalFiatBalance.Loaded(
                    amount = BigDecimal.ZERO,
                    source = StatusSource.ACTUAL,
                ),
                sortType = TokensSortType.NONE,
                groupType = TokensGroupType.NONE,
            )
        }
        coEvery {
            singleAccountStatusListSupplier.getSyncOrNull(any<SingleAccountStatusListProducer.Params>(), any())
        } returns accountStatusList
    }

    private fun setupAvailability(currenciesAvailability: LinkedHashMap<CryptoCurrency, Boolean>) {
        val result = currenciesAvailability.map { (currency, available) ->
            val reason = if (available) {
                ScenarioUnavailabilityReason.None
            } else {
                ScenarioUnavailabilityReason.Unreachable
            }
            currency to reason
        }.toMap()
        coEvery { rampStateManager.availableForSwap(userWalletId, currenciesAvailability.keys.toList()) } returns result
    }

    // endregion

    private companion object {
        val USD_MONEY_WITHDRAW = AccountFlow.MoneyWithdraw(MoneyAccountCurrency.USD)
        const val ARBITRUM_USDC_CHECKSUM = "0xaf88d065e77c8cC2239327C5EDb3A432268e5831"
        const val SOLANA_NETWORK_ID = "solana"
        const val SOLANA_USDC_MINT = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v"
        const val POLYGON_USDC_CHECKSUM = "0x3c499c542cEF5E3811e1192ce70d8cC03d5c3359"
    }
}