package com.tangem.features.feed.model.market.details

import android.text.format.DateFormat
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.ui.components.marketprice.PriceChangeType
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.domain.appcurrency.GetSelectedAppCurrencyUseCase
import com.tangem.domain.appcurrency.model.AppCurrency
import com.tangem.domain.markets.GetTokenMarketInfoUseCase
import com.tangem.domain.markets.GetTokenPriceChartUseCase
import com.tangem.domain.markets.PreselectedMarketsInterval
import com.tangem.domain.markets.PriceChangeInterval
import com.tangem.domain.markets.TokenMarketParams
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.news.usecase.GetNewsUseCase
import com.tangem.domain.settings.usercountry.GetUserCountryUseCase
import com.tangem.domain.settings.usercountry.models.UserCountryError
import com.tangem.features.feed.components.market.details.DefaultMarketsTokenDetailsComponent
import com.tangem.features.feed.impl.R
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal

@OptIn(ExperimentalCoroutinesApi::class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class MarketsTokenDetailsModelTest {

    private val getSelectedAppCurrencyUseCase: GetSelectedAppCurrencyUseCase = mockk()
    private val getUserCountryUseCase: GetUserCountryUseCase = mockk()
    private val getTokenPriceChartUseCase: GetTokenPriceChartUseCase = mockk()
    private val getTokenMarketInfoUseCase: GetTokenMarketInfoUseCase = mockk()
    private val getNewsUseCase: GetNewsUseCase = mockk()

    @BeforeAll
    fun mockDateFormat() {
        mockkStatic(DateFormat::class)
        every { DateFormat.getBestDateTimePattern(any(), any()) } returns "MMM d"
    }

    @AfterAll
    fun unmockDateFormat() {
        unmockkStatic(DateFormat::class)
    }

    @BeforeEach
    fun resetMocks() {
        clearMocks(
            getSelectedAppCurrencyUseCase,
            getUserCountryUseCase,
            getTokenPriceChartUseCase,
            getTokenMarketInfoUseCase,
            getNewsUseCase,
        )
        every { getSelectedAppCurrencyUseCase() } returns flowOf(APP_CURRENCY.right())
        every { getUserCountryUseCase.invokeSync() } returns UserCountryError.NotSetup.left()
        coEvery { getTokenPriceChartUseCase(any(), any(), any(), any(), any()) } returns Unit.left()
        coEvery { getTokenMarketInfoUseCase(any(), any(), any()) } returns Unit.left()
        every { getNewsUseCase.getNews(any(), any()) } returns emptyFlow()
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN preselected interval WHEN model created THEN screen starts on it and loads its chart only`(
        model: IntervalModel,
    ) = runTest {
        // Act
        val tokenDetailsModel = createModel(preselectedInterval = model.preselectedInterval)
        val initialState = tokenDetailsModel.state.value
        advanceUntilIdle()

        // Assert
        assertThat(initialState.selectedInterval).isEqualTo(model.expectedInterval)
        assertThat(initialState.priceChangePercentText).isEqualTo(model.expectedPercentText)
        assertThat(initialState.priceChangeType).isEqualTo(model.expectedPriceChangeType)
        assertThat(initialState.dateTimeText == resourceReference(R.string.common_today))
            .isEqualTo(model.expectedInterval == PriceChangeInterval.H24)
        coVerify(exactly = 1) {
            getTokenPriceChartUseCase(
                appCurrency = any(),
                interval = model.expectedInterval,
                tokenId = any(),
                tokenSymbol = any(),
                preview = any(),
            )
        }
        coVerify(exactly = 1) { getTokenPriceChartUseCase(any(), any(), any(), any(), any()) }
        tokenDetailsModel.onDestroy()
    }

    private fun provideTestModels(): List<IntervalModel> = listOf(
        IntervalModel(
            preselectedInterval = null,
            expectedInterval = PriceChangeInterval.H24,
            expectedPercentText = "1.00%",
            expectedPriceChangeType = PriceChangeType.UP,
        ),
        IntervalModel(
            preselectedInterval = PreselectedMarketsInterval.H24,
            expectedInterval = PriceChangeInterval.H24,
            expectedPercentText = "1.00%",
            expectedPriceChangeType = PriceChangeType.UP,
        ),
        IntervalModel(
            preselectedInterval = PreselectedMarketsInterval.W1,
            expectedInterval = PriceChangeInterval.WEEK,
            expectedPercentText = "2.00%",
            expectedPriceChangeType = PriceChangeType.DOWN,
        ),
        IntervalModel(
            preselectedInterval = PreselectedMarketsInterval.D30,
            expectedInterval = PriceChangeInterval.MONTH,
            expectedPercentText = "3.00%",
            expectedPriceChangeType = PriceChangeType.UP,
        ),
    )

    private fun TestScope.createModel(preselectedInterval: PreselectedMarketsInterval?) = MarketsTokenDetailsModel(
        dispatchers = createTestingCoroutineDispatcherProvider(),
        getSelectedAppCurrencyUseCase = getSelectedAppCurrencyUseCase,
        getUserCountryUseCase = getUserCountryUseCase,
        paramsContainer = MutableParamsContainer(
            value = DefaultMarketsTokenDetailsComponent.Params(
                token = TokenMarketParams(
                    id = CryptoCurrency.RawID("bitcoin"),
                    name = "Bitcoin",
                    symbol = "BTC",
                    tokenQuotes = TokenMarketParams.Quotes(
                        currentPrice = BigDecimal("100"),
                        h24Percent = BigDecimal("0.01"),
                        weekPercent = BigDecimal("-0.02"),
                        monthPercent = BigDecimal("0.03"),
                    ),
                    imageUrl = null,
                ),
                appCurrency = APP_CURRENCY,
                shouldShowPortfolio = false,
                isTokenSummaryEnabled = false,
                analyticsParams = null,
                callbacks = mockk(relaxed = true),
                preselectedInterval = preselectedInterval,
            ),
        ),
        addToPortfolioManagerFactory = mockk(relaxed = true),
        getTokenPriceChartUseCase = getTokenPriceChartUseCase,
        getTokenMarketInfoUseCase = getTokenMarketInfoUseCase,
        getTokenFullQuotesUseCase = mockk(),
        getTokenExchangesUseCase = mockk(),
        sendFeedbackEmailUseCase = mockk(),
        analyticsEventHandler = mockk(relaxed = true),
        getUserWalletsUseCase = mockk(relaxed = true),
        userWalletsListRepository = mockk(relaxed = true),
        excludedBlockchains = mockk(relaxed = true),
        urlOpener = mockk(),
        getNewsUseCase = getNewsUseCase,
        shareManager = mockk(),
        router = mockk(),
        messageSender = mockk(),
    )

    internal data class IntervalModel(
        val preselectedInterval: PreselectedMarketsInterval?,
        val expectedInterval: PriceChangeInterval,
        val expectedPercentText: String,
        val expectedPriceChangeType: PriceChangeType,
    )

    private companion object {
        val APP_CURRENCY = AppCurrency.Default
    }
}