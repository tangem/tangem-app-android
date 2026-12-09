package com.tangem.features.feed.deeplink

import android.net.Uri
import arrow.core.left
import arrow.core.right
import com.tangem.core.navigation.Router
import com.tangem.core.navigation.deeplink.DeepLinkRequest
import com.tangem.data.common.currency.getTokenIconUrlFromDefaultHost
import com.tangem.domain.appcurrency.GetSelectedAppCurrencyUseCase
import com.tangem.domain.appcurrency.model.AppCurrency
import com.tangem.domain.markets.GetTokenMarketInfoUseCase
import com.tangem.domain.markets.PreselectedMarketsInterval
import com.tangem.domain.markets.PreselectedTokenDetailsSection
import com.tangem.domain.markets.TokenMarketInfo
import com.tangem.domain.markets.TokenMarketParams
import com.tangem.domain.markets.TokenQuotes
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.features.feed.entry.components.FeedFeatureEntry
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal

@OptIn(ExperimentalCoroutinesApi::class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class MarketsTokenDetailDeepLinkHandlerTest {

    private val router: Router = mockk(relaxed = true)
    private val getSelectedAppCurrencyUseCase: GetSelectedAppCurrencyUseCase = mockk()
    private val getTokenMarketInfoUseCase: GetTokenMarketInfoUseCase = mockk()

    private val handler = MarketsTokenDetailDeepLinkHandler(
        getSelectedAppCurrencyUseCase = getSelectedAppCurrencyUseCase,
        getTokenMarketInfoUseCase = getTokenMarketInfoUseCase,
    )

    private val tokenId = CryptoCurrency.RawID("bitcoin")
    private val appCurrency = AppCurrency(code = "EUR", name = "Euro", symbol = "€")
    private val tokenInfo = TokenMarketInfo(
        id = "bitcoin",
        name = "Bitcoin",
        symbol = "BTC",
        quotes = TokenQuotes(
            currentPrice = BigDecimal("100"),
            h24ChangePercent = BigDecimal("1"),
            weekChangePercent = BigDecimal("2"),
            monthChangePercent = BigDecimal("3"),
            m3ChangePercent = null,
            m6ChangePercent = null,
            yearChangePercent = null,
            allTimeChangePercent = null,
        ),
        networks = null,
        shortDescription = null,
        fullDescription = null,
        insights = null,
        metrics = null,
        securityData = null,
        links = null,
        pricePerformance = null,
        exchangesAmount = 42,
    )

    @BeforeEach
    fun resetMocks() {
        clearMocks(router, getSelectedAppCurrencyUseCase, getTokenMarketInfoUseCase)
        coEvery { getSelectedAppCurrencyUseCase.invokeSync() } returns appCurrency.right()
        coEvery { getTokenMarketInfoUseCase(appCurrency, tokenId, any()) } returns tokenInfo.right()
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN interval param WHEN handled THEN token details open on the parsed interval`(model: IntervalModel) =
        runTest {
            // Arrange
            val queryParams = buildMap {
                put("token_id", tokenId.value)
                model.interval?.let { put("interval", it) }
            }

            // Act
            handle(queryParams)

            // Assert
            verify(exactly = 1) { router.push(createExpectedRoute(preselectedInterval = model.expected), any()) }
        }

    private fun provideTestModels(): List<IntervalModel> = listOf(
        IntervalModel(interval = "24h", expected = PreselectedMarketsInterval.H24),
        IntervalModel(interval = "1w", expected = PreselectedMarketsInterval.W1),
        IntervalModel(interval = "30d", expected = PreselectedMarketsInterval.D30),
        IntervalModel(interval = "24H", expected = PreselectedMarketsInterval.H24),
        IntervalModel(interval = "1W", expected = PreselectedMarketsInterval.W1),
        IntervalModel(interval = "30D", expected = PreselectedMarketsInterval.D30),
        IntervalModel(interval = "7d", expected = null),
        IntervalModel(interval = "", expected = null),
        IntervalModel(interval = null, expected = null),
    )

    @Test
    fun `GIVEN interval with news section WHEN handled THEN both are preselected`() = runTest {
        // Act
        handle(queryParams = mapOf("token_id" to tokenId.value, "interval" to "1w", "section" to "news"))

        // Assert
        verify(exactly = 1) {
            router.push(
                createExpectedRoute(
                    preselectedInterval = PreselectedMarketsInterval.W1,
                    preselectedSection = PreselectedTokenDetailsSection.News,
                ),
                any(),
            )
        }
    }

    @Test
    fun `GIVEN token info fails WHEN handled THEN nothing opens`() = runTest {
        // Arrange
        coEvery { getTokenMarketInfoUseCase(any(), any(), any()) } returns Unit.left()

        // Act
        handle(queryParams = mapOf("token_id" to tokenId.value, "interval" to "1w"))

        // Assert
        verify(exactly = 0) { router.push(any(), any()) }
    }

    @Test
    fun `GIVEN no token id WHEN handled THEN markets open without loading the token`() = runTest {
        // Act
        handle(queryParams = mapOf("interval" to "1w"))

        // Assert
        verify(exactly = 1) { router.push(FeedFeatureEntry.Markets(), any()) }
        coVerify(exactly = 0) { getTokenMarketInfoUseCase(any(), any(), any()) }
    }

    private fun TestScope.handle(queryParams: Map<String, String>) {
        handler.handle(
            DeepLinkRequest(
                uri = mockk<Uri>(),
                queryParams = queryParams,
                scope = this,
                isFromOnNewIntent = false,
                router = router,
            ),
        )
        advanceUntilIdle()
    }

    private fun createExpectedRoute(
        preselectedInterval: PreselectedMarketsInterval?,
        preselectedSection: PreselectedTokenDetailsSection? = null,
    ) = FeedFeatureEntry.MarketsTokenDetails(
        token = TokenMarketParams(
            id = tokenId,
            name = "Bitcoin",
            symbol = "BTC",
            tokenQuotes = TokenMarketParams.Quotes(
                currentPrice = BigDecimal("100"),
                h24Percent = BigDecimal("1"),
                weekPercent = BigDecimal("2"),
                monthPercent = BigDecimal("3"),
            ),
            imageUrl = getTokenIconUrlFromDefaultHost(tokenId),
        ),
        appCurrency = appCurrency,
        shouldShowPortfolio = true,
        preselectedSection = preselectedSection,
        preselectedInterval = preselectedInterval,
    )

    internal data class IntervalModel(val interval: String?, val expected: PreselectedMarketsInterval?)
}