package com.tangem.domain.polymarket.usecase

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.PolymarketRepository
import com.tangem.domain.polymarket.model.PolymarketClobMarketInfo
import com.tangem.domain.polymarket.model.PolymarketMarket
import com.tangem.domain.polymarket.model.PolymarketMarketVersion
import com.tangem.domain.polymarket.model.PolymarketStatus
import com.tangem.domain.polymarket.model.PredictionLiveBuyTermsResult
import com.tangem.domain.polymarket.model.PredictionOrderFees
import com.tangem.domain.polymarket.model.PredictionOrderQuote
import com.tangem.domain.polymarket.model.PredictionOrderQuoteError
import com.tangem.domain.polymarket.model.PredictionOrderQuoteRequest
import com.tangem.domain.polymarket.model.PredictionOrderSide
import com.tangem.domain.polymarket.model.PredictionQuoteStatus
import com.tangem.test.core.ProvideTestModels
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
internal class GetPredictionLiveBuyTermsUseCaseTest {

    private val repository: PolymarketRepository = mockk()
    private val getQuote: GetPredictionOrderQuoteUseCase = mockk()

    private val useCase = GetPredictionLiveBuyTermsUseCase(repository = repository, getQuote = getQuote)

    @BeforeEach
    fun resetMocks() {
        clearMocks(repository, getQuote)
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN usable terms WHEN invoked THEN quotes at least the reference amount and returns ready terms`(
        model: ReferenceModel,
    ) = runTest {
        // Arrange
        val request = REQUEST.copy(amount = BigDecimal(model.entered))
        val reference = REQUEST.copy(amount = BigDecimal(model.quoted))
        coEvery { repository.getClobMarketInfo(CONDITION_ID) } returns MARKET_INFO.right()
        coEvery { getQuote(USER_WALLET_ID, reference) } returns QUOTE.right()

        // Act
        val actual = useCase(userWalletId = USER_WALLET_ID, market = MARKET, request = request)

        // Assert
        assertThat(actual).isInstanceOf(PredictionLiveBuyTermsResult.Ready::class.java)
        val terms = (actual as PredictionLiveBuyTermsResult.Ready).terms
        assertThat(terms.tickSize).isEqualTo(BigDecimal("0.01"))
        coVerify(exactly = 1) { getQuote(USER_WALLET_ID, reference) }
    }

    internal data class ReferenceModel(val entered: String, val quoted: String)

    private fun provideTestModels() = listOf(
        ReferenceModel(entered = "5", quoted = "100"),
        ReferenceModel(entered = "100", quoted = "100"),
        ReferenceModel(entered = "250.5", quoted = "250.5"),
    )

    @Test
    fun `GIVEN a market without condition id WHEN invoked THEN fails as unusable without requests`() = runTest {
        // Act
        val actual = useCase(userWalletId = USER_WALLET_ID, market = MARKET.copy(conditionId = null), request = REQUEST)

        // Assert
        assertThat(actual).isEqualTo(UNUSABLE)
        coVerify(exactly = 0) { repository.getClobMarketInfo(any()) }
        coVerify(exactly = 0) { getQuote(any(), any()) }
    }

    @Test
    fun `GIVEN a market of unknown version WHEN invoked THEN fails as unusable without requests`() = runTest {
        // Act
        val actual = useCase(
            userWalletId = USER_WALLET_ID,
            market = MARKET.copy(version = PolymarketMarketVersion.UNKNOWN),
            request = REQUEST,
        )

        // Assert
        assertThat(actual).isEqualTo(UNUSABLE)
        coVerify(exactly = 0) { repository.getClobMarketInfo(any()) }
        coVerify(exactly = 0) { getQuote(any(), any()) }
    }

    @Test
    fun `GIVEN market info fails WHEN invoked THEN returns its error without quoting`() = runTest {
        // Arrange
        coEvery { repository.getClobMarketInfo(CONDITION_ID) } returns PredictionOrderQuoteError.Network.left()

        // Act
        val actual = useCase(userWalletId = USER_WALLET_ID, market = MARKET, request = REQUEST)

        // Assert
        assertThat(actual).isEqualTo(PredictionLiveBuyTermsResult.Failed(PredictionOrderQuoteError.Network))
        coVerify(exactly = 0) { getQuote(any(), any()) }
    }

    @Test
    fun `GIVEN the reference quote fails WHEN invoked THEN returns its error`() = runTest {
        // Arrange
        coEvery { repository.getClobMarketInfo(CONDITION_ID) } returns MARKET_INFO.right()
        coEvery { getQuote(any(), any()) } returns PredictionOrderQuoteError.WalletNotAuthorized.left()

        // Act
        val actual = useCase(userWalletId = USER_WALLET_ID, market = MARKET, request = REQUEST)

        // Assert
        assertThat(actual).isEqualTo(PredictionLiveBuyTermsResult.Failed(PredictionOrderQuoteError.WalletNotAuthorized))
    }

    @Test
    fun `GIVEN a closed market quote WHEN invoked THEN returns market closed`() = runTest {
        // Arrange
        coEvery { repository.getClobMarketInfo(CONDITION_ID) } returns MARKET_INFO.right()
        coEvery { getQuote(any(), any()) } returns QUOTE.copy(
            status = PredictionQuoteStatus.MARKET_CLOSED,
            version = PolymarketMarketVersion.UNKNOWN,
        ).right()

        // Act
        val actual = useCase(userWalletId = USER_WALLET_ID, market = MARKET, request = REQUEST)

        // Assert
        assertThat(actual).isEqualTo(PredictionLiveBuyTermsResult.MarketClosed)
    }

    @Test
    fun `GIVEN a quote of another version WHEN invoked THEN fails as unusable`() = runTest {
        // Arrange
        coEvery { repository.getClobMarketInfo(CONDITION_ID) } returns MARKET_INFO.right()
        coEvery { getQuote(any(), any()) } returns QUOTE.copy(version = PolymarketMarketVersion.V1).right()

        // Act
        val actual = useCase(userWalletId = USER_WALLET_ID, market = MARKET, request = REQUEST)

        // Assert
        assertThat(actual).isEqualTo(UNUSABLE)
    }

    @Test
    fun `GIVEN a quote without liquidity WHEN invoked THEN fails as unusable`() = runTest {
        // Arrange
        coEvery { repository.getClobMarketInfo(CONDITION_ID) } returns MARKET_INFO.right()
        coEvery { getQuote(any(), any()) } returns
            QUOTE.copy(status = PredictionQuoteStatus.INSUFFICIENT_LIQUIDITY).right()

        // Act
        val actual = useCase(userWalletId = USER_WALLET_ID, market = MARKET, request = REQUEST)

        // Assert
        assertThat(actual).isEqualTo(UNUSABLE)
    }

    private companion object {
        const val CONDITION_ID = "condition"
        val USER_WALLET_ID = UserWalletId("011")
        val UNUSABLE = PredictionLiveBuyTermsResult.Failed(
            PredictionOrderQuoteError.Unknown(httpCode = null, detail = "Missing or unusable buy terms"),
        )
        val MARKET_INFO = PolymarketClobMarketInfo(
            tickSize = BigDecimal("0.0100"),
            feeRate = BigDecimal("0.05"),
            feeExponent = 1,
        )
        val REQUEST = PredictionOrderQuoteRequest(
            marketId = "market",
            assetId = "asset",
            side = PredictionOrderSide.BUY,
            amount = BigDecimal("5"),
            slippagePercent = BigDecimal("2"),
        )
        val MARKET = PolymarketMarket(
            id = "market", conditionId = CONDITION_ID, eventId = "event", title = "Market", slug = "market",
            description = "", groupItemTitle = null, iconUrl = null, imageUrl = null, status = PolymarketStatus.ACTIVE,
            isNegRisk = false, isAcceptingOrders = true, startDate = null, endDate = null, startDateIso = null,
            endDateIso = null, volume = null, volume24h = null, liquidity = null, orderIndex = 0, outcomes = emptyList(),
            version = PolymarketMarketVersion.V2,
        )
        val QUOTE = PredictionOrderQuote(
            status = PredictionQuoteStatus.FULL, side = PredictionOrderSide.BUY, shares = BigDecimal("138.88"),
            notional = BigDecimal("100"), expectedExecutionAmount = BigDecimal("138.88"),
            averagePrice = BigDecimal("0.72"), worstCasePrice = BigDecimal("0.73"),
            fees = PredictionOrderFees(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO),
            total = BigDecimal("100"), builderCode = "builder", minOrderSize = BigDecimal.ONE, minOrderAmount = null,
            tickSize = BigDecimal("0.001"), isLive = false, version = PolymarketMarketVersion.V2, exchange = null,
            signingDomainVersion = "2",
        )
    }
}