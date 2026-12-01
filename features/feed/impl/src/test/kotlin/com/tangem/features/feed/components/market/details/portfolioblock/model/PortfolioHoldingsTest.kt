package com.tangem.features.feed.components.market.details.portfolioblock.model

import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Blockchain
import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.tangem.common.test.domain.wallet.MockUserWalletFactory
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tokens.GetCryptoCurrencyActionsUseCase
import com.tangem.domain.tokens.model.ScenarioUnavailabilityReason
import com.tangem.domain.tokens.model.TokenActionsState
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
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

internal class PortfolioHoldingsTest {

    private val currencyFactory = MockCryptoCurrencyFactory()
    private val ethereum = currencyFactory.createCoin(Blockchain.Ethereum)

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ResolveFunding {

        @ParameterizedTest
        @ProvideTestModels
        fun resolveFunding(model: FundingModel) {
            // Act
            val actual = model.statuses.resolveFunding()

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            FundingModel(
                name = "GIVEN a positive balance next to a loading one WHEN resolved THEN funded",
                statuses = listOf(status(amount = BigDecimal.ONE), loadingStatus()),
                expected = PortfolioFunding.FUNDED,
            ),
            FundingModel(
                name = "GIVEN a positive crypto balance without a price WHEN resolved THEN funded",
                statuses = listOf(status(amount = BigDecimal.ONE, fiatAmount = BigDecimal.ZERO)),
                expected = PortfolioFunding.FUNDED,
            ),
            FundingModel(
                name = "GIVEN a zero balance next to a loading one WHEN resolved THEN unknown",
                statuses = listOf(status(amount = BigDecimal.ZERO), loadingStatus()),
                expected = PortfolioFunding.UNKNOWN,
            ),
            FundingModel(
                name = "GIVEN only zero balances WHEN resolved THEN unfunded",
                statuses = listOf(status(amount = BigDecimal.ZERO), status(amount = BigDecimal.ZERO)),
                expected = PortfolioFunding.UNFUNDED,
            ),
            FundingModel(
                name = "GIVEN no holdings WHEN resolved THEN unfunded",
                statuses = emptyList(),
                expected = PortfolioFunding.UNFUNDED,
            ),
        )
    }

    @Nested
    inner class ResolveSwapSource {

        private val getCryptoCurrencyActionsUseCase: GetCryptoCurrencyActionsUseCase = mockk()
        private val resolver = PortfolioSwapSourceResolver(getCryptoCurrencyActionsUseCase)

        @BeforeEach
        fun setup() {
            clearMocks(getCryptoCurrencyActionsUseCase)
            givenSwapReasons(emptyMap())
        }

        @Test
        fun `GIVEN several swappable holdings WHEN resolved THEN the largest by fiat is available`() = runTest {
            // Arrange
            val small = holding(WALLET_ID, status(amount = BigDecimal.ONE, fiatAmount = BigDecimal.TEN))
            val large = holding(OTHER_WALLET_ID, status(amount = BigDecimal.ONE, fiatAmount = BigDecimal("100")))

            // Act
            val actual = resolver.resolve(listOf(small, large))

            // Assert
            assertThat(actual).isEqualTo(SwapSource.Available(large))
        }

        @Test
        fun `GIVEN the largest holding cannot swap WHEN resolved THEN the next largest swappable is available`() =
            runTest {
                // Arrange
                val small = holding(WALLET_ID, status(amount = BigDecimal.ONE, fiatAmount = BigDecimal.TEN))
                val large = holding(OTHER_WALLET_ID, status(amount = BigDecimal.ONE, fiatAmount = BigDecimal("100")))
                givenSwapReasons(mapOf(OTHER_WALLET_ID to ScenarioUnavailabilityReason.Unreachable))

                // Act
                val actual = resolver.resolve(listOf(small, large))

                // Assert
                assertThat(actual).isEqualTo(SwapSource.Available(small))
            }

        @Test
        fun `GIVEN no holding can swap WHEN resolved THEN the largest comes back with its reason`() = runTest {
            // Arrange
            val small = holding(WALLET_ID, status(amount = BigDecimal.ONE, fiatAmount = BigDecimal.TEN))
            val large = holding(OTHER_WALLET_ID, status(amount = BigDecimal.ONE, fiatAmount = BigDecimal("100")))
            givenSwapReasons(
                mapOf(
                    WALLET_ID to ScenarioUnavailabilityReason.Unreachable,
                    OTHER_WALLET_ID to ScenarioUnavailabilityReason.Unreachable,
                ),
            )

            // Act
            val actual = resolver.resolve(listOf(small, large))

            // Assert
            assertThat(actual).isEqualTo(SwapSource.Unavailable(large, ScenarioUnavailabilityReason.Unreachable))
        }

        @Test
        fun `GIVEN empty and locked holdings WHEN resolved THEN only the funded unlocked one is used`() = runTest {
            // Arrange
            val funded = holding(WALLET_ID, status(amount = BigDecimal.ONE, fiatAmount = BigDecimal.ONE))
            val emptyButPriced =
                holding(OTHER_WALLET_ID, status(amount = BigDecimal.ZERO, fiatAmount = BigDecimal("500")))
            val locked = PortfolioHolding(
                userWallet = lockedWallet(LOCKED_WALLET_ID),
                status = status(amount = BigDecimal.ONE, fiatAmount = BigDecimal("1000")),
            )

            // Act
            val actual = resolver.resolve(listOf(emptyButPriced, locked, funded))

            // Assert
            assertThat(actual).isEqualTo(SwapSource.Available(funded))
        }

        @Test
        fun `GIVEN nothing funded WHEN resolved THEN there is no source`() = runTest {
            // Arrange
            val empty = holding(WALLET_ID, status(amount = BigDecimal.ZERO))

            // Act
            val actual = resolver.resolve(listOf(empty))

            // Assert
            assertThat(actual).isNull()
        }

        private fun givenSwapReasons(reasons: Map<UserWalletId, ScenarioUnavailabilityReason>) {
            every { getCryptoCurrencyActionsUseCase(any(), any(), any()) } answers {
                val wallet = firstArg<UserWallet>()
                val reason = reasons[wallet.walletId] ?: ScenarioUnavailabilityReason.None
                flowOf(
                    TokenActionsState(
                        walletId = wallet.walletId,
                        cryptoCurrencyStatus = secondArg(),
                        states = listOf(TokenActionsState.ActionState.Swap(reason, shouldShowBadge = false)),
                    ),
                )
            }
        }
    }

    private fun holding(walletId: UserWalletId, status: CryptoCurrencyStatus) =
        PortfolioHolding(userWallet = wallet(walletId), status = status)

    private fun wallet(walletId: UserWalletId): UserWallet =
        MockUserWalletFactory.create().copy(walletId = walletId, isMultiCurrency = true)

    private fun lockedWallet(walletId: UserWalletId): UserWallet {
        val unlocked = MockUserWalletFactory.create().copy(walletId = walletId, isMultiCurrency = true)
        return unlocked.copy(
            scanResponse = unlocked.scanResponse.copy(card = unlocked.scanResponse.card.copy(wallets = emptyList())),
        )
    }

    private fun status(amount: BigDecimal, fiatAmount: BigDecimal = amount) = CryptoCurrencyStatus(
        currency = ethereum,
        value = CryptoCurrencyStatus.Loaded(
            amount = amount,
            fiatAmount = fiatAmount,
            fiatRate = BigDecimal.ONE,
            priceChange = BigDecimal.ZERO,
            yieldSupplyStatus = null,
            hasCurrentNetworkTransactions = false,
            pendingTransactions = emptySet(),
            networkAddress = mockk(relaxed = true),
            sources = CryptoCurrencyStatus.Sources(),
        ),
    )

    private fun loadingStatus() = CryptoCurrencyStatus(currency = ethereum, value = CryptoCurrencyStatus.Loading)

    internal data class FundingModel(
        val name: String,
        val statuses: List<CryptoCurrencyStatus>,
        val expected: PortfolioFunding,
    ) {
        override fun toString(): String = name
    }

    private companion object {
        val WALLET_ID = UserWalletId("01")
        val OTHER_WALLET_ID = UserWalletId("02")
        val LOCKED_WALLET_ID = UserWalletId("03")
    }
}