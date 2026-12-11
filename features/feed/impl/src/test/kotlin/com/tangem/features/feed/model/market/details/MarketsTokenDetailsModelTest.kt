package com.tangem.features.feed.model.market.details

import android.text.format.DateFormat
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.blockchainsdk.utils.ExcludedBlockchains
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.navigation.Router
import com.tangem.core.navigation.share.ShareManager
import com.tangem.core.navigation.url.UrlOpener
import com.tangem.core.ui.components.marketprice.PriceChangeType
import com.tangem.core.ui.extensions.TextReference
import com.tangem.domain.appcurrency.GetSelectedAppCurrencyUseCase
import com.tangem.domain.appcurrency.model.AppCurrency
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.feedback.SendFeedbackEmailUseCase
import com.tangem.domain.markets.GetTokenExchangesUseCase
import com.tangem.domain.markets.GetTokenFullQuotesUseCase
import com.tangem.domain.markets.GetTokenMarketInfoUseCase
import com.tangem.domain.markets.GetTokenPriceChartUseCase
import com.tangem.domain.markets.PreselectedMarketsInterval
import com.tangem.domain.markets.PriceChangeInterval
import com.tangem.domain.markets.TokenMarketParams
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.news.usecase.GetNewsUseCase
import com.tangem.domain.settings.usercountry.GetUserCountryUseCase
import com.tangem.domain.settings.usercountry.models.UserCountryError
import com.tangem.domain.wallets.usecase.GetWalletsUseCase
import com.tangem.features.commonfeatures.api.addtoportfolio.AddToPortfolioManager
import com.tangem.features.feed.components.market.details.DefaultMarketsTokenDetailsComponent
import com.tangem.features.feed.model.market.details.formatter.MarketsDateTimeFormatters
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
import org.joda.time.DateTimeUtils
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
    private val addToPortfolioManagerFactory: AddToPortfolioManager.Factory = mockk(relaxed = true)
    private val getTokenFullQuotesUseCase: GetTokenFullQuotesUseCase = mockk()
    private val getTokenExchangesUseCase: GetTokenExchangesUseCase = mockk()
    private val sendFeedbackEmailUseCase: SendFeedbackEmailUseCase = mockk()
    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxed = true)
    private val getUserWalletsUseCase: GetWalletsUseCase = mockk(relaxed = true)
    private val userWalletsListRepository: UserWalletsListRepository = mockk(relaxed = true)
    private val excludedBlockchains: ExcludedBlockchains = mockk(relaxed = true)
    private val urlOpener: UrlOpener = mockk()
    private val shareManager: ShareManager = mockk()
    private val router: Router = mockk()
    private val messageSender: UiMessageSender = mockk()
    private val callbacks: DefaultMarketsTokenDetailsComponent.Callbacks = mockk(relaxed = true)

    @BeforeAll
    fun fixClockAndDateFormat() {
        DateTimeUtils.setCurrentMillisFixed(NOW)
        mockkStatic(DateFormat::class)
        every { DateFormat.getBestDateTimePattern(any(), any()) } returns "MMM d"
    }

    @AfterAll
    fun restoreClockAndDateFormat() {
        DateTimeUtils.setCurrentMillisSystem()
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
            addToPortfolioManagerFactory,
            getTokenFullQuotesUseCase,
            getTokenExchangesUseCase,
            sendFeedbackEmailUseCase,
            analyticsEventHandler,
            getUserWalletsUseCase,
            userWalletsListRepository,
            excludedBlockchains,
            urlOpener,
            shareManager,
            router,
            messageSender,
            callbacks,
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
        val actual = InitialPeriodState(
            interval = initialState.selectedInterval,
            percentText = initialState.priceChangePercentText,
            priceChangeType = initialState.priceChangeType,
            dateTimeText = initialState.dateTimeText,
        )
        assertThat(actual).isEqualTo(model.expected)
        coVerify(exactly = 1) {
            getTokenPriceChartUseCase(
                appCurrency = any(),
                interval = model.expected.interval,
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
            expected = createExpected(PriceChangeInterval.H24, percentText = "1.00%", PriceChangeType.UP),
        ),
        IntervalModel(
            preselectedInterval = PreselectedMarketsInterval.H24,
            expected = createExpected(PriceChangeInterval.H24, percentText = "1.00%", PriceChangeType.UP),
        ),
        IntervalModel(
            preselectedInterval = PreselectedMarketsInterval.W1,
            expected = createExpected(PriceChangeInterval.WEEK, percentText = "2.00%", PriceChangeType.DOWN),
        ),
        IntervalModel(
            preselectedInterval = PreselectedMarketsInterval.D30,
            expected = createExpected(PriceChangeInterval.MONTH, percentText = "3.00%", PriceChangeType.UP),
        ),
    )

    private fun createExpected(
        interval: PriceChangeInterval,
        percentText: String,
        priceChangeType: PriceChangeType,
    ) = InitialPeriodState(
        interval = interval,
        percentText = percentText,
        priceChangeType = priceChangeType,
        dateTimeText = MarketsDateTimeFormatters.getDefaultDateTimeString(interval = interval, currentTimestamp = NOW),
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
                callbacks = callbacks,
                preselectedInterval = preselectedInterval,
            ),
        ),
        addToPortfolioManagerFactory = addToPortfolioManagerFactory,
        getTokenPriceChartUseCase = getTokenPriceChartUseCase,
        getTokenMarketInfoUseCase = getTokenMarketInfoUseCase,
        getTokenFullQuotesUseCase = getTokenFullQuotesUseCase,
        getTokenExchangesUseCase = getTokenExchangesUseCase,
        sendFeedbackEmailUseCase = sendFeedbackEmailUseCase,
        analyticsEventHandler = analyticsEventHandler,
        getUserWalletsUseCase = getUserWalletsUseCase,
        userWalletsListRepository = userWalletsListRepository,
        excludedBlockchains = excludedBlockchains,
        urlOpener = urlOpener,
        getNewsUseCase = getNewsUseCase,
        shareManager = shareManager,
        router = router,
        messageSender = messageSender,
    )

    internal data class IntervalModel(
        val preselectedInterval: PreselectedMarketsInterval?,
        val expected: InitialPeriodState,
    )

    internal data class InitialPeriodState(
        val interval: PriceChangeInterval,
        val percentText: String?,
        val priceChangeType: PriceChangeType,
        val dateTimeText: TextReference,
    )

    private companion object {
        val APP_CURRENCY = AppCurrency.Default
        const val NOW = 1_765_195_200_000L
    }
}