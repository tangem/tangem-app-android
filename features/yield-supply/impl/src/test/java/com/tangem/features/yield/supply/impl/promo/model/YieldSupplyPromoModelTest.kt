package com.tangem.features.yield.supply.impl.promo.model

import com.google.common.truth.Truth.assertThat
import com.tangem.common.TangemBlogUrlBuilder
import com.tangem.features.yield.supply.api.YieldSupplyFeatureEntry.AccountKind
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.core.navigation.url.UrlOpener
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.yield.supply.promo.usecase.GetBoostedApyUseCase
import com.tangem.features.yield.supply.api.YieldSupplyPromoComponent
import com.tangem.features.yield.supply.api.analytics.YieldSupplyAnalytics
import com.tangem.features.yield.supply.impl.YieldBoostStoryPreloader
import com.tangem.features.yield.supply.impl.promo.YieldSupplyPromoConfig
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class YieldSupplyPromoModelTest {

    private val analytics: AnalyticsEventHandler = mockk(relaxed = true)
    private val urlOpener: UrlOpener = mockk(relaxed = true)
    private val router: Router = mockk(relaxed = true)
    private val boostStoryPreloader: YieldBoostStoryPreloader = mockk(relaxed = true)

    private val personal: CryptoCurrency = coin(derivationPath = Network.DerivationPath.None)

    @BeforeEach
    fun resetMocks() {
        clearMocks(analytics, urlOpener, router, boostStoryPreloader)
    }

    @Test
    fun `GIVEN a personal token WHEN onStartEarningClick THEN the action sheet opens`() {
        // Arrange
        val model = createModel(currency = personal)
        val opened = model.openedBottomSheets()

        // Act
        model.onStartEarningClick()

        // Assert
        assertThat(opened).containsExactly(YieldSupplyPromoConfig.Action)
    }

    @Test
    fun `GIVEN a joint account token WHEN onStartEarningClick THEN the action sheet opens`() {
        // Arrange
        val joint = coin(derivationPath = Network.DerivationPath.Joint(value = "m/44'/60'/888888'/0/0"))
        val model = createModel(currency = joint)
        val opened = model.openedBottomSheets()

        // Act
        model.onStartEarningClick()

        // Assert
        assertThat(opened).containsExactly(YieldSupplyPromoConfig.Action)
    }

    @Test
    fun `GIVEN a personal token WHEN onVariableRateInfoClick THEN the variable rate sheet opens`() {
        // Arrange
        val model = createModel(currency = personal)
        val opened = model.openedBottomSheets()

        // Act
        model.onVariableRateInfoClick()

        // Assert
        assertThat(opened).containsExactly(YieldSupplyPromoConfig.VariableRate)
    }

    @Test
    fun `GIVEN a personal token WHEN onIncentiveRateInfoClick THEN the incentive rate sheet opens`() {
        // Arrange
        val model = createModel(currency = personal)
        val opened = model.openedBottomSheets()

        // Act
        model.onIncentiveRateInfoClick()

        // Assert
        assertThat(opened).containsExactly(YieldSupplyPromoConfig.IncentiveRate)
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN params source WHEN model created THEN earning info event carries it`(
        source: AnalyticsParam.ScreensSources?,
    ) {
        // Act
        createModel(currency = personal, source = source)

        // Assert
        verify(exactly = 1) {
            analytics.send(
                YieldSupplyAnalytics.EarningScreenInfoOpened(token = "ETH", blockchain = "Ethereum", source = source),
            )
        }
    }

    private fun provideTestModels() = listOf(null, AnalyticsParam.ScreensSources.AllServices)

    private fun YieldSupplyPromoModel.openedBottomSheets(): List<YieldSupplyPromoConfig?> {
        val opened = mutableListOf<YieldSupplyPromoConfig?>()
        bottomSheetNavigation.subscribe { event -> opened += event.transformer(null) }

        return opened
    }

    private fun createModel(
        currency: CryptoCurrency,
        source: AnalyticsParam.ScreensSources? = null,
    ): YieldSupplyPromoModel = YieldSupplyPromoModel(
        tangemBlogUrlBuilder = mockk(),
        dispatchers = TestingCoroutineDispatcherProvider(),
        paramsContainer = MutableParamsContainer(
            YieldSupplyPromoComponent.Params(
                userWalletId = UserWalletId("011"),
                currency = currency,
                apy = "5",
                account = AccountKind.Portfolio,
                source = source,
            ),
        ),
        analytics = analytics,
        urlOpener = urlOpener,
        router = router,
        getBoostedApyUseCase = GetBoostedApyUseCase(),
        boostStoryPreloader = boostStoryPreloader,
    )

    private fun coin(derivationPath: Network.DerivationPath): CryptoCurrency.Coin {
        val network = Network(
            id = Network.ID(value = "ethereum", derivationPath = derivationPath),
            name = "Ethereum",
            currencySymbol = "ETH",
            derivationPath = derivationPath,
            isTestnet = false,
            standardType = Network.StandardType.Unspecified("UNSPECIFIED"),
            hasFiatFeeRate = true,
            canHandleTokens = true,
            transactionExtrasType = Network.TransactionExtrasType.NONE,
            nameResolvingType = Network.NameResolvingType.NONE,
        )

        return CryptoCurrency.Coin(
            id = CryptoCurrency.ID(
                prefix = CryptoCurrency.ID.Prefix.COIN_PREFIX,
                body = CryptoCurrency.ID.Body.NetworkId("ethereum"),
                suffix = CryptoCurrency.ID.Suffix.RawID("ethereum"),
            ),
            network = network,
            name = "Ethereum",
            symbol = "ETH",
            decimals = 18,
            iconUrl = null,
            isCustom = false,
        )
    }
}