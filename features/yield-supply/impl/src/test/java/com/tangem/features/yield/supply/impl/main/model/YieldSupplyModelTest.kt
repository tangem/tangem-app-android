package com.tangem.features.yield.supply.impl.main.model

import arrow.core.*
import com.google.common.truth.Truth.assertThat
import com.tangem.core.navigation.FeatureEntry
import com.tangem.feature.stories.api.StoriesFeatureEntry
import com.tangem.features.yield.supply.api.YieldSupplyFeatureEntry
import com.tangem.features.yield.supply.api.YieldSupplyFeatureEntry.AccountKind
import com.tangem.common.ui.earn.EarnBlockUM
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.core.ui.extensions.combinedReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.domain.account.models.AccountStatusList
import com.tangem.domain.account.status.provider.NonPortfolioCurrenciesFetcher
import com.tangem.domain.account.status.supplier.SingleAccountStatusListSupplier
import com.tangem.domain.account.status.utils.CryptoCurrencyStatusOperations
import com.tangem.domain.appcurrency.GetSelectedAppCurrencyUseCase
import com.tangem.domain.appcurrency.error.SelectedAppCurrencyError
import com.tangem.domain.appcurrency.model.AppCurrency
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.jointaccount.model.JointYieldSwitch
import com.tangem.domain.jointaccount.usecase.GetJointYieldSwitchUseCase
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.network.NetworkAddress
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.models.yield.supply.YieldSupplyContribution
import com.tangem.domain.models.yield.supply.YieldSupplyStatus
import com.tangem.domain.networks.single.SingleNetworkStatusFetcher
import com.tangem.domain.stories.models.StoryContentIds
import com.tangem.domain.wallets.models.errors.GetUserWalletError
import com.tangem.domain.wallets.usecase.GetUserWalletUseCase
import com.tangem.domain.yield.supply.YieldSupplyRepository
import com.tangem.domain.yield.supply.models.YieldMarketToken
import com.tangem.domain.yield.supply.models.YieldSupplyPendingStatus
import com.tangem.domain.yield.supply.status.YieldModuleStatusFetcher
import com.tangem.domain.yield.supply.promo.usecase.GetBoostedApyUseCase
import com.tangem.domain.yield.supply.promo.usecase.IsYieldBoostPromoEnabledForTokenUseCase
import com.tangem.domain.yield.supply.usecase.*
import com.tangem.features.yield.supply.api.YieldSupplyComponent
import com.tangem.features.yield.supply.api.analytics.YieldSupplyAnalytics
import com.tangem.features.yield.supply.impl.R
import com.tangem.features.yield.supply.impl.YieldBoostStoryPreloader
import com.tangem.features.yield.supply.impl.common.YieldSupplyCurrencyStatusResolver
import com.tangem.features.yield.supply.impl.common.portfolioCurrencyStatusResolver
import com.tangem.features.yield.supply.impl.main.entity.YieldSupplyUM
import com.tangem.features.yield.supply.impl.main.experiment.GetYieldModeButtonVariantUseCase
import com.tangem.features.yield.supply.impl.main.experiment.YieldModeButtonVariant
import com.tangem.core.ui.extensions.TextReference
import com.tangem.utils.StringsSigns
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import io.mockk.*
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.MethodSource
import org.junit.jupiter.params.provider.ValueSource
import java.math.BigDecimal
import java.util.Locale
import com.tangem.core.res.R as CoreResR

@OptIn(ExperimentalCoroutinesApi::class)
internal class YieldSupplyModelTest {

    private val analytics: AnalyticsEventHandler = mockk(relaxed = true)
    private val router: Router = mockk(relaxed = true)
    private val getSelectedAppCurrencyUseCase: GetSelectedAppCurrencyUseCase = mockk()
    private val getUserWalletUseCase: GetUserWalletUseCase = mockk()
    private val accountStatusListSupplier: SingleAccountStatusListSupplier = mockk()
    private val singleNetworkStatusFetcher: SingleNetworkStatusFetcher = mockk()
    private val nonPortfolioCurrenciesFetcher: NonPortfolioCurrenciesFetcher = mockk()
    private val yieldModuleStatusFetcher: YieldModuleStatusFetcher = mockk()
    private val getTokenStatusUseCase: YieldSupplyGetTokenStatusUseCase = mockk()
    private val isAvailableUseCase: YieldSupplyIsAvailableUseCase = mockk()
    private val activateUseCase: YieldSupplyActivateUseCase = mockk()
    private val deactivateUseCase: YieldSupplyDeactivateUseCase = mockk()
    private val enterStatusUseCase: YieldSupplyEnterStatusUseCase = mockk()
    private val yieldSupplyRepository: YieldSupplyRepository = mockk(relaxed = true)
    private val enterStatusFlowUseCase: YieldSupplyEnterStatusFlowUseCase = mockk()
    private val pendingTracker: YieldSupplyPendingTracker = mockk()
    private val minAmountUseCase: YieldSupplyMinAmountUseCase = mockk()
    private val getDustMinAmountUseCase: YieldSupplyGetDustMinAmountUseCase = mockk()
    private val isBoostPromoEnabledUseCase: IsYieldBoostPromoEnabledForTokenUseCase = mockk()
    private val getBoostedApyUseCase = GetBoostedApyUseCase()
    private val boostStoryPreloader: YieldBoostStoryPreloader = mockk(relaxed = true)
    private val getButtonVariantUseCase: GetYieldModeButtonVariantUseCase = mockk()
    private val getJointYieldSwitchUseCase: GetJointYieldSwitchUseCase = mockk()
    private val jointAccount: Account.Joint = mockk()

    private val userWalletId = UserWalletId("abcdef012345")
    private val userWallet: UserWallet = mockk(relaxed = true) { every { walletId } returns userWalletId }
    private val token: CryptoCurrency.Token = token()
    private val coin: CryptoCurrency.Coin = coin()
    private val accountStatusList: AccountStatusList = mockk()
    private var originalLocale: Locale = Locale.getDefault()

    @BeforeEach
    fun setUp() {
        originalLocale = Locale.getDefault()
        Locale.setDefault(Locale.US)
        mockkObject(CryptoCurrencyStatusOperations)
        coEvery { getSelectedAppCurrencyUseCase.invokeSync() } returns AppCurrency.Default.right()
        coEvery { isAvailableUseCase(any(), any()) } returns true
        every { getUserWalletUseCase(userWalletId) } returns userWallet.right()
        every { accountStatusListSupplier(userWalletId) } returns flowOf(accountStatusList)
        every { enterStatusFlowUseCase(any(), any()) } returns flowOf(null)
        coEvery { enterStatusUseCase(any(), any()) } returns null.right()
        coEvery { singleNetworkStatusFetcher(any()) } returns Unit.right()
        coEvery { yieldModuleStatusFetcher(any()) } returns Unit.right()
        coEvery { nonPortfolioCurrenciesFetcher.fetch(any(), any()) } returns Unit
        coEvery { getTokenStatusUseCase(any()) } returns marketToken(isActive = true).right()
        coEvery { isBoostPromoEnabledUseCase(any(), any()) } returns false.right()
        coEvery { activateUseCase(any(), any(), any()) } returns true.right()
        coEvery { deactivateUseCase(any(), any()) } returns true.right()
        coEvery { minAmountUseCase(any(), any()) } returns BigDecimal("5").right()
        every { getDustMinAmountUseCase(any(), any(), any()) } returns BigDecimal("0.1")
        every { yieldSupplyRepository.getTokenProtocolPendingStatus(any(), any()) } returns null
        every { pendingTracker.hasPendingDeposit(any(), any()) } returns false
        every { getButtonVariantUseCase() } returns YieldModeButtonVariant.CONTROL
        stubStatus(status(isActive = false).some())
    }

    @AfterEach
    fun tearDown() {
        Locale.setDefault(originalLocale)
        unmockkObject(CryptoCurrencyStatusOperations)
    }

    @Test
    fun `GIVEN yield supply unavailable WHEN model created THEN stays initial and skips wallet load`() = runTest {
        // Arrange
        coEvery { isAvailableUseCase(any(), any()) } returns false

        // Act
        val model = createModel()
        advanceUntilIdle()

        // Assert
        assertThat(model.uiStateLegacy.value).isEqualTo(YieldSupplyUM.Initial)
        assertThat(model.uiState.value).isNull()
        verify(exactly = 0) { getUserWalletUseCase(any()) }
        coVerify(exactly = 0) { singleNetworkStatusFetcher(any()) }
    }

    @Test
    fun `GIVEN wallet load fails WHEN model created THEN stays initial and skips status subscription`() = runTest {
        // Arrange
        every { getUserWalletUseCase(userWalletId) } returns mockk<GetUserWalletError>(relaxed = true).left()

        // Act
        val model = createModel()
        advanceUntilIdle()

        // Assert
        assertThat(model.uiStateLegacy.value).isEqualTo(YieldSupplyUM.Initial)
        verify(exactly = 0) { accountStatusListSupplier(any<UserWalletId>()) }
        coVerify(exactly = 1) { singleNetworkStatusFetcher(any()) }
    }

    @Test
    fun `GIVEN a portfolio token WHEN model created THEN position of the token is fetched`() = runTest {
        // Act
        createModel()
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 1) {
            yieldModuleStatusFetcher(
                YieldModuleStatusFetcher.Params(userWalletId = userWalletId, tokens = setOf(token)),
            )
        }
    }

    @Test
    fun `GIVEN a portfolio flow WHEN model created THEN the Money account is not fetched`() = runTest {
        // Act
        createModel()
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 1) { singleNetworkStatusFetcher(any()) }
        coVerify(exactly = 0) { nonPortfolioCurrenciesFetcher.fetch(any(), any()) }
    }

    @Test
    fun `GIVEN a Money flow WHEN model created THEN only the Money account is fetched`() = runTest {
        // Act
        createModel(account = AccountKind.Money)
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 1) { nonPortfolioCurrenciesFetcher.fetch(userWalletId, token.network) }
        coVerify(exactly = 0) { singleNetworkStatusFetcher(any()) }
        coVerify(exactly = 0) { yieldModuleStatusFetcher(any()) }
    }

    @Test
    fun `GIVEN inactive token with active market WHEN status emitted THEN available state without boost`() = runTest {
        // Act
        val model = createModel()
        advanceUntilIdle()

        // Assert
        val legacy = model.uiStateLegacy.value
        assertThat(legacy).isInstanceOf(YieldSupplyUM.Available::class.java)
        assertThat((legacy as YieldSupplyUM.Available).isBoostAvailable).isFalse()
        assertThat(legacy.apy).isEqualTo("5")

        val block = model.uiState.value
        assertThat(block).isInstanceOf(EarnBlockUM.Content::class.java)
        assertThat((block as EarnBlockUM.Content).backgroundUM).isEqualTo(EarnBlockUM.BackgroundUM.AccentSoft)
    }

    @Test
    fun `GIVEN promo enabled for token WHEN status emitted THEN boosted available promo`() = runTest {
        // Arrange
        coEvery { isBoostPromoEnabledUseCase(any(), any()) } returns true.right()

        // Act
        val model = createModel()
        advanceUntilIdle()

        // Assert
        val legacy = model.uiStateLegacy.value
        assertThat(legacy).isInstanceOf(YieldSupplyUM.Available::class.java)
        assertThat((legacy as YieldSupplyUM.Available).isBoostAvailable).isTrue()
        assertThat(model.uiState.value).isInstanceOf(EarnBlockUM.Promo::class.java)
    }

    @Test
    fun `GIVEN app currency unavailable WHEN status emitted THEN falls back to default and still loads`() = runTest {
        // Arrange
        coEvery { getSelectedAppCurrencyUseCase.invokeSync() } returns SelectedAppCurrencyError.NoAppCurrencySelected.left()

        // Act
        val model = createModel()
        advanceUntilIdle()

        // Assert
        assertThat(model.uiStateLegacy.value).isInstanceOf(YieldSupplyUM.Available::class.java)
    }

    @Test
    fun `GIVEN inactive token with inactive market WHEN status emitted THEN unavailable and no block`() = runTest {
        // Arrange
        coEvery { getTokenStatusUseCase(any()) } returns marketToken(isActive = false).right()

        // Act
        val model = createModel()
        advanceUntilIdle()

        // Assert
        assertThat(model.uiStateLegacy.value).isEqualTo(YieldSupplyUM.Unavailable)
        assertThat(model.uiState.value).isNull()
    }

    @Test
    fun `GIVEN inactive token and token status fails WHEN status emitted THEN resets to initial`() = runTest {
        // Arrange
        coEvery { getTokenStatusUseCase(any()) } returns Throwable("boom").left()

        // Act
        val model = createModel()
        advanceUntilIdle()

        // Assert
        assertThat(model.uiStateLegacy.value).isEqualTo(YieldSupplyUM.Initial)
    }

    @Test
    fun `GIVEN active token allowed to spend WHEN status emitted THEN content without warning icon`() = runTest {
        // Arrange — supplied fully so the info-icon branch stays off
        stubStatus(status(isActive = true, effectiveProtocolBalance = BigDecimal.TEN).some())

        // Act
        val model = createModel()
        advanceUntilIdle()

        // Assert
        val legacy = model.uiStateLegacy.value
        assertThat(legacy).isInstanceOf(YieldSupplyUM.Content::class.java)
        assertThat((legacy as YieldSupplyUM.Content).shouldShowWarningIcon).isFalse()
        assertThat(legacy.shouldShowInfoIcon).isFalse()
        verify(exactly = 0) { analytics.send(any<YieldSupplyAnalytics.NoticeApproveNeeded>()) }
    }

    @Test
    fun `GIVEN active token not allowed to spend WHEN status emitted THEN warning icon and analytics sent`() = runTest {
        // Arrange
        stubStatus(status(isActive = true, isAllowedToSpend = false, effectiveProtocolBalance = BigDecimal.TEN).some())

        // Act
        val model = createModel()
        advanceUntilIdle()

        // Assert
        val legacy = model.uiStateLegacy.value as YieldSupplyUM.Content
        assertThat(legacy.shouldShowWarningIcon).isTrue()
        val events = mutableListOf<AnalyticsEvent>()
        verify { analytics.send(capture(events)) }
        val approveEvent = events.filterIsInstance<YieldSupplyAnalytics.NoticeApproveNeeded>().single()
        assertThat(approveEvent.token).isEqualTo("TTK")
        assertThat(approveEvent.blockchain).isEqualTo("Ethereum")

        val block = model.uiState.value as EarnBlockUM.Content
        assertThat(block.trailingUM).isEqualTo(
            EarnBlockUM.TrailingUM.StatusIcon(tone = EarnBlockUM.TrailingUM.StatusIcon.Tone.Warning),
        )
    }

    @Test
    fun `GIVEN active token with a long backend apy scale WHEN status emitted THEN rewards apy shows two decimals`() =
        runTest {
            // Arrange
            stubStatus(status(isActive = true, effectiveProtocolBalance = BigDecimal.TEN).some())
            coEvery { getTokenStatusUseCase(any()) } returns
                marketToken(isActive = true, apy = BigDecimal("9.1149999999999998")).right()

            // Act
            val model = createModel()
            advanceUntilIdle()

            // Assert
            val legacy = model.uiStateLegacy.value as YieldSupplyUM.Content
            assertThat(legacy.rewardsApy).isEqualTo(
                combinedReference(
                    resourceReference(R.string.yield_module_token_details_earn_notification_apy),
                    stringReference(StringsSigns.WHITE_SPACE),
                    stringReference("9.11%"),
                ),
            )
        }

    @Test
    fun `GIVEN active token and token status fails WHEN status emitted THEN content with empty apy`() = runTest {
        // Arrange
        stubStatus(status(isActive = true, effectiveProtocolBalance = BigDecimal.TEN).some())
        coEvery { getTokenStatusUseCase(any()) } returns Throwable("boom").left()

        // Act
        val model = createModel()
        advanceUntilIdle()

        // Assert
        val legacy = model.uiStateLegacy.value as YieldSupplyUM.Content
        assertThat(legacy.apy).isEmpty()
    }

    @Test
    fun `GIVEN active token with not supplied amount WHEN status emitted THEN info icon shown`() = runTest {
        // Arrange — amount(10) > protocolBalance(1) so there is a not-supplied remainder above the dust limit
        stubStatus(status(isActive = true, effectiveProtocolBalance = BigDecimal.ONE).some())

        // Act
        val model = createModel()
        advanceUntilIdle()

        // Assert
        val legacy = model.uiStateLegacy.value as YieldSupplyUM.Content
        assertThat(legacy.shouldShowInfoIcon).isTrue()
        assertThat(legacy.shouldShowWarningIcon).isFalse()
        val block = model.uiState.value as EarnBlockUM.Content
        assertThat(block.trailingUM).isEqualTo(
            EarnBlockUM.TrailingUM.StatusIcon(tone = EarnBlockUM.TrailingUM.StatusIcon.Tone.Info),
        )
    }

    @Test
    fun `GIVEN token held outside the portfolio with not supplied amount WHEN status emitted THEN info icon shown`() =
        runTest {
            // Arrange
            val status = status(isActive = true, effectiveProtocolBalance = BigDecimal.ONE)
            val statusResolver: YieldSupplyCurrencyStatusResolver = mockk {
                every { observe(userWalletId, token, any()) } returns flowOf(status.some())
            }
            coEvery { minAmountUseCase(any(), any(), true) } returns BigDecimal("5").right()

            // Act
            val model = createModel(account = AccountKind.Money, statusResolver = statusResolver)
            advanceUntilIdle()

            // Assert
            assertThat((model.uiStateLegacy.value as YieldSupplyUM.Content).shouldShowInfoIcon).isTrue()
            coVerify { minAmountUseCase(userWalletId, any(), isHeldOutsidePortfolio = true) }
        }

    @Test
    fun `GIVEN not supplied amount below dust WHEN status emitted THEN info icon hidden`() = runTest {
        // Arrange — dust threshold far above the not-supplied fiat value
        stubStatus(status(isActive = true, effectiveProtocolBalance = BigDecimal.ONE).some())
        every { getDustMinAmountUseCase(any(), any(), any()) } returns BigDecimal("1000")

        // Act
        val model = createModel()
        advanceUntilIdle()

        // Assert
        assertThat((model.uiStateLegacy.value as YieldSupplyUM.Content).shouldShowInfoIcon).isFalse()
    }

    @Test
    fun `GIVEN not supplied amount but min amount unavailable WHEN status emitted THEN info icon hidden`() = runTest {
        // Arrange — not-supplied remainder exists, but the min-amount lookup fails
        stubStatus(status(isActive = true, effectiveProtocolBalance = BigDecimal.ONE).some())
        coEvery { minAmountUseCase(any(), any()) } returns Throwable("no min").left()

        // Act
        val model = createModel()
        advanceUntilIdle()

        // Assert
        assertThat((model.uiStateLegacy.value as YieldSupplyUM.Content).shouldShowInfoIcon).isFalse()
        verify(exactly = 0) { getDustMinAmountUseCase(any(), any(), any()) }
    }

    @Test
    fun `GIVEN pending enter status WHEN status emitted THEN processing enter`() = runTest {
        // Arrange
        coEvery { enterStatusUseCase(any(), any()) } returns YieldSupplyPendingStatus.Enter(txIds = listOf("0x1")).right()

        // Act
        val model = createModel()
        advanceUntilIdle()

        // Assert
        assertThat(model.uiStateLegacy.value).isEqualTo(YieldSupplyUM.Processing.Enter)
        assertThat(model.uiState.value).isInstanceOf(EarnBlockUM.Content::class.java)
    }

    @Test
    fun `GIVEN pending exit status WHEN status emitted THEN processing exit`() = runTest {
        // Arrange
        coEvery { enterStatusUseCase(any(), any()) } returns YieldSupplyPendingStatus.Exit(txIds = listOf("0x1")).right()

        // Act
        val model = createModel()
        advanceUntilIdle()

        // Assert
        assertThat(model.uiStateLegacy.value).isEqualTo(YieldSupplyUM.Processing.Exit)
    }

    @Test
    fun `GIVEN unchanged currency status WHEN pending enter saved THEN processing enter`() = runTest {
        // Arrange
        val pendingStatusFlow = MutableStateFlow<YieldSupplyPendingStatus?>(null)
        every { enterStatusFlowUseCase(any(), any()) } returns pendingStatusFlow
        val model = createModel()
        advanceUntilIdle()
        val pendingEnter = YieldSupplyPendingStatus.Enter(txIds = listOf("0x1"))
        coEvery { enterStatusUseCase(any(), any()) } returns pendingEnter.right()

        // Act
        pendingStatusFlow.value = pendingEnter
        advanceUntilIdle()

        // Assert
        assertThat(model.uiStateLegacy.value).isEqualTo(YieldSupplyUM.Processing.Enter)
    }

    @Test
    fun `GIVEN processing state WHEN cached status emitted THEN keeps processing`() = runTest {
        // Arrange — first emission sets Processing.Enter, second (from cache) must be ignored
        val firstList: AccountStatusList = mockk()
        val secondList: AccountStatusList = mockk()
        val supplierFlow = MutableStateFlow(firstList)
        every { accountStatusListSupplier(userWalletId) } returns supplierFlow
        stubStatus(status(isActive = false, amount = BigDecimal.TEN).some(), firstList)
        stubStatus(
            option = status(isActive = false, amount = BigDecimal.ONE, networkSource = StatusSource.CACHE).some(),
            list = secondList,
        )
        coEvery { enterStatusUseCase(any(), any()) } returns
            YieldSupplyPendingStatus.Enter(txIds = listOf("0x1")).right()

        // Act
        val model = createModel()
        advanceUntilIdle()
        supplierFlow.value = secondList
        advanceUntilIdle()

        // Assert
        assertThat(model.uiStateLegacy.value).isEqualTo(YieldSupplyUM.Processing.Enter)
        coVerify(exactly = 1) { enterStatusUseCase(any(), any()) }
    }

    @Test
    fun `GIVEN identical statuses emitted twice WHEN model created THEN downstream runs once`() = runTest {
        // Arrange — distinctUntilChanged must collapse equal emissions
        val firstList: AccountStatusList = mockk()
        val secondList: AccountStatusList = mockk()
        val sameStatus = status(isActive = false)
        every { accountStatusListSupplier(userWalletId) } returns flowOf(firstList, secondList)
        stubStatus(sameStatus.some(), firstList)
        stubStatus(sameStatus.some(), secondList)

        // Act
        createModel()
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 1) { enterStatusUseCase(any(), any()) }
    }

    @Test
    fun `GIVEN two distinct emissions WHEN model created THEN protocol status sent only on the first`() = runTest {
        // Arrange — first emission active, second exited; the once-only compareAndSet must fire sendInfo on the first
        // only. If the guard were removed, the second emission would deactivate.
        val firstList: AccountStatusList = mockk()
        val secondList: AccountStatusList = mockk()
        every { accountStatusListSupplier(userWalletId) } returns flowOf(firstList, secondList)
        stubStatus(
            status(isActive = true, amount = BigDecimal.TEN, effectiveProtocolBalance = BigDecimal.TEN).some(),
            firstList,
        )
        stubStatus(status(isActive = false, isInitialized = true, amount = BigDecimal.ONE).some(), secondList)

        // Act
        createModel()
        advanceUntilIdle()

        // Assert — activate fired once (first emission); the guard suppressed the second
        coVerify(exactly = 1) { activateUseCase(userWalletId, token, SOURCE_ADDRESS) }
        coVerify(exactly = 0) { deactivateUseCase(any(), any()) }
    }

    @Test
    fun `GIVEN cached status while not processing WHEN status emitted THEN state still advances`() = runTest {
        // Arrange — the cache guard must short-circuit ONLY while Processing
        stubStatus(status(isActive = false, networkSource = StatusSource.CACHE).some())

        // Act
        val model = createModel()
        advanceUntilIdle()

        // Assert
        assertThat(model.uiStateLegacy.value).isInstanceOf(YieldSupplyUM.Available::class.java)
    }

    @Test
    fun `GIVEN coin currency WHEN status emitted THEN token-only logic is skipped`() = runTest {
        // Arrange — every token-specific step guards on CryptoCurrency.Token
        stubStatus(status(currency = coin, isActive = false).some())

        // Act
        val model = createModel(currency = coin)
        advanceUntilIdle()

        // Assert
        assertThat(model.uiStateLegacy.value).isEqualTo(YieldSupplyUM.Initial)
        coVerify(exactly = 0) { getTokenStatusUseCase(any()) }
        coVerify(exactly = 0) { activateUseCase(any(), any(), any()) }
        coVerify(exactly = 0) { deactivateUseCase(any(), any()) }
    }

    @Test
    fun `GIVEN active status on first emission WHEN model created THEN activates protocol`() = runTest {
        // Arrange
        stubStatus(status(isActive = true, effectiveProtocolBalance = BigDecimal.TEN).some())

        // Act
        createModel()
        advanceUntilIdle()

        // Assert
        coVerify { activateUseCase(userWalletId, token, SOURCE_ADDRESS) }
    }

    @Test
    fun `GIVEN active status of a joint account token WHEN model created THEN protocol status not sent`() = runTest {
        // Arrange
        val jointToken = jointToken()
        val resolver = jointStatusResolver(
            status = status(currency = jointToken, isActive = true, effectiveProtocolBalance = BigDecimal.TEN),
        )
        every { getJointYieldSwitchUseCase(account = jointAccount, token = jointToken) } returns flowOf(null)

        // Act
        createModel(currency = jointToken, statusResolver = resolver)
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 0) { activateUseCase(any(), any(), any()) }
        coVerify(exactly = 0) { deactivateUseCase(any(), any()) }
    }

    @ParameterizedTest
    @EnumSource(JointYieldSwitch::class)
    fun `GIVEN a switch of Yield Mode of a joint account token WHEN model created THEN the block shows it`(
        switch: JointYieldSwitch,
    ) = runTest {
        // Arrange
        val jointToken = jointToken()
        val resolver = jointStatusResolver(status = status(currency = jointToken))
        every { getJointYieldSwitchUseCase(account = jointAccount, token = jointToken) } returns flowOf(switch)

        // Act
        val model = createModel(currency = jointToken, statusResolver = resolver)
        advanceUntilIdle()

        // Assert
        val expected = when (switch) {
            JointYieldSwitch.ENABLE_REQUESTED -> YieldSupplyUM.Unavailable
            JointYieldSwitch.ENABLING -> YieldSupplyUM.Processing.Enter
            JointYieldSwitch.DISABLING -> YieldSupplyUM.Processing.Exit
        }
        assertThat(model.uiStateLegacy.value).isEqualTo(expected)
    }

    @Test
    fun `GIVEN the switch of a joint account token is over WHEN it ends THEN the status is read from the network`() =
        runTest {
            // Arrange
            val jointToken = jointToken()
            val resolver = jointStatusResolver(status = status(currency = jointToken))
            val switch = MutableStateFlow<JointYieldSwitch?>(JointYieldSwitch.ENABLING)
            every { getJointYieldSwitchUseCase(account = jointAccount, token = jointToken) } returns switch
            val model = createModel(currency = jointToken, statusResolver = resolver)
            advanceUntilIdle()

            // Act
            switch.value = null
            advanceUntilIdle()

            // Assert
            assertThat(model.uiStateLegacy.value).isInstanceOf(YieldSupplyUM.Available::class.java)
            coVerify(exactly = 2) { yieldModuleStatusFetcher(any()) }
        }

    @ParameterizedTest
    @MethodSource("protocolStatusModels")
    fun `GIVEN position on first emission WHEN model created THEN its state is mirrored to the backend`(
        model: ProtocolStatusModel,
    ) = runTest {
        // Arrange
        stubStatus(status(isActive = model.isActive, isInitialized = model.isInitialized).some())

        // Act
        createModel()
        advanceUntilIdle()

        // Assert
        coVerify(exactly = model.expectedActivateCalls) { activateUseCase(userWalletId, token, SOURCE_ADDRESS) }
        coVerify(exactly = model.expectedDeactivateCalls) { deactivateUseCase(token, SOURCE_ADDRESS) }
    }

    @Test
    fun `GIVEN pending yield operation WHEN status emitted THEN protocol status not sent`() = runTest {
        // Arrange
        stubStatus(status(isActive = true, effectiveProtocolBalance = BigDecimal.TEN).some())
        every {
            yieldSupplyRepository.getTokenProtocolPendingStatus(any(), any())
        } returns YieldSupplyPendingStatus.Enter(txIds = listOf("0xenter"))

        // Act
        createModel()
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 0) { activateUseCase(any(), any(), any()) }
        coVerify(exactly = 0) { deactivateUseCase(any(), any()) }
    }

    @Test
    fun `GIVEN deposit settling after pending marker cleared WHEN active status emitted THEN not activated`() =
        runTest {
            // Arrange
            stubStatus(status(isActive = true, effectiveProtocolBalance = BigDecimal.TEN).some())
            every { pendingTracker.hasPendingDeposit(userWalletId, token.id) } returns true

            // Act
            createModel()
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 0) { activateUseCase(any(), any(), any()) }
        }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `GIVEN cached status WHEN status emitted THEN protocol status not sent`(isActive: Boolean) = runTest {
        // Arrange
        stubStatus(status(isActive = isActive, isInitialized = true, networkSource = StatusSource.CACHE).some())

        // Act
        createModel()
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 0) { activateUseCase(any(), any(), any()) }
        coVerify(exactly = 0) { deactivateUseCase(any(), any()) }
    }

    @Test
    fun `GIVEN cached active position on actual network WHEN status emitted THEN protocol status not sent`() =
        runTest {
            // Arrange
            stubStatus(positionStatus(positionSource = StatusSource.CACHE).some())

            // Act
            createModel()
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 0) { activateUseCase(any(), any(), any()) }
        }

    @Test
    fun `GIVEN actual active position on actual network WHEN status emitted THEN activates protocol`() = runTest {
        // Arrange
        stubStatus(positionStatus(positionSource = StatusSource.ACTUAL).some())

        // Act
        createModel()
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 1) { activateUseCase(userWalletId, token, SOURCE_ADDRESS) }
    }

    @Test
    fun `GIVEN missing network address WHEN status emitted THEN protocol status not sent`() = runTest {
        // Arrange — a Loading value carries no network address, so the side-effect must short-circuit
        stubStatus(CryptoCurrencyStatus(currency = token, value = CryptoCurrencyStatus.Loading).some())

        // Act
        createModel()
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 0) { activateUseCase(any(), any(), any()) }
        coVerify(exactly = 0) { deactivateUseCase(any(), any()) }
    }

    @Test
    fun `GIVEN latest status loaded WHEN onStartEarningClick THEN pushes yield entry route`() = runTest {
        // Arrange
        val model = createModel()
        advanceUntilIdle()
        val routeSlot = slot<FeatureEntry>()

        // Act
        model.onStartEarningClick()

        // Assert
        verify { router.push(capture(routeSlot), any()) }
        val route = routeSlot.captured as YieldSupplyFeatureEntry
        assertThat(route.userWalletId).isEqualTo(userWalletId)
        assertThat(route.cryptoCurrency).isEqualTo(token)
        assertThat(route.apy).isEqualTo("5")
    }

    @Test
    fun `GIVEN processing state WHEN onStartEarningClick THEN pushes route with empty apy`() = runTest {
        // Arrange — Processing state has no apy field, so the route apy collapses to empty
        coEvery { enterStatusUseCase(any(), any()) } returns YieldSupplyPendingStatus.Enter(txIds = listOf("0x1")).right()
        val model = createModel()
        advanceUntilIdle()
        val routeSlot = slot<FeatureEntry>()

        // Act
        model.onStartEarningClick()

        // Assert
        verify { router.push(capture(routeSlot), any()) }
        assertThat((routeSlot.captured as YieldSupplyFeatureEntry).apy).isEmpty()
    }

    @Test
    fun `GIVEN no latest status WHEN onActiveClick THEN does not navigate`() = runTest {
        // Arrange — currency status never resolves, so latestCryptoCurrencyStatus stays null
        stubStatus(none())
        val model = createModel()
        advanceUntilIdle()

        // Act
        model.onActiveClick()

        // Assert
        verify(exactly = 0) { router.push(any(), any()) }
    }

    @Test
    fun `GIVEN latest status loaded WHEN onLearnMoreClick THEN pushes stories route`() = runTest {
        // Arrange
        val model = createModel()
        advanceUntilIdle()
        val routeSlot = slot<FeatureEntry>()

        // Act
        model.onLearnMoreClick()

        // Assert
        verify { router.push(capture(routeSlot), any()) }
        val route = routeSlot.captured as StoriesFeatureEntry
        assertThat(route.storyId).isEqualTo(StoryContentIds.STORY_FIRST_TIME_YIELD_PROMO.id)
        assertThat(route.screenSource).isEqualTo("TokenDetails")
        assertThat(route.nextScreen).isInstanceOf(YieldSupplyFeatureEntry::class.java)
    }

    @Nested
    inner class AvailableButtonText {

        @Test
        fun `GIVEN treatment WHEN available block built THEN button shows Enable`() = runTest {
            // Arrange
            every { getButtonVariantUseCase() } returns YieldModeButtonVariant.TREATMENT

            // Act
            val model = createModel()
            advanceUntilIdle()

            // Assert
            assertThat(model.buttonText()).isEqualTo(resourceReference(CoreResR.string.common_enable))
            verify(exactly = 1) { getButtonVariantUseCase() }
        }

        @Test
        fun `GIVEN control WHEN available block built THEN button shows More`() = runTest {
            // Arrange
            every { getButtonVariantUseCase() } returns YieldModeButtonVariant.CONTROL

            // Act
            val model = createModel()
            advanceUntilIdle()

            // Assert
            assertThat(model.buttonText()).isEqualTo(resourceReference(CoreResR.string.common_more))
            verify(exactly = 1) { getButtonVariantUseCase() }
        }

        @Test
        fun `GIVEN Money account WHEN available block built THEN button shows More without reading the variant`() =
            runTest {
                // Arrange
                val statusResolver: YieldSupplyCurrencyStatusResolver = mockk {
                    every { observe(userWalletId, token, AccountKind.Money) } returns
                        flowOf(status(isActive = false).some())
                }
                every { getButtonVariantUseCase() } returns YieldModeButtonVariant.TREATMENT

                // Act
                val model = createModel(account = AccountKind.Money, statusResolver = statusResolver)
                advanceUntilIdle()

                // Assert
                assertThat(model.buttonText()).isEqualTo(resourceReference(CoreResR.string.common_more))
                verify(exactly = 0) { getButtonVariantUseCase() }
            }

        @Test
        fun `GIVEN boost promo WHEN block built THEN variant not read`() = runTest {
            // Arrange
            coEvery { isBoostPromoEnabledUseCase(any(), any()) } returns true.right()
            every { getButtonVariantUseCase() } returns YieldModeButtonVariant.TREATMENT

            // Act
            val model = createModel()
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value).isInstanceOf(EarnBlockUM.Promo::class.java)
            verify(exactly = 0) { getButtonVariantUseCase() }
        }

        @Test
        fun `GIVEN Yield Mode enabled WHEN block built THEN variant not read`() = runTest {
            // Arrange
            stubStatus(status(isActive = true, effectiveProtocolBalance = BigDecimal.TEN).some())

            // Act
            val model = createModel()
            advanceUntilIdle()

            // Assert
            assertThat(model.uiStateLegacy.value).isInstanceOf(YieldSupplyUM.Content::class.java)
            verify(exactly = 0) { getButtonVariantUseCase() }
        }

        @Test
        fun `GIVEN inactive market WHEN status emitted THEN variant not read`() = runTest {
            // Arrange
            coEvery { getTokenStatusUseCase(any()) } returns marketToken(isActive = false).right()

            // Act
            val model = createModel()
            advanceUntilIdle()

            // Assert
            assertThat(model.uiStateLegacy.value).isEqualTo(YieldSupplyUM.Unavailable)
            assertThat(model.uiState.value).isNull()
            verify(exactly = 0) { getButtonVariantUseCase() }
        }

        @Test
        fun `GIVEN variant changes after the block appeared WHEN block rebuilt THEN text stays and variant read once`() =
            runTest {
                // Arrange
                val firstList: AccountStatusList = mockk()
                val secondList: AccountStatusList = mockk()
                val statusLists = MutableStateFlow(firstList)
                every { accountStatusListSupplier(userWalletId) } returns statusLists
                stubStatus(status(isActive = false, amount = BigDecimal.TEN).some(), firstList)
                stubStatus(status(isActive = false, amount = BigDecimal.ONE).some(), secondList)
                coEvery { getTokenStatusUseCase(any()) } returnsMany listOf(
                    marketToken(isActive = true, apy = BigDecimal("5")).right(),
                    marketToken(isActive = true, apy = BigDecimal("6")).right(),
                )
                every { getButtonVariantUseCase() } returnsMany listOf(
                    YieldModeButtonVariant.CONTROL,
                    YieldModeButtonVariant.TREATMENT,
                )
                val model = createModel()
                advanceUntilIdle()
                val firstBlock = model.uiState.value

                // Act
                statusLists.value = secondList
                advanceUntilIdle()

                // Assert
                assertThat(model.uiState.value).isNotEqualTo(firstBlock)
                assertThat((model.uiStateLegacy.value as YieldSupplyUM.Available).apy).isEqualTo("6")
                assertThat(model.buttonText()).isEqualTo(resourceReference(CoreResR.string.common_more))
                verify(exactly = 1) { getButtonVariantUseCase() }
            }

        @Test
        fun `GIVEN pending enter WHEN block built THEN variant not read`() = runTest {
            // Arrange
            coEvery { enterStatusUseCase(any(), any()) } returns
                YieldSupplyPendingStatus.Enter(txIds = listOf("0x1")).right()

            // Act
            val model = createModel()
            advanceUntilIdle()

            // Assert
            assertThat(model.uiStateLegacy.value).isEqualTo(YieldSupplyUM.Processing.Enter)
            verify(exactly = 0) { getButtonVariantUseCase() }
        }
    }

    private fun jointToken(): CryptoCurrency.Token {
        val jointPath = Network.DerivationPath.Joint(value = "m/44'/60'/888888'/0/0")

        return token.copy(
            network = token.network.copy(
                id = Network.ID(value = "ethereum", derivationPath = jointPath),
                derivationPath = jointPath,
            ),
        )
    }

    private fun jointStatusResolver(status: CryptoCurrencyStatus): YieldSupplyCurrencyStatusResolver = mockk {
        every { observe(userWalletId, status.currency, any()) } returns flowOf(status.some())
        every { observeJointAccount(userWalletId, status.currency) } returns flowOf(jointAccount)
    }

    private fun stubStatus(option: Option<CryptoCurrencyStatus>, list: AccountStatusList = accountStatusList) {
        every {
            with(CryptoCurrencyStatusOperations) { list.getCryptoCurrencyStatus(any<CryptoCurrency>()) }
        } returns option
    }

    private fun TestScope.createModel(
        currency: CryptoCurrency = token,
        account: AccountKind = AccountKind.Portfolio,
        statusResolver: YieldSupplyCurrencyStatusResolver = portfolioCurrencyStatusResolver(accountStatusListSupplier),
    ): YieldSupplyModel = YieldSupplyModel(
        paramsContainer = MutableParamsContainer(
            YieldSupplyComponent.Params(userWalletId = userWalletId, cryptoCurrency = currency, account = account),
        ),
        dispatchers = createDispatchers(),
        analyticsEventsHandler = analytics,
        router = router,
        getSelectedAppCurrencyUseCase = getSelectedAppCurrencyUseCase,
        getUserWalletUseCase = getUserWalletUseCase,
        currencyStatusResolver = statusResolver,
        singleNetworkStatusFetcher = singleNetworkStatusFetcher,
        nonPortfolioCurrenciesFetcher = nonPortfolioCurrenciesFetcher,
        yieldModuleStatusFetcher = yieldModuleStatusFetcher,
        yieldSupplyGetTokenStatusUseCase = getTokenStatusUseCase,
        yieldSupplyIsAvailableUseCase = isAvailableUseCase,
        yieldSupplyActivateUseCase = activateUseCase,
        yieldSupplyDeactivateUseCase = deactivateUseCase,
        yieldSupplyEnterStatusUseCase = enterStatusUseCase,
        yieldSupplyRepository = yieldSupplyRepository,
        yieldSupplyEnterStatusFlowUseCase = enterStatusFlowUseCase,
        yieldSupplyPendingTracker = pendingTracker,
        yieldSupplyMinAmountUseCase = minAmountUseCase,
        yieldSupplyGetDustMinAmountUseCase = getDustMinAmountUseCase,
        isYieldBoostPromoEnabledForTokenUseCase = isBoostPromoEnabledUseCase,
        getBoostedApyUseCase = getBoostedApyUseCase,
        boostStoryPreloader = boostStoryPreloader,
        getYieldModeButtonVariantUseCase = getButtonVariantUseCase,
        getJointYieldSwitchUseCase = getJointYieldSwitchUseCase,
    )

    private fun YieldSupplyModel.buttonText(): TextReference {
        val block = uiState.value as EarnBlockUM.Content
        return (block.trailingUM as EarnBlockUM.TrailingUM.Button).text
    }

    private fun TestScope.createDispatchers(): TestingCoroutineDispatcherProvider {
        val dispatcher = StandardTestDispatcher(testScheduler)
        return TestingCoroutineDispatcherProvider(
            main = dispatcher,
            mainImmediate = dispatcher,
            io = dispatcher,
            default = dispatcher,
            single = dispatcher,
        )
    }

    private fun status(
        currency: CryptoCurrency = token,
        isActive: Boolean = false,
        isInitialized: Boolean = isActive,
        isAllowedToSpend: Boolean = true,
        amount: BigDecimal = BigDecimal.TEN,
        effectiveProtocolBalance: BigDecimal? = BigDecimal.ONE,
        fiatRate: BigDecimal? = BigDecimal.ONE,
        networkSource: StatusSource = StatusSource.ACTUAL,
        address: String = SOURCE_ADDRESS,
    ): CryptoCurrencyStatus = CryptoCurrencyStatus(
        currency = currency,
        value = CryptoCurrencyStatus.Custom(
            amount = amount,
            fiatAmount = amount,
            fiatRate = fiatRate,
            priceChange = BigDecimal.ZERO,
            contributions = listOf(
                YieldSupplyContribution(
                    status = YieldSupplyStatus(
                        isActive = isActive,
                        isInitialized = isInitialized,
                        isAllowedToSpend = isAllowedToSpend,
                        effectiveProtocolBalance = effectiveProtocolBalance,
                    ),
                    source = StatusSource.ACTUAL,
                ),
            ),
            hasCurrentNetworkTransactions = false,
            pendingTransactions = emptySet(),
            networkAddress = NetworkAddress.Single(
                defaultAddress = NetworkAddress.Address(value = address, type = NetworkAddress.Address.Type.Primary),
            ),
            sources = CryptoCurrencyStatus.Sources(networkSource = networkSource),
        ),
    )

    /** An active Yield Module position read with [positionSource] */
    private fun positionStatus(positionSource: StatusSource): CryptoCurrencyStatus {
        val base = status(isActive = true, effectiveProtocolBalance = BigDecimal.TEN)
        val value = base.value as CryptoCurrencyStatus.Custom
        val position = (value.contributions.single() as YieldSupplyContribution).copy(source = positionSource)

        return base.copy(
            value = value.copy(
                contributions = listOf(position),
                sources = value.sources.copy(contributionSources = listOf(positionSource)),
            ),
        )
    }

    private fun marketToken(isActive: Boolean, apy: BigDecimal = BigDecimal("5")): YieldMarketToken = YieldMarketToken(
        tokenAddress = "0xToken",
        chainId = 1,
        apy = apy,
        isActive = isActive,
        maxFeeNative = BigDecimal.ZERO,
        maxFeeUSD = BigDecimal.ZERO,
        backendId = "ethereum",
    )

    private fun token(): CryptoCurrency.Token = CryptoCurrency.Token(
        id = CryptoCurrency.ID(
            prefix = CryptoCurrency.ID.Prefix.TOKEN_PREFIX,
            body = CryptoCurrency.ID.Body.NetworkId("ethereum"),
            suffix = CryptoCurrency.ID.Suffix.RawID("ethereum"),
        ),
        network = network(),
        name = "TEST_TOKEN",
        symbol = "TTK",
        decimals = 6,
        iconUrl = null,
        isCustom = false,
        contractAddress = "0xToken",
    )

    private fun coin(): CryptoCurrency.Coin = CryptoCurrency.Coin(
        id = CryptoCurrency.ID(
            prefix = CryptoCurrency.ID.Prefix.COIN_PREFIX,
            body = CryptoCurrency.ID.Body.NetworkId("ethereum"),
            suffix = CryptoCurrency.ID.Suffix.RawID("ethereum"),
        ),
        network = network(),
        name = "TEST_COIN",
        symbol = "ETH",
        decimals = 18,
        iconUrl = null,
        isCustom = false,
    )

    private fun network(): Network {
        val derivationPath = Network.DerivationPath.None
        return Network(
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
    }

    data class ProtocolStatusModel(
        val isActive: Boolean,
        val isInitialized: Boolean,
        val expectedActivateCalls: Int,
        val expectedDeactivateCalls: Int,
    )

    private companion object {
        const val SOURCE_ADDRESS = "0x1111111111111111111111111111111111111111"

        @JvmStatic
        fun protocolStatusModels() = listOf(
            ProtocolStatusModel(
                isActive = true,
                isInitialized = true,
                expectedActivateCalls = 1,
                expectedDeactivateCalls = 0,
            ),
            // Entered and left: initialized stays set on-chain
            ProtocolStatusModel(
                isActive = false,
                isInitialized = true,
                expectedActivateCalls = 0,
                expectedDeactivateCalls = 1,
            ),
            // Never entered
            ProtocolStatusModel(
                isActive = false,
                isInitialized = false,
                expectedActivateCalls = 0,
                expectedDeactivateCalls = 0,
            ),
        )
    }
}