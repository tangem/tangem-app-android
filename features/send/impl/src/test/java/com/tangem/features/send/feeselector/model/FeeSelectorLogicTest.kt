package com.tangem.features.send.feeselector.model

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import arrow.core.toOption
import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Amount
import com.tangem.blockchain.common.transaction.Fee
import com.tangem.blockchain.common.transaction.TransactionFee
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.domain.account.models.AccountStatusList
import com.tangem.domain.account.status.supplier.SingleAccountStatusListSupplier
import com.tangem.domain.account.status.utils.CryptoCurrencyStatusOperations
import com.tangem.domain.account.status.utils.CryptoCurrencyStatusOperations.getCoinStatus
import com.tangem.domain.appcurrency.GetSelectedAppCurrencyUseCase
import com.tangem.domain.appcurrency.model.AppCurrency
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.transaction.error.GetFeeError
import com.tangem.domain.transaction.models.AvailableFeeTokens
import com.tangem.domain.transaction.models.TransactionFeeExtended
import com.tangem.domain.transaction.usecase.IsFeeApproximateUseCase
import com.tangem.domain.transaction.usecase.gasless.GetAvailableFeeTokensUseCase
import com.tangem.domain.transaction.usecase.gasless.IsEvmGaslessFeeSupportedForNetwork
import com.tangem.domain.wallets.usecase.GetUserWalletUseCase
import com.tangem.features.send.api.analytics.CommonSendAnalyticEvents
import com.tangem.features.send.api.subcomponents.feeSelector.entity.FeeExtraInfo
import com.tangem.features.send.api.subcomponents.feeSelector.entity.FeeItem
import com.tangem.features.send.api.subcomponents.feeSelector.entity.FeeNonce
import com.tangem.features.send.api.subcomponents.feeSelector.entity.FeeSelectorData
import com.tangem.features.send.api.subcomponents.feeSelector.entity.FeeSelectorUM
import com.tangem.features.send.api.subcomponents.feeSelector.params.FeeSelectorParams
import com.tangem.features.send.api.subcomponents.feeSelector.params.FeeSelectorParams.FeeStateConfiguration
import com.tangem.features.send.api.subcomponents.feeSelector.params.SponsoredFeeAvailability
import com.tangem.features.send.api.subcomponents.feeSelector.FeeSelectorCheckReloadListener
import com.tangem.features.send.api.subcomponents.feeSelector.FeeSelectorCheckReloadTrigger
import com.tangem.features.send.api.subcomponents.feeSelector.FeeSelectorReloadListener
import com.tangem.features.send.api.subcomponents.feeSelector.analytics.CommonSendFeeAnalyticEvents
import com.tangem.features.send.loadedStatus
import com.tangem.test.core.ProvideTestModels
import io.mockk.MockKAnnotations
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import io.mockk.verify
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import org.junit.jupiter.params.provider.ValueSource
import java.math.BigDecimal

@OptIn(ExperimentalCoroutinesApi::class)
internal class FeeSelectorLogicTest {

    private val testUserWalletId = UserWalletId("1234567890ABCDEF")
    private val coinStatus: CryptoCurrencyStatus = loadedStatus(mockk<CryptoCurrency.Coin>(relaxed = true))
    private val tokenStatus: CryptoCurrencyStatus = loadedStatus(mockk<CryptoCurrency.Token>(relaxed = true))
    private val tronTokenStatus: CryptoCurrencyStatus = loadedStatus(
        mockk<CryptoCurrency.Token>(relaxed = true) {
            every { network.rawId } returns "tron"
        },
    )
    private val trxCoinStatus: CryptoCurrencyStatus = loadedStatus(
        mockk<CryptoCurrency.Coin>(relaxed = true) {
            every { network.rawId } returns "tron"
        },
    )

    private val isFeeApproximateUseCase: IsFeeApproximateUseCase = mockk(relaxed = true)
    private val getSelectedAppCurrencyUseCase: GetSelectedAppCurrencyUseCase = mockk(relaxed = true)
    private val feeSelectorReloadListener: FeeSelectorReloadListener = mockk(relaxed = true)
    private val feeSelectorCheckReloadListener: FeeSelectorCheckReloadListener = mockk(relaxed = true)
    private val feeSelectorCheckReloadTrigger: FeeSelectorCheckReloadTrigger = mockk(relaxed = true)
    private val feeSelectorAlertFactory: FeeSelectorAlertFactory = mockk(relaxed = true)
    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxed = true)
    private val singleAccountStatusListSupplier: SingleAccountStatusListSupplier = mockk(relaxed = true)
    private val getUserWalletUseCase: GetUserWalletUseCase = mockk(relaxed = true)
    private val getAvailableFeeTokensUseCase: GetAvailableFeeTokensUseCase = mockk(relaxed = true)
    private val isEvmGaslessFeeSupportedForNetwork: IsEvmGaslessFeeSupportedForNetwork = mockk(relaxed = true)

    private val onLoadFee: suspend () -> Either<GetFeeError, TransactionFee> = mockk()
    private val onLoadFeeExtended: suspend (CryptoCurrencyStatus?) -> Either<GetFeeError, TransactionFeeExtended> =
        mockk()

    private val checkReloadTriggerFlow = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private val reloadTriggerFlow = MutableSharedFlow<FeeSelectorData>(extraBufferCapacity = 1)

    @BeforeEach
    fun setUp() {
        MockKAnnotations.init(this)
        // PER_CLASS parameterized nested classes reuse one instance — reset recorded calls between rows.
        clearMocks(
            analyticsEventHandler,
            onLoadFee,
            onLoadFeeExtended,
            answers = false,
            recordedCalls = true,
            childMocks = false,
        )
        coEvery { onLoadFee() } returns GetFeeError.UnknownError.left()
        coEvery { onLoadFeeExtended(any()) } returns GetFeeError.UnknownError.left()
        coEvery { getSelectedAppCurrencyUseCase.invokeSync() } returns AppCurrency.Default.right()
        every { feeSelectorReloadListener.reloadTriggerFlow } returns reloadTriggerFlow
        every { feeSelectorReloadListener.loadingStateTriggerFlow } returns emptyFlow()
        every { feeSelectorCheckReloadListener.checkReloadTriggerFlow } returns checkReloadTriggerFlow
        every { isEvmGaslessFeeSupportedForNetwork(any()) } returns false
        every { isFeeApproximateUseCase(any(), any()) } returns false
    }

    @Nested
    inner class CallLoadFee {

        @Test
        fun `GIVEN gasless disabled WHEN load fee THEN use basic onLoadFee only`() =
            runTest(UnconfinedTestDispatcher()) {
                // Act — init triggers loadFee()
                buildModel(gaslessEnabled = false)
                advanceUntilIdle()

                // Assert
                coVerify(exactly = 1) { onLoadFee() }
                coVerify(exactly = 0) { onLoadFeeExtended(any()) }
            }

        @Test
        fun `GIVEN gasless not enough funds WHEN load fee THEN surface error without basic fallback`() =
            runTest(UnconfinedTestDispatcher()) {
                // Arrange
                coEvery { onLoadFeeExtended(any()) } returns GetFeeError.GaslessError.NotEnoughFunds.left()

                // Act
                val sut = buildModel(gaslessEnabled = true)
                advanceUntilIdle()

                // Assert
                coVerify(exactly = 1) { onLoadFeeExtended(any()) }
                coVerify(exactly = 0) { onLoadFee() }
                assertThat(sut.uiState.value).isInstanceOf(FeeSelectorUM.Error::class.java)
            }

        @Test
        fun `GIVEN gasless generic error WHEN load fee THEN fallback to basic and show only speed option`() =
            runTest(UnconfinedTestDispatcher()) {
                // Arrange
                coEvery { onLoadFeeExtended(any()) } returns GetFeeError.GaslessError.NetworkIsNotSupported.left()
                coEvery { onLoadFee() } returns GetFeeError.UnknownError.left()

                // Act
                val sut = buildModel(gaslessEnabled = true)
                advanceUntilIdle()

                // Assert
                coVerify(exactly = 1) { onLoadFeeExtended(any()) }
                coVerify(exactly = 1) { onLoadFee() }
                assertThat(sut.shouldShowOnlySpeedOption.value).isTrue()
            }

        @Test
        fun `GIVEN gasless fell back to the native fee WHEN fee reloads THEN gasless is quoted again`() =
            runTest(UnconfinedTestDispatcher()) {
                // Arrange — the automatic quote fails, the block settles on the basic native fee
                coEvery { onLoadFeeExtended(any()) } returns GetFeeError.GaslessError.YieldBalanceUnavailable.left()
                coEvery { onLoadFee() } returns singleFee().right()
                buildModel(gaslessEnabled = true, nativeFeeCurrency = true)
                advanceUntilIdle()

                // Act — the amount changed, the fee is reloaded
                reloadTriggerFlow.tryEmit(FeeSelectorData())
                advanceUntilIdle()

                // Assert — the token fee is quoted on every reload, not abandoned after the first fallback
                coVerify(exactly = 2) { onLoadFeeExtended(null) }
            }

        @Test
        fun `GIVEN token picked in the bottom sheet WHEN fee reloads THEN quote that token`() =
            runTest(UnconfinedTestDispatcher()) {
                // Arrange — the sheet runs its own selector and hands the pick back as state
                coEvery { onLoadFeeExtended(any()) } returns GetFeeError.GaslessError.YieldBalanceUnavailable.left()
                coEvery { onLoadFee() } returns singleFee().right()
                val sut = buildModel(gaslessEnabled = true, nativeFeeCurrency = true)
                advanceUntilIdle()
                sut.uiState.value = contentState(
                    selected = FeeItem.Market(realFee()),
                    normalValue = "0.001",
                    feeCurrency = tokenStatus,
                    isFeeTokenSelectedByUser = true,
                )
                clearMocks(onLoadFee, onLoadFeeExtended, answers = false, recordedCalls = true, childMocks = false)

                // Act
                reloadTriggerFlow.tryEmit(FeeSelectorData())
                advanceUntilIdle()

                // Assert
                coVerify(exactly = 1) { onLoadFeeExtended(tokenStatus) }
                coVerify(exactly = 0) { onLoadFee() }
            }

        @Test
        fun `GIVEN token picked by user WHEN gasless fails THEN keep the token and surface the error`() =
            runTest(UnconfinedTestDispatcher()) {
                // Arrange
                coEvery { onLoadFeeExtended(any()) } returns GetFeeError.GaslessError.YieldBalanceUnavailable.left()
                coEvery { onLoadFee() } returns singleFee().right()
                val sut = buildModel(gaslessEnabled = true, nativeFeeCurrency = true)
                advanceUntilIdle()
                clearMocks(onLoadFee, onLoadFeeExtended, answers = false, recordedCalls = true, childMocks = false)

                // Act
                sut.onTokenSelected(tokenStatus)
                advanceUntilIdle()

                // Assert — the fee stays on the picked token instead of silently returning to the coin
                coVerify(exactly = 1) { onLoadFeeExtended(tokenStatus) }
                coVerify(exactly = 0) { onLoadFee() }
                assertThat(sut.uiState.value).isInstanceOf(FeeSelectorUM.Error::class.java)
            }

        @Test
        fun `GIVEN token picked by user AND state reset to loading WHEN fee reloads THEN the token is not pinned`() =
            runTest(UnconfinedTestDispatcher()) {
                // Arrange
                coEvery { onLoadFeeExtended(any()) } returns GetFeeError.GaslessError.YieldBalanceUnavailable.left()
                coEvery { onLoadFee() } returns singleFee().right()
                val sut = buildModel(gaslessEnabled = true, nativeFeeCurrency = true)
                advanceUntilIdle()
                sut.onTokenSelected(tokenStatus)
                advanceUntilIdle()
                clearMocks(onLoadFee, onLoadFeeExtended, answers = false, recordedCalls = true, childMocks = false)

                // Act
                sut.uiState.value = FeeSelectorUM.Loading
                reloadTriggerFlow.emit(FeeSelectorData())
                advanceUntilIdle()

                // Assert
                coVerify(exactly = 1) { onLoadFeeExtended(null) }
                coVerify(exactly = 0) { onLoadFeeExtended(tokenStatus) }
            }

        @Test
        fun `GIVEN native coin picked by user WHEN load fee THEN quote the basic fee`() =
            runTest(UnconfinedTestDispatcher()) {
                // Arrange — settle on a loaded block first, the selector is only reachable from there
                coEvery { onLoadFeeExtended(any()) } returns GetFeeError.GaslessError.YieldBalanceUnavailable.left()
                coEvery { onLoadFee() } returns singleFee().right()
                coEvery { singleAccountStatusListSupplier.getSyncOrNull(any<UserWalletId>()) } returns null
                val sut = buildModel(gaslessEnabled = true)
                advanceUntilIdle()
                clearMocks(onLoadFee, onLoadFeeExtended, answers = false, recordedCalls = true, childMocks = false)

                // Act
                sut.onTokenSelected(coinStatus)
                advanceUntilIdle()

                // Assert
                coVerify(exactly = 1) { onLoadFee() }
                coVerify(exactly = 0) { onLoadFeeExtended(any()) }
            }

        @Test
        fun `GIVEN gasless success WHEN load fee THEN use extended and clear speed-only option`() =
            runTest(UnconfinedTestDispatcher()) {
                // Arrange — populateExtendedFee then fails (token not found) but the dispatch decision is already made
                val feeExtended = TransactionFeeExtended(
                    transactionFee = singleFee(),
                    feeTokenId = mockk(relaxed = true), // != feeCryptoCurrencyStatus.currency.id -> token lookup
                )
                coEvery { onLoadFeeExtended(any()) } returns feeExtended.right()
                coEvery { singleAccountStatusListSupplier.getSyncOrNull(any<UserWalletId>()) } returns null

                // Act
                val sut = buildModel(gaslessEnabled = true)
                advanceUntilIdle()

                // Assert
                coVerify(exactly = 1) { onLoadFeeExtended(any()) }
                assertThat(sut.shouldShowOnlySpeedOption.value).isFalse()
            }

        @Test
        fun `GIVEN fee quoted in the sent token outside the portfolio WHEN load fee THEN the sent token pays`() =
            runTest(UnconfinedTestDispatcher()) {
                // Arrange
                val feeExtended = TransactionFeeExtended(
                    transactionFee = singleFee(),
                    feeTokenId = tokenStatus.currency.id,
                )
                coEvery { onLoadFeeExtended(any()) } returns feeExtended.right()
                coEvery { singleAccountStatusListSupplier.getSyncOrNull(any<UserWalletId>()) } returns null
                every { getUserWalletUseCase(any<UserWalletId>()) } returns mockk<UserWallet>(relaxed = true).right()
                coEvery { getAvailableFeeTokensUseCase(any(), any(), any(), any(), any()) } returns AvailableFeeTokens(
                    tokens = listOf(coinStatus, tokenStatus),
                ).right()

                // Act
                val sut = buildModel(gaslessEnabled = true, nativeFeeCurrency = true)
                advanceUntilIdle()

                // Assert
                val state = sut.uiState.value as FeeSelectorUM.Content
                assertThat(state.feeExtraInfo.feeCryptoCurrencyStatus).isEqualTo(tokenStatus)
            }

        @Test
        fun `GIVEN an offered token cannot cover the fee WHEN load fee THEN it is reported as not enough`() =
            runTest(UnconfinedTestDispatcher()) {
                // Arrange
                val feeExtended = TransactionFeeExtended(
                    transactionFee = singleFee(),
                    feeTokenId = tokenStatus.currency.id,
                )
                coEvery { onLoadFeeExtended(any()) } returns feeExtended.right()
                every { getUserWalletUseCase(any<UserWalletId>()) } returns mockk<UserWallet>(relaxed = true).right()
                coEvery { getAvailableFeeTokensUseCase(any(), any(), any(), any(), any()) } returns AvailableFeeTokens(
                    tokens = listOf(coinStatus, tokenStatus),
                    notEnoughForFeeIds = setOf(coinStatus.currency.id),
                ).right()

                // Act
                val sut = buildModel(gaslessEnabled = true)
                advanceUntilIdle()

                // Assert
                val state = sut.uiState.value as FeeSelectorUM.Content
                assertThat(state.feeExtraInfo.availableFeeCurrencies)
                    .containsExactly(coinStatus, tokenStatus)
                    .inOrder()
                assertThat(state.feeExtraInfo.notEnoughForFeeCurrencies).containsExactly(coinStatus.currency.id)
            }

        @Test
        fun `GIVEN a hidden fee token WHEN load fee THEN fee tokens are asked to hide it`() =
            runTest(UnconfinedTestDispatcher()) {
                // Arrange
                val feeExtended = TransactionFeeExtended(
                    transactionFee = singleFee(),
                    feeTokenId = tokenStatus.currency.id,
                )
                coEvery { onLoadFeeExtended(any()) } returns feeExtended.right()
                every { getUserWalletUseCase(any<UserWalletId>()) } returns mockk<UserWallet>(relaxed = true).right()
                every { isEvmGaslessFeeSupportedForNetwork(any()) } returns true
                coEvery { singleAccountStatusListSupplier.getSyncOrNull(any<UserWalletId>()) } returns null
                coEvery { getAvailableFeeTokensUseCase(any(), any(), any(), any(), any()) } returns AvailableFeeTokens(
                    tokens = listOf(coinStatus, tokenStatus),
                ).right()
                val params = FeeSelectorParams.FeeSelectorDetailsParams(
                    state = FeeSelectorUM.Loading,
                    userWalletId = testUserWalletId,
                    onLoadFeeExtended = onLoadFeeExtended,
                    onLoadFee = onLoadFee,
                    cryptoCurrencyStatus = tokenStatus,
                    feeCryptoCurrencyStatus = coinStatus,
                    feeStateConfiguration = FeeStateConfiguration.None,
                    feeDisplaySource = FeeSelectorParams.FeeDisplaySource.Screen,
                    analyticsCategoryName = "test_fee",
                    analyticsSendSource = CommonSendAnalyticEvents.CommonSendSource.Earning,
                    callback = mockk(),
                    hiddenFeeTokenId = tokenStatus.currency.id,
                )

                // Act
                createLogic(params)
                advanceUntilIdle()

                // Assert
                coVerify {
                    getAvailableFeeTokensUseCase(
                        userWallet = any(),
                        network = any(),
                        sentCurrencyStatus = any(),
                        nativeFeeAmount = any(),
                        hiddenFeeTokenId = tokenStatus.currency.id,
                    )
                }
            }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class TronGaslessRefusal {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN tron gasless refusal WHEN load fee THEN surface refusal without basic fallback`(
            refusal: GetFeeError,
        ) = runTest(UnconfinedTestDispatcher()) {
            // Arrange
            coEvery { onLoadFeeExtended(any()) } returns refusal.left()

            // Act
            val sut = buildModel(gaslessEnabled = true)
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 0) { onLoadFee() }
            assertThat(sut.uiState.value).isEqualTo(FeeSelectorUM.Error(refusal))
        }

        @ParameterizedTest
        @MethodSource("provideAllowanceRefusalModels")
        fun `GIVEN allowance refusal WHEN load fee THEN fall back to TRX only when payable`(
            model: AllowanceRefusalModel,
        ) = runTest(UnconfinedTestDispatcher()) {
            // Arrange
            val accountStatusList: AccountStatusList = mockk()
            coEvery { onLoadFeeExtended(any()) } returns allowanceRefusal.left()
            coEvery { onLoadFee() } returns model.nativeFee
            coEvery { singleAccountStatusListSupplier.getSyncOrNull(any<UserWalletId>()) } returns accountStatusList
            val trxStatus = model.trxBalance?.let { loadedStatus(trxCoinStatus.currency, balance = BigDecimal(it)) }
            mockkObject(CryptoCurrencyStatusOperations)
            every {
                with(CryptoCurrencyStatusOperations) { accountStatusList.getCoinStatus(any<Network>()) }
            } returns trxStatus.toOption()

            // Act
            val sut = buildModel(gaslessEnabled = true)
            advanceUntilIdle()

            // Assert
            val state = sut.uiState.value
            if (model.expectsNativeFee) {
                assertThat((state as FeeSelectorUM.Content).feeExtraInfo.feeCryptoCurrencyStatus).isEqualTo(trxStatus)
                assertThat(sut.shouldShowOnlySpeedOption.value).isTrue()
            } else {
                assertThat(state).isEqualTo(FeeSelectorUM.Error(allowanceRefusal))
            }
        }

        @AfterEach
        fun unmockStatusOperations() {
            unmockkObject(CryptoCurrencyStatusOperations)
        }

        private fun provideTestModels() = listOf(
            GetFeeError.GaslessError.TronActivationNotEnoughFunds(minimumAmount = BigDecimal(5), tokenSymbol = "USDT"),
            GetFeeError.GaslessError.TronActivationRateLimited(isPerWallet = true),
            GetFeeError.GaslessError.TronActivationRateLimited(isPerWallet = false),
        )

        private fun provideAllowanceRefusalModels() = listOf(
            AllowanceRefusalModel(trxBalance = "10", nativeFee = singleFee("5").right(), expectsNativeFee = true),
            AllowanceRefusalModel(trxBalance = "5", nativeFee = singleFee("5").right(), expectsNativeFee = true),
            AllowanceRefusalModel(trxBalance = "1", nativeFee = singleFee("5").right(), expectsNativeFee = false),
            AllowanceRefusalModel(trxBalance = null, nativeFee = singleFee("5").right(), expectsNativeFee = false),
            AllowanceRefusalModel(
                trxBalance = "10",
                nativeFee = GetFeeError.UnknownError.left(),
                expectsNativeFee = false,
            ),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class NativeFallbackLabel {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN gasless fee fails WHEN load fee THEN native fallback is labelled with a known coin`(
            model: NativeFallbackLabelModel,
        ) = runTest(UnconfinedTestDispatcher()) {
            // Arrange
            val accountStatusList: AccountStatusList = mockk()
            coEvery { onLoadFeeExtended(any()) } returns GetFeeError.GaslessError.YieldBalanceUnavailable.left()
            coEvery { onLoadFee() } returns singleFee().right()
            coEvery { singleAccountStatusListSupplier.getSyncOrNull(any<UserWalletId>()) } returns accountStatusList
            mockkObject(CryptoCurrencyStatusOperations)
            every {
                with(CryptoCurrencyStatusOperations) { accountStatusList.getCoinStatus(any<Network>()) }
            } returns model.networkCoinStatus.toOption()

            // Act
            val sut = buildModel(gaslessEnabled = true, nativeFeeCurrency = model.isFeeCurrencyCoin)
            advanceUntilIdle()

            // Assert
            val state = sut.uiState.value as FeeSelectorUM.Content
            assertThat(state.feeExtraInfo.feeCryptoCurrencyStatus).isEqualTo(model.expected)
        }

        @Test
        fun `GIVEN token fee currency and gasless fee fails WHEN done clicked THEN selected fee reports the coin`() =
            runTest(UnconfinedTestDispatcher()) {
                // Arrange
                val accountStatusList: AccountStatusList = mockk()
                val trxStatus = loadedStatus(
                    mockk<CryptoCurrency.Coin>(relaxed = true) { every { symbol } returns "TRX" },
                )
                coEvery { onLoadFeeExtended(any()) } returns GetFeeError.GaslessError.YieldBalanceUnavailable.left()
                coEvery { onLoadFee() } returns singleFee().right()
                coEvery { singleAccountStatusListSupplier.getSyncOrNull(any<UserWalletId>()) } returns accountStatusList
                mockkObject(CryptoCurrencyStatusOperations)
                every {
                    with(CryptoCurrencyStatusOperations) { accountStatusList.getCoinStatus(any<Network>()) }
                } returns trxStatus.toOption()
                val sut = buildModel(gaslessEnabled = true)
                advanceUntilIdle()

                // Act
                sut.onDoneClick()

                // Assert
                verify(exactly = 1) {
                    analyticsEventHandler.send(
                        match { it is CommonSendFeeAnalyticEvents.SelectedFee && it.params["Fee Token"] == "TRX" },
                    )
                }
            }

        @AfterEach
        fun unmockStatusOperations() {
            unmockkObject(CryptoCurrencyStatusOperations)
        }

        private fun provideTestModels() = listOf(
            NativeFallbackLabelModel(
                isFeeCurrencyCoin = true,
                networkCoinStatus = trxCoinStatus,
                expected = coinStatus,
            ),
            NativeFallbackLabelModel(
                isFeeCurrencyCoin = false,
                networkCoinStatus = trxCoinStatus,
                expected = trxCoinStatus,
            ),
            NativeFallbackLabelModel(isFeeCurrencyCoin = false, networkCoinStatus = null, expected = tokenStatus),
        )
    }

    data class NativeFallbackLabelModel(
        val isFeeCurrencyCoin: Boolean,
        val networkCoinStatus: CryptoCurrencyStatus?,
        val expected: CryptoCurrencyStatus,
    )

    private val allowanceRefusal = GetFeeError.GaslessError.TronAllowanceTooHigh(
        balance = BigDecimal(50),
        required = BigDecimal(51),
        allowance = BigDecimal(49),
    )

    data class AllowanceRefusalModel(
        val trxBalance: String?,
        val nativeFee: Either<GetFeeError, TransactionFee>,
        val expectsNativeFee: Boolean,
    )

    @Nested
    inner class CheckLoadFee {

        @Test
        fun `GIVEN fee reloads successfully WHEN check requested THEN show fee-updated alert`() =
            runTest(UnconfinedTestDispatcher()) {
                // Arrange
                coEvery { onLoadFee() } returns singleFee().right()
                buildModel(gaslessEnabled = false)
                advanceUntilIdle()

                // Act
                checkReloadTriggerFlow.tryEmit(Unit)
                advanceUntilIdle()

                // Assert
                verify(atLeast = 1) { feeSelectorAlertFactory.getFeeUpdatedAlert(any(), any(), any(), any()) }
            }

        @Test
        fun `GIVEN fee reload fails WHEN check requested THEN report failure and show unreachable error`() =
            runTest(UnconfinedTestDispatcher()) {
                // Arrange
                coEvery { onLoadFee() } returns GetFeeError.UnknownError.left()
                buildModel(gaslessEnabled = false)
                advanceUntilIdle()

                // Act
                checkReloadTriggerFlow.tryEmit(Unit)
                advanceUntilIdle()

                // Assert
                coVerify(atLeast = 1) { feeSelectorCheckReloadTrigger.callbackCheckResult(false) }
                verify(atLeast = 1) { feeSelectorAlertFactory.getFeeUnreachableErrorState(any()) }
            }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class OnFeeItemSelected {

        @ParameterizedTest
        @ProvideTestModels
        fun `WHEN fee item selected THEN send custom-fee analytics only for custom`(model: FeeItemSelectedModel) =
            runTest(UnconfinedTestDispatcher()) {
                // Arrange
                val sut = buildModel(gaslessEnabled = false)
                advanceUntilIdle()

                // Act
                sut.onFeeItemSelected(model.feeItem)

                // Assert
                verify(exactly = model.expectedAnalyticsCalls) {
                    analyticsEventHandler.send(ofType<CommonSendFeeAnalyticEvents.CustomFeeButtonClicked>())
                }
            }

        private fun provideTestModels() = listOf(
            FeeItemSelectedModel(
                feeItem = FeeItem.Custom(fee = realFee(), customValues = persistentListOf()),
                expectedAnalyticsCalls = 1,
            ),
            FeeItemSelectedModel(feeItem = FeeItem.Market(fee = realFee()), expectedAnalyticsCalls = 0),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class OnDoneClick {

        @ParameterizedTest
        @ProvideTestModels
        fun `WHEN done THEN always send selected-fee and gas-price only for edited custom`(model: DoneClickModel) =
            runTest(UnconfinedTestDispatcher()) {
                // Arrange
                val sut = buildModel(gaslessEnabled = false)
                advanceUntilIdle()
                sut.uiState.value = contentState(selected = model.selected, normalValue = model.normalValue)

                // Act
                sut.onDoneClick()

                // Assert
                verify(exactly = 1) { analyticsEventHandler.send(ofType<CommonSendFeeAnalyticEvents.SelectedFee>()) }
                verify(exactly = model.expectedGasPriceCalls) { analyticsEventHandler.send(ofType<CommonSendFeeAnalyticEvents.GasPriceInserter>()) }
            }

        private fun provideTestModels() = listOf(
            // not custom -> no gas-price
            DoneClickModel(
                selected = FeeItem.Market(realFee("0.001")),
                normalValue = "0.001",
                expectedGasPriceCalls = 0
            ),
            // custom but unedited (== normal) -> no gas-price
            DoneClickModel(
                selected = FeeItem.Custom(realFee("0.001"), persistentListOf()),
                normalValue = "0.001",
                expectedGasPriceCalls = 0,
            ),
            // custom edited (!= normal) -> gas-price
            DoneClickModel(
                selected = FeeItem.Custom(realFee("0.005"), persistentListOf()),
                normalValue = "0.001",
                expectedGasPriceCalls = 1,
            ),
        )
    }

    @Nested
    inner class TronGaslessFlowSupport {

        @Test
        fun `GIVEN a flow without tron gasless WHEN load fee THEN use basic onLoadFee only`() =
            runTest(UnconfinedTestDispatcher()) {
                // Act — init triggers loadFee()
                val sut = buildTronModel()
                advanceUntilIdle()

                // Assert
                assertThat(sut.isGaslessEnabled).isFalse()
                coVerify(exactly = 1) { onLoadFee() }
                coVerify(exactly = 0) { onLoadFeeExtended(any()) }
            }

        @Test
        fun `GIVEN a flow with tron gasless WHEN load fee THEN use the extended loader`() =
            runTest(UnconfinedTestDispatcher()) {
                // Act
                val sut = buildTronModel(isTronGaslessSupported = true)
                advanceUntilIdle()

                // Assert
                assertThat(sut.isGaslessEnabled).isTrue()
                coVerify(exactly = 1) { onLoadFeeExtended(any()) }
            }
    }

    @Nested
    inner class CoinContractCall {

        @ParameterizedTest
        @ValueSource(booleans = [false, true])
        fun `GIVEN a coin transaction WHEN load fee THEN gasless only for a contract call with no value`(
            isGaslessForCoinAllowed: Boolean,
        ) = runTest(UnconfinedTestDispatcher()) {
            // Act — init triggers loadFee()
            val sut = buildModel(
                gaslessEnabled = true,
                nativeFeeCurrency = true,
                currencyStatus = coinStatus,
                isGaslessForCoinAllowed = isGaslessForCoinAllowed,
            )
            advanceUntilIdle()

            // Assert
            assertThat(sut.isGaslessEnabled).isEqualTo(isGaslessForCoinAllowed)
            coVerify(exactly = if (isGaslessForCoinAllowed) 0 else 1) { onLoadFee() }
            coVerify(exactly = if (isGaslessForCoinAllowed) 1 else 0) { onLoadFeeExtended(null) }
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class SponsoredFee {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN sponsorship availability WHEN load fee THEN sponsored fee offered and selected by default`(
            model: SponsoredFeeModel,
        ) = runTest(UnconfinedTestDispatcher()) {
            // Arrange
            coEvery { onLoadFee() } returns singleFee().right()

            // Act
            val sut = buildSponsorableModel(availability = model.availability)
            advanceUntilIdle()

            // Assert
            assertThat(sut.uiState.value.toSponsoredFeeResult()).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            SponsoredFeeModel(
                availability = SponsoredFeeAvailability.Unavailable,
                expected = SponsoredFeeResult(isAvailable = false, isSelected = false, fee = BigDecimal("0.001")),
            ),
            SponsoredFeeModel(
                availability = SponsoredFeeAvailability.Available,
                expected = SponsoredFeeResult(isAvailable = true, isSelected = false, fee = BigDecimal("0.001")),
            ),
            SponsoredFeeModel(
                availability = SponsoredFeeAvailability.Preferred,
                expected = SponsoredFeeResult(isAvailable = true, isSelected = true, fee = BigDecimal.ZERO),
            ),
        )

        @Test
        fun `GIVEN sponsorship available WHEN sponsored fee picked THEN it is selected with a zero fee`() =
            runTest(UnconfinedTestDispatcher()) {
                // Arrange
                coEvery { onLoadFee() } returns singleFee().right()
                val sut = buildSponsorableModel(availability = SponsoredFeeAvailability.Available)
                advanceUntilIdle()

                // Act
                sut.onSponsoredFeeSelected()
                advanceUntilIdle()

                // Assert
                assertThat(sut.uiState.value.toSponsoredFeeResult())
                    .isEqualTo(SponsoredFeeResult(isAvailable = true, isSelected = true, fee = BigDecimal.ZERO))
            }

        @Test
        fun `GIVEN sponsorship preferred AND coin picked by user WHEN fee reloads THEN the user pays the fee`() =
            runTest(UnconfinedTestDispatcher()) {
                // Arrange
                coEvery { onLoadFee() } returns singleFee().right()
                val sut = buildSponsorableModel(availability = SponsoredFeeAvailability.Preferred)
                advanceUntilIdle()

                // Act
                sut.onTokenSelected(coinStatus)
                advanceUntilIdle()

                // Assert
                assertThat(sut.uiState.value.toSponsoredFeeResult())
                    .isEqualTo(SponsoredFeeResult(isAvailable = true, isSelected = false, fee = BigDecimal("0.001")))
            }

        @Test
        fun `GIVEN sponsorship preferred AND selector recreated with the coin picked WHEN load fee THEN the user pays`() =
            runTest(UnconfinedTestDispatcher()) {
                // Arrange
                coEvery { onLoadFee() } returns singleFee().right()

                // Act
                val sut = buildSponsorableModel(
                    availability = SponsoredFeeAvailability.Preferred,
                    isSmartGasInitiallyPicked = false,
                )
                advanceUntilIdle()

                // Assert
                assertThat(sut.uiState.value.toSponsoredFeeResult())
                    .isEqualTo(SponsoredFeeResult(isAvailable = true, isSelected = false, fee = BigDecimal("0.001")))
            }

        @Test
        fun `GIVEN sponsored fee picked WHEN sponsorship becomes unavailable THEN the user pays the fee`() =
            runTest(UnconfinedTestDispatcher()) {
                // Arrange
                coEvery { onLoadFee() } returns singleFee().right()
                var availability = SponsoredFeeAvailability.Available
                val sut = buildSponsorableModel(onLoadSponsoredFee = { availability })
                advanceUntilIdle()
                sut.onSponsoredFeeSelected()
                advanceUntilIdle()

                // Act
                availability = SponsoredFeeAvailability.Unavailable
                reloadTriggerFlow.emit(FeeSelectorData())
                advanceUntilIdle()

                // Assert
                assertThat(sut.uiState.value.toSponsoredFeeResult())
                    .isEqualTo(SponsoredFeeResult(isAvailable = false, isSelected = false, fee = BigDecimal("0.001")))
            }

        @Test
        fun `GIVEN sponsored fee picked AND sponsorship briefly unavailable WHEN it returns THEN the pick is restored`() =
            runTest(UnconfinedTestDispatcher()) {
                // Arrange
                coEvery { onLoadFee() } returns singleFee().right()
                var availability = SponsoredFeeAvailability.Available
                val sut = buildSponsorableModel(onLoadSponsoredFee = { availability })
                advanceUntilIdle()
                sut.onSponsoredFeeSelected()
                advanceUntilIdle()
                availability = SponsoredFeeAvailability.Unavailable
                reloadTriggerFlow.emit(FeeSelectorData())
                advanceUntilIdle()

                // Act
                availability = SponsoredFeeAvailability.Available
                reloadTriggerFlow.emit(FeeSelectorData())
                advanceUntilIdle()

                // Assert
                assertThat(sut.uiState.value.toSponsoredFeeResult())
                    .isEqualTo(SponsoredFeeResult(isAvailable = true, isSelected = true, fee = BigDecimal.ZERO))
            }

        @Test
        fun `GIVEN sponsored fee picked AND state reset to loading WHEN fee reloads THEN the pick is kept`() =
            runTest(UnconfinedTestDispatcher()) {
                // Arrange
                coEvery { onLoadFee() } returns singleFee().right()
                val sut = buildSponsorableModel(availability = SponsoredFeeAvailability.Available)
                advanceUntilIdle()
                sut.onSponsoredFeeSelected()
                advanceUntilIdle()

                // Act
                sut.uiState.value = FeeSelectorUM.Loading
                reloadTriggerFlow.emit(FeeSelectorData())
                advanceUntilIdle()

                // Assert
                assertThat(sut.uiState.value.toSponsoredFeeResult())
                    .isEqualTo(SponsoredFeeResult(isAvailable = true, isSelected = true, fee = BigDecimal.ZERO))
            }

        @Test
        fun `GIVEN coin picked over preferred sponsorship AND state reset to loading WHEN fee reloads THEN the user pays`() =
            runTest(UnconfinedTestDispatcher()) {
                // Arrange
                coEvery { onLoadFee() } returns singleFee().right()
                val sut = buildSponsorableModel(availability = SponsoredFeeAvailability.Preferred)
                advanceUntilIdle()
                sut.onTokenSelected(coinStatus)
                advanceUntilIdle()

                // Act
                sut.uiState.value = FeeSelectorUM.Loading
                reloadTriggerFlow.emit(FeeSelectorData())
                advanceUntilIdle()

                // Assert
                assertThat(sut.uiState.value.toSponsoredFeeResult())
                    .isEqualTo(SponsoredFeeResult(isAvailable = true, isSelected = false, fee = BigDecimal("0.001")))
            }
    }

    data class SponsoredFeeModel(val availability: SponsoredFeeAvailability, val expected: SponsoredFeeResult)

    data class SponsoredFeeResult(val isAvailable: Boolean, val isSelected: Boolean, val fee: BigDecimal?)

    private fun FeeSelectorUM.toSponsoredFeeResult(): SponsoredFeeResult? {
        val content = this as? FeeSelectorUM.Content ?: return null
        return SponsoredFeeResult(
            isAvailable = content.feeExtraInfo.sponsoredFee.isAvailable,
            isSelected = content.feeExtraInfo.sponsoredFee.isSelected,
            fee = content.fees.normal.amount.value,
        )
    }

    // region fixtures

    private fun TestScope.buildModel(
        gaslessEnabled: Boolean,
        nativeFeeCurrency: Boolean = false,
        currencyStatus: CryptoCurrencyStatus = if (gaslessEnabled) tokenStatus else coinStatus,
        isGaslessForCoinAllowed: Boolean = false,
    ): FeeSelectorLogic {
        every { isEvmGaslessFeeSupportedForNetwork(any()) } returns gaslessEnabled
        val params = FeeSelectorParams.FeeSelectorBlockParams(
            state = FeeSelectorUM.Loading,
            userWalletId = testUserWalletId,
            onLoadFeeExtended = if (gaslessEnabled) onLoadFeeExtended else null,
            onLoadFee = onLoadFee,
            cryptoCurrencyStatus = currencyStatus,
            feeCryptoCurrencyStatus = if (nativeFeeCurrency) coinStatus else currencyStatus,
            feeStateConfiguration = FeeStateConfiguration.None,
            feeDisplaySource = FeeSelectorParams.FeeDisplaySource.BottomSheet,
            analyticsCategoryName = "test_fee",
            analyticsSendSource = CommonSendAnalyticEvents.CommonSendSource.Send,
            isGaslessForCoinAllowed = isGaslessForCoinAllowed,
        )
        return createLogic(params)
    }

    /** A Tron token transfer. */
    private fun TestScope.buildTronModel(isTronGaslessSupported: Boolean = false): FeeSelectorLogic {
        every { isEvmGaslessFeeSupportedForNetwork(any()) } returns false
        val params = FeeSelectorParams.FeeSelectorBlockParams(
            state = FeeSelectorUM.Loading,
            userWalletId = testUserWalletId,
            onLoadFeeExtended = onLoadFeeExtended,
            onLoadFee = onLoadFee,
            cryptoCurrencyStatus = tronTokenStatus,
            feeCryptoCurrencyStatus = trxCoinStatus,
            feeStateConfiguration = FeeStateConfiguration.None,
            feeDisplaySource = FeeSelectorParams.FeeDisplaySource.BottomSheet,
            analyticsCategoryName = "test_fee",
            analyticsSendSource = CommonSendAnalyticEvents.CommonSendSource.Send,
            isTronGaslessSupported = isTronGaslessSupported,
        )
        return createLogic(params)
    }

    /** A token swap whose fee can be sponsored. */
    private fun TestScope.buildSponsorableModel(
        availability: SponsoredFeeAvailability = SponsoredFeeAvailability.Unavailable,
        onLoadSponsoredFee: suspend (TransactionFee) -> SponsoredFeeAvailability = { availability },
        isSmartGasInitiallyPicked: Boolean? = null,
    ): FeeSelectorLogic {
        val params = FeeSelectorParams.FeeSelectorBlockParams(
            state = FeeSelectorUM.Loading,
            userWalletId = testUserWalletId,
            onLoadFee = onLoadFee,
            cryptoCurrencyStatus = tokenStatus,
            feeCryptoCurrencyStatus = coinStatus,
            feeStateConfiguration = FeeStateConfiguration.None,
            feeDisplaySource = FeeSelectorParams.FeeDisplaySource.BottomSheet,
            analyticsCategoryName = "test_fee",
            analyticsSendSource = CommonSendAnalyticEvents.CommonSendSource.Send,
            onLoadSponsoredFee = onLoadSponsoredFee,
            isSmartGasInitiallyPicked = isSmartGasInitiallyPicked,
        )
        return createLogic(params)
    }

    private fun TestScope.createLogic(params: FeeSelectorParams) = FeeSelectorLogic(
        params = params,
        modelScope = backgroundScope,
        isFeeApproximateUseCase = isFeeApproximateUseCase,
        getSelectedAppCurrencyUseCase = getSelectedAppCurrencyUseCase,
        feeSelectorReloadListener = feeSelectorReloadListener,
        feeSelectorCheckReloadListener = feeSelectorCheckReloadListener,
        feeSelectorCheckReloadTrigger = feeSelectorCheckReloadTrigger,
        feeSelectorAlertFactory = feeSelectorAlertFactory,
        analyticsEventHandler = analyticsEventHandler,
        singleAccountStatusListSupplier = singleAccountStatusListSupplier,
        getUserWalletUseCase = getUserWalletUseCase,
        getAvailableFeeTokensUseCase = getAvailableFeeTokensUseCase,
        isEvmGaslessFeeSupportedForNetwork = isEvmGaslessFeeSupportedForNetwork,
    )

    private fun contentState(
        selected: FeeItem,
        normalValue: String,
        feeCurrency: CryptoCurrencyStatus = coinStatus,
        isFeeTokenSelectedByUser: Boolean = false,
    ): FeeSelectorUM.Content {
        val extraInfo = FeeExtraInfo(
            isFeeApproximate = false,
            isFeeConvertibleToFiat = true,
            isTronToken = false,
            feeCryptoCurrencyStatus = feeCurrency,
            isFeeTokenSelectedByUser = isFeeTokenSelectedByUser,
        )
        return FeeSelectorUM.Content(
            isPrimaryButtonEnabled = true,
            fees = singleFee(normalValue),
            feeItems = persistentListOf(selected),
            selectedFeeItem = selected,
            feeExtraInfo = extraInfo,
            feeFiatRateUM = null,
            feeNonce = FeeNonce.None,
        )
    }

    private fun realFee(value: String = "0.001"): Fee = Fee.Common(
        Amount(currencySymbol = "ETH", value = BigDecimal(value), decimals = 18),
    )

    private fun singleFee(value: String = "0.001"): TransactionFee = TransactionFee.Single(normal = realFee(value))

    data class FeeItemSelectedModel(val feeItem: FeeItem, val expectedAnalyticsCalls: Int)

    data class DoneClickModel(val selected: FeeItem, val normalValue: String, val expectedGasPriceCalls: Int)

    // endregion
}