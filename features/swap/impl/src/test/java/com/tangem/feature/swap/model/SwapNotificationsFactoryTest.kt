package com.tangem.feature.swap.model

import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.blockchains.ethereum.tokenmethods.TransferERC20TokenCallData
import com.tangem.blockchain.common.Amount
import com.tangem.blockchain.common.transaction.Fee
import com.tangem.common.ui.bottomsheet.permission.state.ApproveType
import com.tangem.common.ui.notifications.NotificationUM
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.format.bigdecimal.crypto
import com.tangem.core.ui.format.bigdecimal.fiat
import com.tangem.core.ui.format.bigdecimal.format
import com.tangem.domain.appcurrency.model.AppCurrency
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.models.yield.supply.YieldSupplyContribution
import com.tangem.domain.models.yield.supply.YieldSupplyStatus
import com.tangem.domain.swap.models.PriceImpactWarning
import com.tangem.domain.swap.models.SwapCurrencyStatus
import com.tangem.domain.transaction.error.GetFeeError
import com.tangem.domain.transaction.usecase.gasless.IsEvmGaslessFeeSupportedForNetwork
import com.tangem.feature.swap.domain.ResolvedFlow
import com.tangem.feature.swap.domain.models.ExpressDataError
import com.tangem.feature.swap.domain.models.SwapAmount
import com.tangem.feature.swap.domain.models.domain.ExchangeProviderType
import com.tangem.feature.swap.domain.models.domain.ExpressTransactionModel
import com.tangem.feature.swap.domain.models.domain.ExpressTxType
import com.tangem.feature.swap.domain.models.domain.PreparedSwapConfigState
import com.tangem.feature.swap.domain.models.domain.RateType
import com.tangem.feature.swap.domain.models.domain.SwapBalanceStatus
import com.tangem.feature.swap.domain.models.domain.SwapDataModel
import com.tangem.feature.swap.domain.models.domain.SwapProvider
import com.tangem.feature.swap.domain.models.ui.FeeBucket
import com.tangem.feature.swap.domain.models.ui.PermissionDataState
import com.tangem.feature.swap.domain.models.ui.PriceImpact
import com.tangem.feature.swap.domain.models.ui.SwapFee
import com.tangem.feature.swap.domain.models.ui.SwapState
import com.tangem.feature.swap.domain.models.ui.TokenSwapInfo
import com.tangem.feature.swap.models.PredictionTopUpLimits
import com.tangem.feature.swap.models.UiActions
import com.tangem.feature.swap.models.states.SwapNotificationUM
import com.tangem.test.core.ProvideTestModels
import com.tangem.utils.Provider
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import com.tangem.core.ui.extensions.stringReference
import java.math.BigDecimal
import java.math.BigInteger

/**
 * Tests for [SwapNotificationsFactory.getConfirmationStateNotifications], focused on the
 * `UnableToCoverFeeWarning` gating ([REDACTED_TASK_KEY]):
 *
 * | flow                          | gasless network | swapFee | expected for InsufficientFee  |
 * |-------------------------------|-----------------|---------|-------------------------------|
 * | CEX                           | no              | null    | warning shown (the bug fix)   |
 * | CEX                           | yes             | null    | suppressed (fee → token)     |
 * | CEX                           | yes             | set     | warning shown                |
 * | DEX (txType=null)             | yes             | null    | warning shown (DEX unchanged) |
 * | DEX + txType=SEND (CEX-like)  | yes             | null    | suppressed like a real CEX    |
 * | DEX + txType=SEND (CEX-like)  | yes             | set     | warning shown                 |
 * | DEX + txType=SEND (CEX-like)  | no              | null    | warning shown                 |
 *
 * A non-null `swapFee` means the gasless selector has already resolved which token pays, so an
 * insufficient balance is final and can no longer be fixed by switching the fee token.
 */
internal class SwapNotificationsFactoryTest {

    private val actions: UiActions = mockk(relaxed = true)
    private val isEvmGaslessFeeSupportedForNetwork: IsEvmGaslessFeeSupportedForNetwork = mockk()
    private val appCurrencyProvider: Provider<AppCurrency> = Provider { AppCurrency.Default }

    private val factory = SwapNotificationsFactory(
        actions = actions,
        isEvmGaslessFeeSupportedForNetwork = isEvmGaslessFeeSupportedForNetwork,
        appCurrencyProvider = appCurrencyProvider,
    )

    private val userWalletId = UserWalletId(stringValue = "deadbeef")
    private val userWallet: UserWallet = mockk(relaxed = true) {
        every { walletId } returns userWalletId
    }

    @BeforeEach
    fun resetMocks() {
        clearMocks(isEvmGaslessFeeSupportedForNetwork)
    }

    @Test
    fun `GIVEN low slippage WHEN notifications built THEN low slippage warning shown`() {
        // Arrange
        every { isEvmGaslessFeeSupportedForNetwork(any()) } returns false
        val onSlippageClick: () -> Unit = {}
        every { actions.onSlippageClick } returns onSlippageClick
        val percent = stringReference("0.11%")

        // Act
        val notifications = factory.getConfirmationStateNotifications(
            quoteModel = buildQuotesLoadedState(providerType = ExchangeProviderType.DEX),
            feeCryptoCurrencyStatus = buildCoinFeeStatus(),
            swapFee = null,
            feeError = null,
            isFeeCurrencyInStack = false,
            lowSlippage = percent,
        )

        // Assert
        assertThat(notifications.filterIsInstance<SwapNotificationUM.Warning.LowSlippage>())
            .containsExactly(SwapNotificationUM.Warning.LowSlippage(percent, onSlippageClick))
    }

    @Test
    fun `GIVEN no low slippage WHEN notifications built THEN low slippage warning absent`() {
        // Arrange
        every { isEvmGaslessFeeSupportedForNetwork(any()) } returns false

        // Act
        val notifications = factory.getConfirmationStateNotifications(
            quoteModel = buildQuotesLoadedState(providerType = ExchangeProviderType.DEX),
            feeCryptoCurrencyStatus = buildCoinFeeStatus(),
            swapFee = null,
            feeError = null,
            isFeeCurrencyInStack = false,
        )

        // Assert
        assertThat(notifications.filterIsInstance<SwapNotificationUM.Warning.LowSlippage>()).isEmpty()
    }

    @Test
    fun `GIVEN CEX and no gasless support WHEN insufficient fee THEN cover fee warning shown`() {
        // Arrange
        every { isEvmGaslessFeeSupportedForNetwork(any()) } returns false
        val quoteModel = buildQuotesLoadedState(providerType = ExchangeProviderType.CEX)

        // Act
        val notifications = factory.getConfirmationStateNotifications(
            quoteModel = quoteModel,
            feeCryptoCurrencyStatus = buildCoinFeeStatus(),
            swapFee = null,
            feeError = null,
            isFeeCurrencyInStack = false,
        )

        // Assert
        val warning = notifications.filterIsInstance<SwapNotificationUM.Error.UnableToCoverFeeWarning>().single()
        assertThat(warning.currencyName).isEqualTo("Ethereum")
        assertThat(warning.currencySymbol).isEqualTo("ETH")
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `GIVEN fee currency details in stack or not WHEN insufficient fee THEN go to fee currency is hidden only when in stack`(
        isFeeCurrencyInStack: Boolean,
    ) {
        // Arrange
        every { isEvmGaslessFeeSupportedForNetwork(any()) } returns false

        // Act
        val notifications = factory.getConfirmationStateNotifications(
            quoteModel = buildQuotesLoadedState(providerType = ExchangeProviderType.CEX),
            feeCryptoCurrencyStatus = buildCoinFeeStatus(),
            swapFee = null,
            feeError = null,
            isFeeCurrencyInStack = isFeeCurrencyInStack,
        )

        // Assert
        val warning = notifications.filterIsInstance<SwapNotificationUM.Error.UnableToCoverFeeWarning>().single()
        assertThat(warning.onConfirmClick == null).isEqualTo(isFeeCurrencyInStack)
    }

    @Test
    fun `GIVEN fee currency details not in stack WHEN go to fee currency is clicked THEN its token screen is opened`() {
        // Arrange
        every { isEvmGaslessFeeSupportedForNetwork(any()) } returns false
        val openTokenDetailsScreen: (CryptoCurrency) -> Unit = mockk(relaxed = true)
        every { actions.openTokenDetailsScreen } returns openTokenDetailsScreen
        val feeStatus = buildCoinFeeStatus()
        val warning = factory.getConfirmationStateNotifications(
            quoteModel = buildQuotesLoadedState(providerType = ExchangeProviderType.CEX),
            feeCryptoCurrencyStatus = feeStatus,
            swapFee = null,
            feeError = null,
            isFeeCurrencyInStack = false,
        ).filterIsInstance<SwapNotificationUM.Error.UnableToCoverFeeWarning>().single()

        // Act
        requireNotNull(warning.onConfirmClick).invoke()

        // Assert
        verify(exactly = 1) { openTokenDetailsScreen(feeStatus.currency) }
    }

    @Test
    fun `GIVEN CEX and gasless support WHEN insufficient fee THEN cover fee warning suppressed`() {
        // Arrange
        every { isEvmGaslessFeeSupportedForNetwork(any()) } returns true
        val quoteModel = buildQuotesLoadedState(providerType = ExchangeProviderType.CEX)

        // Act
        val notifications = factory.getConfirmationStateNotifications(
            quoteModel = quoteModel,
            feeCryptoCurrencyStatus = buildCoinFeeStatus(),
            swapFee = null,
            feeError = null,
            isFeeCurrencyInStack = false,
        )

        // Assert
        assertThat(notifications.filterIsInstance<SwapNotificationUM.Error.UnableToCoverFeeWarning>()).isEmpty()
    }

    @Test
    fun `GIVEN DEX and gasless support WHEN insufficient fee THEN cover fee warning shown`() {
        // Arrange
        every { isEvmGaslessFeeSupportedForNetwork(any()) } returns true
        val quoteModel = buildQuotesLoadedState(providerType = ExchangeProviderType.DEX)

        // Act
        val notifications = factory.getConfirmationStateNotifications(
            quoteModel = quoteModel,
            feeCryptoCurrencyStatus = buildCoinFeeStatus(),
            swapFee = null,
            feeError = null,
            isFeeCurrencyInStack = false,
        )

        // Assert
        assertThat(notifications.filterIsInstance<SwapNotificationUM.Error.UnableToCoverFeeWarning>()).hasSize(1)
    }

    @Test
    fun `GIVEN DEX fee paid in the swapped token WHEN insufficient fee THEN insufficient funds error shown`() {
        // Arrange
        every { isEvmGaslessFeeSupportedForNetwork(any()) } returns true
        val quoteModel = buildQuotesLoadedState(providerType = ExchangeProviderType.DEX)

        // Act
        val notifications = factory.getConfirmationStateNotifications(
            quoteModel = quoteModel,
            feeCryptoCurrencyStatus = quoteModel.fromTokenInfo.swapCurrencyStatus.status,
            swapFee = buildSwapFee(),
            feeError = null,
            isFeeCurrencyInStack = false,
        )

        // Assert
        assertThat(notifications).contains(SwapNotificationUM.Error.InsufficientFunds)
        assertThat(notifications.filterIsInstance<SwapNotificationUM.Error.UnableToCoverFeeWarning>()).isEmpty()
    }

    @Test
    fun `GIVEN DEX with SEND txType and gasless support WHEN insufficient fee THEN warning suppressed like CEX`() {
        // Arrange
        every { isEvmGaslessFeeSupportedForNetwork(any()) } returns true
        val quoteModel = buildQuotesLoadedState(
            providerType = ExchangeProviderType.DEX,
            txType = ExpressTxType.SEND,
        )

        // Act
        val notifications = factory.getConfirmationStateNotifications(
            quoteModel = quoteModel,
            feeCryptoCurrencyStatus = buildCoinFeeStatus(),
            swapFee = null,
            feeError = null,
            isFeeCurrencyInStack = false,
        )

        // Assert
        assertThat(notifications.filterIsInstance<SwapNotificationUM.Error.UnableToCoverFeeWarning>()).isEmpty()
    }

    @Test
    fun `GIVEN DEX with SEND txType and no gasless support WHEN insufficient fee THEN warning shown`() {
        // Arrange
        every { isEvmGaslessFeeSupportedForNetwork(any()) } returns false
        val quoteModel = buildQuotesLoadedState(
            providerType = ExchangeProviderType.DEX,
            txType = ExpressTxType.SEND,
        )

        // Act
        val notifications = factory.getConfirmationStateNotifications(
            quoteModel = quoteModel,
            feeCryptoCurrencyStatus = buildCoinFeeStatus(),
            swapFee = null,
            feeError = null,
            isFeeCurrencyInStack = false,
        )

        // Assert
        assertThat(notifications.filterIsInstance<SwapNotificationUM.Error.UnableToCoverFeeWarning>()).hasSize(1)
    }

    @Test
    fun `GIVEN CEX and gasless support WHEN fee token resolved and insufficient THEN warning shown`() {
        // Arrange
        every { isEvmGaslessFeeSupportedForNetwork(any()) } returns true
        val quoteModel = buildQuotesLoadedState(providerType = ExchangeProviderType.CEX)

        // Act
        val notifications = factory.getConfirmationStateNotifications(
            quoteModel = quoteModel,
            feeCryptoCurrencyStatus = buildCoinFeeStatus(),
            swapFee = buildSwapFee(),
            feeError = null,
            isFeeCurrencyInStack = false,
        )

        // Assert
        val warning = notifications.filterIsInstance<SwapNotificationUM.Error.UnableToCoverFeeWarning>().single()
        assertThat(warning.currencyName).isEqualTo("Ethereum")
        assertThat(warning.currencySymbol).isEqualTo("ETH")
    }

    @Test
    fun `GIVEN DEX with SEND txType and gasless support WHEN fee token resolved THEN warning shown`() {
        // Arrange
        every { isEvmGaslessFeeSupportedForNetwork(any()) } returns true
        val quoteModel = buildQuotesLoadedState(
            providerType = ExchangeProviderType.DEX,
            txType = ExpressTxType.SEND,
        )

        // Act
        val notifications = factory.getConfirmationStateNotifications(
            quoteModel = quoteModel,
            feeCryptoCurrencyStatus = buildCoinFeeStatus(),
            swapFee = buildSwapFee(),
            feeError = null,
            isFeeCurrencyInStack = false,
        )

        // Assert
        assertThat(notifications.filterIsInstance<SwapNotificationUM.Error.UnableToCoverFeeWarning>()).hasSize(1)
    }

    @Test
    fun `GIVEN permission required and insufficient approve fee WHEN notifications built THEN approve prompt hidden`() {
        // Arrange — the fee coin cannot cover the approve fee
        every { isEvmGaslessFeeSupportedForNetwork(any()) } returns false
        val quoteModel = buildQuotesLoadedState(
            providerType = ExchangeProviderType.DEX,
            permissionState = PermissionDataState.PermissionRequired(
                isResetApproval = false,
                spenderAddress = "0xSpender",
            ),
        )

        // Act
        val notifications = factory.getConfirmationStateNotifications(
            quoteModel = quoteModel,
            feeCryptoCurrencyStatus = buildCoinFeeStatus(),
            swapFee = null,
            feeError = null,
            isFeeCurrencyInStack = false,
        )

        // Assert — the cover-fee error replaces the approve prompt
        assertThat(notifications.filterIsInstance<SwapNotificationUM.Info.PermissionNeeded>()).isEmpty()
        assertThat(notifications.filterIsInstance<SwapNotificationUM.Error.UnableToCoverFeeWarning>()).hasSize(1)
    }

    @Test
    fun `GIVEN permission required and pending balance status WHEN notifications built THEN approve prompt shown`() {
        // Arrange — fee not resolved yet, the approve prompt keeps its usual behavior
        every { isEvmGaslessFeeSupportedForNetwork(any()) } returns false
        val quoteModel = buildQuotesLoadedState(
            providerType = ExchangeProviderType.DEX,
            permissionState = PermissionDataState.PermissionRequired(
                isResetApproval = false,
                spenderAddress = "0xSpender",
            ),
            balanceStatus = SwapBalanceStatus.Pending,
        )

        // Act
        val notifications = factory.getConfirmationStateNotifications(
            quoteModel = quoteModel,
            feeCryptoCurrencyStatus = buildCoinFeeStatus(),
            swapFee = null,
            feeError = null,
            isFeeCurrencyInStack = false,
        )

        // Assert
        assertThat(notifications.filterIsInstance<SwapNotificationUM.Info.PermissionNeeded>()).hasSize(1)
        assertThat(notifications.filterIsInstance<SwapNotificationUM.Error.UnableToCoverFeeWarning>()).isEmpty()
    }

    /**
     * The other half of this gate — "any [SwapNotificationUM.Error] disables the swap button" — is
     * covered by StateBuilderSwapButtonTest, so these two only pin that a restricted quote produces
     * such an error and a purchasable one does not.
     */
    @Test
    fun `GIVEN restricted quote WHEN notifications built THEN region restriction error shown first`() {
        // Arrange
        every { isEvmGaslessFeeSupportedForNetwork(any()) } returns false
        val quoteModel = buildQuotesLoadedState(providerType = ExchangeProviderType.CEX, isRestricted = true)

        // Act
        val notifications = factory.getConfirmationStateNotifications(
            quoteModel = quoteModel,
            feeCryptoCurrencyStatus = buildCoinFeeStatus(),
            swapFee = buildSwapFee(),
            feeError = null,
            isFeeCurrencyInStack = false,
        )

        // Assert
        assertThat(notifications.filterIsInstance<SwapNotificationUM.Error.RegionalRestriction>()).hasSize(1)
        // The factory deliberately prepends it, so it is the first thing the user reads
        assertThat(notifications.first()).isEqualTo(SwapNotificationUM.Error.RegionalRestriction)
    }

    @Test
    fun `GIVEN purchasable quote WHEN notifications built THEN no region restriction error`() {
        // Arrange
        every { isEvmGaslessFeeSupportedForNetwork(any()) } returns false
        val quoteModel = buildQuotesLoadedState(providerType = ExchangeProviderType.CEX, isRestricted = false)

        // Act
        val notifications = factory.getConfirmationStateNotifications(
            quoteModel = quoteModel,
            feeCryptoCurrencyStatus = buildCoinFeeStatus(),
            swapFee = buildSwapFee(),
            feeError = null,
            isFeeCurrencyInStack = false,
        )

        // Assert
        assertThat(notifications.filterIsInstance<SwapNotificationUM.Error.RegionalRestriction>()).isEmpty()
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `GIVEN DEX fee error WHEN notifications built THEN network fee warning shown only for unrestricted quote`(
        isRestricted: Boolean,
    ) {
        // Arrange
        every { isEvmGaslessFeeSupportedForNetwork(any()) } returns false
        val quoteModel = buildQuotesLoadedState(
            providerType = ExchangeProviderType.DEX,
            balanceStatus = SwapBalanceStatus.Pending,
            isRestricted = isRestricted,
        )

        // Act
        val notifications = factory.getConfirmationStateNotifications(
            quoteModel = quoteModel,
            feeCryptoCurrencyStatus = buildCoinFeeStatus(),
            swapFee = null,
            feeError = GetFeeError.UnknownError,
            isFeeCurrencyInStack = false,
        )

        // Assert
        assertThat(notifications.any { it is NotificationUM.Warning.NetworkFeeUnreachable }).isEqualTo(!isRestricted)
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `GIVEN fee error and integrated approve WHEN notifications built THEN warning shown for money account only`(
        isMoneyAccount: Boolean,
    ) {
        // Arrange
        every { isEvmGaslessFeeSupportedForNetwork(any()) } returns true
        val quoteModel = buildQuotesLoadedState(
            providerType = ExchangeProviderType.DEX_BRIDGE,
            permissionState = PermissionDataState.PermissionSettings(
                type = ApproveType.LIMITED,
                spenderAddress = "0xSpender",
            ),
            balanceStatus = SwapBalanceStatus.Pending,
            fromAccount = if (isMoneyAccount) {
                Account.Money(userWalletId, MoneyAccountCurrency.EUR)
            } else {
                Account.Personal.createMainAccount(userWalletId)
            },
        )

        // Act
        val notifications = factory.getConfirmationStateNotifications(
            quoteModel = quoteModel,
            feeCryptoCurrencyStatus = buildCoinFeeStatus(),
            swapFee = null,
            feeError = GetFeeError.UnknownError,
            isFeeCurrencyInStack = false,
        )

        // Assert
        assertThat(notifications.any { it is NotificationUM.Warning.NetworkFeeUnreachable }).isEqualTo(isMoneyAccount)
    }

    @Test
    fun `GIVEN prediction limits and receive amount below minimum WHEN notifications built THEN minimum warning shown first`() {
        // Arrange
        every { isEvmGaslessFeeSupportedForNetwork(any()) } returns false
        val quoteModel = buildQuotesLoadedState(providerType = ExchangeProviderType.CEX, isRestricted = true)

        // Act
        val notifications = factoryWithLimits(minimum = "1", maximum = "100").getConfirmationStateNotifications(
            quoteModel = quoteModel,
            feeCryptoCurrencyStatus = buildCoinFeeStatus(),
            swapFee = buildSwapFee(),
            feeError = null,
            isFeeCurrencyInStack = false,
        )

        // Assert
        assertThat(notifications.first())
            .isEqualTo(SwapNotificationUM.Warning.PredictionMinimumDeposit(amountText = "$1"))
    }

    @Test
    fun `GIVEN prediction limits and receive amount at maximum WHEN notifications built THEN maximum warning shown first`() {
        // Arrange
        every { isEvmGaslessFeeSupportedForNetwork(any()) } returns false
        val quoteModel = buildQuotesLoadedState(providerType = ExchangeProviderType.CEX)

        // Act
        val notifications = factoryWithLimits(minimum = "0.1", maximum = "0.5").getConfirmationStateNotifications(
            quoteModel = quoteModel,
            feeCryptoCurrencyStatus = buildCoinFeeStatus(),
            swapFee = buildSwapFee(),
            feeError = null,
            isFeeCurrencyInStack = false,
        )

        // Assert
        assertThat(notifications.first())
            .isEqualTo(SwapNotificationUM.Warning.PredictionMaximumDeposit(amountText = "$0.5"))
    }

    @Test
    fun `GIVEN no prediction limits WHEN notifications built THEN no prediction warning`() {
        // Arrange
        every { isEvmGaslessFeeSupportedForNetwork(any()) } returns false
        val quoteModel = buildQuotesLoadedState(providerType = ExchangeProviderType.CEX)

        // Act
        val notifications = factory.getConfirmationStateNotifications(
            quoteModel = quoteModel,
            feeCryptoCurrencyStatus = buildCoinFeeStatus(),
            swapFee = buildSwapFee(),
            feeError = null,
            isFeeCurrencyInStack = false,
        )

        // Assert
        assertThat(
            notifications.none {
                it is SwapNotificationUM.Warning.PredictionMinimumDeposit ||
                    it is SwapNotificationUM.Warning.PredictionMaximumDeposit
            },
        ).isTrue()
    }

    @Test
    fun `GIVEN tron allowance too high with reapproval WHEN notifications built THEN leave amount reapproves`() {
        // Arrange
        every { isEvmGaslessFeeSupportedForNetwork(any()) } returns false
        var reapproveClick: Pair<String, BigDecimal>? = null
        every { actions.onTronReapproveClick } returns { spender, amount -> reapproveClick = spender to amount }
        val quoteModel = buildQuotesLoadedState(providerType = ExchangeProviderType.DEX)
        val feeError = GetFeeError.GaslessError.TronAllowanceTooHigh(
            balance = BigDecimal("50"),
            required = BigDecimal("63"),
            allowance = BigDecimal("50"),
            reapproval = GetFeeError.TronReapproval(spenderAddress = "TSpender", amount = BigDecimal("35.7")),
        )

        // Act
        val notification = factory.getConfirmationStateNotifications(
            quoteModel = quoteModel,
            feeCryptoCurrencyStatus = buildCoinFeeStatus(),
            swapFee = null,
            feeError = feeError,
            isFeeCurrencyInStack = false,
        ).filterIsInstance<SwapNotificationUM.Error.TronReapprovalRequired>().single()
        notification.onConfirmClick()

        // Assert
        val fromCurrency = quoteModel.fromTokenInfo.swapCurrencyStatus.currency
        assertThat(notification.leaveAmount).isEqualTo(BigDecimal("14.3").format { crypto(fromCurrency) })
        assertThat(reapproveClick).isEqualTo("TSpender" to BigDecimal("35.7"))
    }

    @Test
    fun `GIVEN tron allowance too high without reapproval WHEN notifications built THEN total exceeds balance`() {
        // Arrange
        every { isEvmGaslessFeeSupportedForNetwork(any()) } returns false
        val feeError = GetFeeError.GaslessError.TronAllowanceTooHigh(
            balance = BigDecimal("50"),
            required = BigDecimal("63"),
            allowance = BigDecimal("50"),
        )

        // Act
        val notifications = factory.getConfirmationStateNotifications(
            quoteModel = buildQuotesLoadedState(providerType = ExchangeProviderType.DEX),
            feeCryptoCurrencyStatus = buildCoinFeeStatus(),
            swapFee = null,
            feeError = feeError,
            isFeeCurrencyInStack = false,
        )

        // Assert
        assertThat(notifications).contains(NotificationUM.Error.TotalExceedsBalance)
        assertThat(notifications.filterIsInstance<SwapNotificationUM.Error.TronReapprovalRequired>()).isEmpty()
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class FeeCoverageBanner {

        @Test
        fun `GIVEN toggle on AND CEX amount cut WHEN built THEN banner shows the cut in the token and in fiat`() {
            // Arrange
            every { isEvmGaslessFeeSupportedForNetwork(any()) } returns false
            val factory = SwapNotificationsFactory(
                actions = actions,
                isEvmGaslessFeeSupportedForNetwork = isEvmGaslessFeeSupportedForNetwork,
                appCurrencyProvider = appCurrencyProvider,
                isMaxFeeCoverageEnabled = Provider { true },
            )
            val quoteModel = buildQuotesLoadedState(
                providerType = ExchangeProviderType.CEX,
                balanceStatus = SwapBalanceStatus.FeeAdjustedAmount(SwapAmount(BigDecimal(QUOTED), 6)),
                fromFiatRate = BigDecimal("2"),
            )
            val appCurrency = AppCurrency.Default
            val expected = NotificationUM.Warning.FeeCoverageNotification(
                cryptoAmount = BigDecimal("3").format { crypto(symbol = "USDT", decimals = 6) },
                fiatAmount = BigDecimal("6").format {
                    fiat(fiatCurrencyCode = appCurrency.code, fiatCurrencySymbol = appCurrency.symbol)
                },
            )

            // Act
            val notifications = factory.getConfirmationStateNotifications(
                quoteModel = quoteModel,
                feeCryptoCurrencyStatus = buildCoinFeeStatus(),
                swapFee = buildSwapFee(),
                feeError = null,
                isFeeCurrencyInStack = false,
                enteredAmount = BigDecimal("53"),
            )

            // Assert
            assertThat(notifications.filterIsInstance<NotificationUM.Warning.FeeCoverageNotification>())
                .containsExactly(expected)
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN fee adjusted amount WHEN notifications built THEN coverage banner names the cut on CEX and the fee on DEX`(
            model: FeeCoverageModel,
        ) {
            // Arrange
            every { isEvmGaslessFeeSupportedForNetwork(any()) } returns false
            val factory = SwapNotificationsFactory(
                actions = actions,
                isEvmGaslessFeeSupportedForNetwork = isEvmGaslessFeeSupportedForNetwork,
                appCurrencyProvider = appCurrencyProvider,
                isMaxFeeCoverageEnabled = Provider { model.isToggleOn },
            )
            val quoteModel = buildQuotesLoadedState(
                providerType = model.providerType,
                balanceStatus = SwapBalanceStatus.FeeAdjustedAmount(SwapAmount(BigDecimal(QUOTED), 6)),
                fromFiatRate = BigDecimal.ONE,
                isYieldModuleSend = model.isYieldModuleSend,
            )
            val swapFee = buildSwapFee().copy(
                fee = Fee.Common(Amount(currencySymbol = "ETH", value = BigDecimal("0.01"), decimals = 18)),
            )

            // Act
            val notifications = factory.getConfirmationStateNotifications(
                quoteModel = quoteModel,
                feeCryptoCurrencyStatus = buildCoinFeeStatus(),
                swapFee = swapFee,
                feeError = null,
                isFeeCurrencyInStack = false,
                enteredAmount = BigDecimal(model.enteredAmount),
            )

            // Assert
            val banners = notifications.filterIsInstance<NotificationUM.Warning.FeeCoverageNotification>()
            assertThat(banners.map { it.cryptoAmount }).isEqualTo(model.expectedCryptoAmounts)
        }

        private fun provideTestModels() = listOf(
            FeeCoverageModel(
                name = "GIVEN toggle on AND CEX amount cut WHEN built THEN banner shows the cut in the swapped token",
                isToggleOn = true,
                providerType = ExchangeProviderType.CEX,
                enteredAmount = "53",
                expectedCryptoAmounts = listOf(BigDecimal("3").format { crypto(symbol = "USDT", decimals = 6) }),
            ),
            FeeCoverageModel(
                name = "GIVEN toggle on AND DEX amount cut WHEN built THEN banner shows the fee of the fee block",
                isToggleOn = true,
                providerType = ExchangeProviderType.DEX,
                enteredAmount = "53",
                expectedCryptoAmounts = listOf(BigDecimal("0.01").format { crypto(symbol = "ETH", decimals = 18) }),
            ),
            FeeCoverageModel(
                name = "GIVEN toggle on AND DEX yield-module send cut WHEN built THEN banner shows the cut like CEX",
                isToggleOn = true,
                providerType = ExchangeProviderType.DEX,
                isYieldModuleSend = true,
                enteredAmount = "53",
                expectedCryptoAmounts = listOf(BigDecimal("3").format { crypto(symbol = "USDT", decimals = 6) }),
            ),
            FeeCoverageModel(
                name = "GIVEN toggle on AND nothing cut WHEN built THEN no banner",
                isToggleOn = true,
                providerType = ExchangeProviderType.DEX,
                enteredAmount = QUOTED,
                expectedCryptoAmounts = emptyList(),
            ),
            FeeCoverageModel(
                name = "GIVEN toggle off WHEN built THEN banner shows the fee as before",
                isToggleOn = false,
                providerType = ExchangeProviderType.CEX,
                enteredAmount = "53",
                expectedCryptoAmounts = listOf(BigDecimal("0.01").format { crypto(symbol = "ETH", decimals = 18) }),
            ),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class FeeCoverageBannerOnError {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN quote error WHEN notifications built THEN coverage banner follows the flow that cut the amount`(
            model: ErrorFeeCoverageModel,
        ) {
            // Arrange
            val factory = SwapNotificationsFactory(
                actions = actions,
                isEvmGaslessFeeSupportedForNetwork = isEvmGaslessFeeSupportedForNetwork,
                appCurrencyProvider = appCurrencyProvider,
                isMaxFeeCoverageEnabled = Provider { model.isToggleOn },
            )
            val fromStatus = buildQuotesLoadedState(
                providerType = ExchangeProviderType.CEX,
                balanceStatus = SwapBalanceStatus.Pending,
                fromFiatRate = BigDecimal.ONE,
            ).fromTokenInfo.swapCurrencyStatus.status
            val swapFee = buildSwapFee().copy(
                fee = Fee.Common(Amount(currencySymbol = "ETH", value = BigDecimal("0.01"), decimals = 18)),
            )

            // Act
            val notifications = factory.getQuotesErrorStateNotifications(
                expressDataError = ExpressDataError.ExchangeTooSmallAmountError(
                    code = 2250,
                    amount = SwapAmount(BigDecimal("51"), 6),
                ),
                fromStatus = fromStatus,
                balanceStatus = model.balanceStatus,
                swapFee = swapFee,
                enteredAmount = BigDecimal("53"),
                quoteFlow = model.quoteFlow,
                isMinimumMissedByFee = false,
            )

            // Assert
            val banners = notifications.filterIsInstance<NotificationUM.Warning.FeeCoverageNotification>()
            assertThat(banners.map { it.cryptoAmount }).isEqualTo(model.expectedCryptoAmounts)
        }

        private fun provideTestModels(): List<ErrorFeeCoverageModel> {
            val cut = SwapBalanceStatus.FeeAdjustedAmount(SwapAmount(BigDecimal(QUOTED), 6))
            val cutAmount = listOf(BigDecimal("3").format { crypto(symbol = "USDT", decimals = 6) })
            val fee = listOf(BigDecimal("0.01").format { crypto(symbol = "ETH", decimals = 18) })
            return listOf(
                ErrorFeeCoverageModel(
                    name = "GIVEN CEX-like cut THEN the cut, as in the confirm state",
                    balanceStatus = cut,
                    quoteFlow = ResolvedFlow.CexLike,
                    expectedCryptoAmounts = cutAmount,
                ),
                ErrorFeeCoverageModel(
                    name = "GIVEN DEX-like cut THEN the fee, as in the confirm state",
                    balanceStatus = cut,
                    quoteFlow = ResolvedFlow.DexLike,
                    expectedCryptoAmounts = fee,
                ),
                ErrorFeeCoverageModel(
                    name = "GIVEN toggle off THEN the fee as before",
                    balanceStatus = cut,
                    quoteFlow = ResolvedFlow.CexLike,
                    isToggleOn = false,
                    expectedCryptoAmounts = fee,
                ),
                ErrorFeeCoverageModel(
                    name = "GIVEN no cut THEN no banner",
                    balanceStatus = SwapBalanceStatus.Pending,
                    quoteFlow = null,
                    expectedCryptoAmounts = emptyList(),
                ),
            )
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class MinimumMissedByFee {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN amount too small WHEN notifications built THEN subtitle says whether the fee caused it`(
            model: MinimumSubtitleModel,
        ) {
            // Arrange
            val factory = SwapNotificationsFactory(
                actions = actions,
                isEvmGaslessFeeSupportedForNetwork = isEvmGaslessFeeSupportedForNetwork,
                appCurrencyProvider = appCurrencyProvider,
                isMaxFeeCoverageEnabled = Provider { true },
            )
            val fromStatus = buildQuotesLoadedState(
                providerType = ExchangeProviderType.CEX,
                balanceStatus = SwapBalanceStatus.Pending,
                fromFiatRate = BigDecimal.ONE,
            ).fromTokenInfo.swapCurrencyStatus.status

            // Act
            val notifications = factory.getQuotesErrorStateNotifications(
                expressDataError = ExpressDataError.ExchangeTooSmallAmountError(
                    code = 2250,
                    amount = SwapAmount(BigDecimal("51"), 6),
                ),
                fromStatus = fromStatus,
                balanceStatus = SwapBalanceStatus.Pending,
                swapFee = null,
                enteredAmount = BigDecimal("53"),
                quoteFlow = null,
                isMinimumMissedByFee = model.isMinimumMissedByFee,
            )

            // Assert
            val subtitles = notifications.filterIsInstance<SwapNotificationUM.Error.MinimalAmountError>()
                .map { it.config.subtitle }
            assertThat(subtitles).containsExactly(model.expectedSubtitle)
        }

        private fun provideTestModels() = listOf(
            MinimumSubtitleModel(
                name = "GIVEN fee cut caused it THEN the balance after the fee is named",
                isMinimumMissedByFee = true,
                expectedSubtitle = resourceReference(R.string.warning_express_too_minimal_amount_after_fee_description),
            ),
            MinimumSubtitleModel(
                name = "GIVEN entered amount itself too small THEN the amount should change",
                isMinimumMissedByFee = false,
                expectedSubtitle = resourceReference(R.string.warning_express_wrong_amount_description),
            ),
        )
    }

    data class MinimumSubtitleModel(
        val name: String,
        val isMinimumMissedByFee: Boolean,
        val expectedSubtitle: TextReference,
    ) {
        override fun toString() = name
    }

    data class ErrorFeeCoverageModel(
        val name: String,
        val balanceStatus: SwapBalanceStatus,
        val quoteFlow: ResolvedFlow?,
        val expectedCryptoAmounts: List<String>,
        val isToggleOn: Boolean = true,
    ) {
        override fun toString() = name
    }

    data class FeeCoverageModel(
        val name: String,
        val isToggleOn: Boolean,
        val providerType: ExchangeProviderType,
        val enteredAmount: String,
        val expectedCryptoAmounts: List<String>,
        val isYieldModuleSend: Boolean = false,
    ) {
        override fun toString() = name
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class PriceImpactNotification {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN price impact WHEN notifications built THEN warning with the variant texts shown`(
            model: PriceImpactModel,
        ) {
            // Arrange
            every { isEvmGaslessFeeSupportedForNetwork(any()) } returns false
            val factory = SwapNotificationsFactory(
                actions = actions,
                isEvmGaslessFeeSupportedForNetwork = isEvmGaslessFeeSupportedForNetwork,
                appCurrencyProvider = appCurrencyProvider,
                isLiquidityWordingProvider = Provider { model.isLiquidityWording },
            )
            val quoteModel = buildQuotesLoadedState(
                providerType = ExchangeProviderType.DEX,
                priceImpact = PriceImpact(
                    value = BigDecimal("0.3"),
                    amountSignificance = model.amountSignificance,
                    type = model.type,
                ),
            )

            // Act
            val notifications = factory.getConfirmationStateNotifications(
                quoteModel = quoteModel,
                feeCryptoCurrencyStatus = buildCoinFeeStatus(),
                swapFee = buildSwapFee(),
                feeError = null,
                isFeeCurrencyInStack = false,
            )

            // Assert
            val priceImpactNotifications = notifications.filter {
                it is SwapNotificationUM.Warning.HighPriceImpact || it is SwapNotificationUM.Warning.TradeTooHigh
            }
            assertThat(priceImpactNotifications).containsExactly(model.expectedNotification)
            val config = priceImpactNotifications.single().config
            assertThat(config.title).isEqualTo(model.expectedTitle)
            assertThat(config.subtitle).isEqualTo(model.expectedSubtitle)
        }

        @Suppress("LongMethod")
        private fun provideTestModels() = listOf(
            PriceImpactModel(
                type = PriceImpact.Type.MEDIUM,
                amountSignificance = PriceImpact.AmountSignificance.MEDIUM,
                isLiquidityWording = false,
                expectedNotification = SwapNotificationUM.Warning.HighPriceImpact(
                    PriceImpactWarning.Moderate.HIGH_PRICE_IMPACT,
                ),
                expectedTitle = resourceReference(R.string.swapping_high_price_impact_title),
                expectedSubtitle = resourceReference(R.string.swapping_high_price_impact_text),
            ),
            PriceImpactModel(
                type = PriceImpact.Type.HIGH,
                amountSignificance = PriceImpact.AmountSignificance.MEDIUM,
                isLiquidityWording = false,
                expectedNotification = SwapNotificationUM.Warning.TradeTooHigh(
                    PriceImpactWarning.Severe.TRADE_TOO_LARGE,
                ),
                expectedTitle = resourceReference(R.string.swapping_trade_too_large_title),
                expectedSubtitle = resourceReference(R.string.swapping_trade_too_large_text),
            ),
            PriceImpactModel(
                type = PriceImpact.Type.MEDIUM,
                amountSignificance = PriceImpact.AmountSignificance.MEDIUM,
                isLiquidityWording = true,
                expectedNotification = SwapNotificationUM.Warning.HighPriceImpact(
                    PriceImpactWarning.Moderate.LIQUIDITY_IMPACT_LOW_AMOUNT,
                ),
                expectedTitle = resourceReference(R.string.swapping_liquidity_impact_title),
                expectedSubtitle = resourceReference(R.string.swapping_liquidity_impact_text),
            ),
            PriceImpactModel(
                type = PriceImpact.Type.MEDIUM,
                amountSignificance = PriceImpact.AmountSignificance.HIGH,
                isLiquidityWording = true,
                expectedNotification = SwapNotificationUM.Warning.HighPriceImpact(
                    PriceImpactWarning.Moderate.LIQUIDITY_IMPACT_HIGH_AMOUNT,
                ),
                expectedTitle = resourceReference(R.string.swapping_liquidity_impact_title),
                expectedSubtitle = resourceReference(R.string.swapping_high_price_impact_text),
            ),
            PriceImpactModel(
                type = PriceImpact.Type.HIGH,
                amountSignificance = PriceImpact.AmountSignificance.MEDIUM,
                isLiquidityWording = true,
                expectedNotification = SwapNotificationUM.Warning.TradeTooHigh(
                    PriceImpactWarning.Severe.LIQUIDITY_EXCEEDED,
                ),
                expectedTitle = null,
                expectedSubtitle = resourceReference(R.string.swapping_liquidity_exceeded_text),
            ),
            PriceImpactModel(
                type = PriceImpact.Type.HIGH,
                amountSignificance = PriceImpact.AmountSignificance.HIGH,
                isLiquidityWording = true,
                expectedNotification = SwapNotificationUM.Warning.TradeTooHigh(
                    PriceImpactWarning.Severe.TRADE_TOO_LARGE,
                ),
                expectedTitle = resourceReference(R.string.swapping_trade_too_large_title),
                expectedSubtitle = resourceReference(R.string.swapping_trade_too_large_text),
            ),
        )
    }

    data class PriceImpactModel(
        val type: PriceImpact.Type,
        val amountSignificance: PriceImpact.AmountSignificance,
        val isLiquidityWording: Boolean,
        val expectedNotification: NotificationUM,
        val expectedTitle: TextReference?,
        val expectedSubtitle: TextReference,
    )

    private fun buildSwapFee(): SwapFee = SwapFee(
        fee = mockk(relaxed = true),
        transactionFeeResult = mockk(relaxed = true),
        selectedFeeToken = buildCoinFeeStatus(),
        otherNativeFee = BigDecimal.ZERO,
        feeBucket = FeeBucket.MARKET,
    )

    private fun buildEthNetwork(): Network = mockk(relaxed = true) {
        every { rawId } returns "ethereum"
        every { name } returns "Ethereum"
        every { currencySymbol } returns "ETH"
    }

    /** Token from-currency, so the fee is paid in a different (native coin) currency. */
    private fun buildTokenFromStatus(
        fiatRate: BigDecimal? = null,
        isYieldSupplyActive: Boolean = false,
        account: Account = Account.Personal.createMainAccount(userWalletId),
    ): SwapCurrencyStatus {
        val network = buildEthNetwork()
        val currency = mockk<CryptoCurrency.Token>(relaxed = true) {
            every { this@mockk.network } returns network
            every { symbol } returns "USDT"
            every { name } returns "Tether"
            every { decimals } returns 6
        }
        val statusValue = mockk<CryptoCurrencyStatus.Loaded>(relaxed = true) {
            every { amount } returns BigDecimal("100")
            every { pendingTransactions } returns emptySet()
            if (fiatRate != null) every { this@mockk.fiatRate } returns fiatRate
            if (isYieldSupplyActive) {
                every { contributions } returns listOf(
                    YieldSupplyContribution(
                        status = mockk<YieldSupplyStatus>(relaxed = true) { every { isActive } returns true },
                        source = StatusSource.ACTUAL,
                    ),
                )
            }
        }
        return SwapCurrencyStatus(
            userWallet = userWallet,
            status = CryptoCurrencyStatus(currency = currency, value = statusValue),
            account = account,
        )
    }

    private fun buildCoinFeeStatus(): CryptoCurrencyStatus {
        val network = buildEthNetwork()
        val currency = mockk<CryptoCurrency.Coin>(relaxed = true) {
            every { this@mockk.network } returns network
            every { symbol } returns "ETH"
            every { name } returns "Ethereum"
            every { decimals } returns 18
        }
        val statusValue = mockk<CryptoCurrencyStatus.Loaded>(relaxed = true) {
            every { amount } returns BigDecimal.ZERO
        }
        return CryptoCurrencyStatus(currency = currency, value = statusValue)
    }

    private fun factoryWithLimits(minimum: String, maximum: String) = SwapNotificationsFactory(
        actions = actions,
        isEvmGaslessFeeSupportedForNetwork = isEvmGaslessFeeSupportedForNetwork,
        appCurrencyProvider = appCurrencyProvider,
        predictionTopUpLimitsProvider = Provider {
            PredictionTopUpLimits(
                minimum = BigDecimal(minimum),
                minimumText = "$$minimum",
                maximum = BigDecimal(maximum),
                maximumText = "$$maximum",
            )
        },
    )

    private fun buildQuotesLoadedState(
        providerType: ExchangeProviderType,
        txType: ExpressTxType? = null,
        permissionState: PermissionDataState = PermissionDataState.Empty,
        balanceStatus: SwapBalanceStatus = SwapBalanceStatus.InsufficientFee(
            feeCurrencyName = "Ethereum",
            feeCurrencySymbol = "ETH",
        ),
        isRestricted: Boolean = false,
        priceImpact: PriceImpact = PriceImpact.Empty,
        fromFiatRate: BigDecimal? = null,
        isYieldModuleSend: Boolean = false,
        fromAccount: Account = Account.Personal.createMainAccount(userWalletId),
    ): SwapState.QuotesLoadedState {
        val toStatusValue = mockk<CryptoCurrencyStatus.Loaded>(relaxed = true) {
            every { amount } returns BigDecimal("1")
        }
        val toCurrency = mockk<CryptoCurrency.Coin>(relaxed = true) {
            every { network } returns buildEthNetwork()
            every { symbol } returns "BTC"
            every { decimals } returns 8
        }
        val toSwapCurrencyStatus = SwapCurrencyStatus(
            userWallet = userWallet,
            status = CryptoCurrencyStatus(currency = toCurrency, value = toStatusValue),
            account = Account.Personal.createMainAccount(userWalletId),
        )
        return SwapState.QuotesLoadedState(
            fromTokenInfo = TokenSwapInfo(
                tokenAmount = SwapAmount(BigDecimal("50"), 6),
                swapCurrencyStatus = buildTokenFromStatus(
                    fiatRate = fromFiatRate,
                    isYieldSupplyActive = isYieldModuleSend,
                    account = fromAccount,
                ),
                amountFiat = BigDecimal.ZERO,
            ),
            toTokenInfo = TokenSwapInfo(
                tokenAmount = SwapAmount(BigDecimal("0.5"), 8),
                swapCurrencyStatus = toSwapCurrencyStatus,
                amountFiat = BigDecimal.ZERO,
            ),
            priceImpact = priceImpact,
            preparedSwapConfigState = PreparedSwapConfigState(
                balanceStatus = balanceStatus,
                hasOutgoingTransaction = false,
            ),
            permissionState = permissionState,
            swapDataModel = if (isYieldModuleSend) buildYieldModuleTransferSwapData() else null,
            currencyCheck = null,
            validationResult = null,
            minAdaValue = null,
            swapProvider = buildProvider(providerType),
            txType = txType,
            isRestricted = isRestricted,
        )
    }

    /** A provider transaction addressed to the swapped token, carrying a plain ERC-20 `transfer`. */
    private fun buildYieldModuleTransferSwapData(): SwapDataModel {
        val recipientWord = "742d35cc6634c0532925a3b844bc454e4438f44e".padStart(WORD_HEX_LENGTH, '0')
        val amountWord = BigInteger.valueOf(50_000_000L).toString(WORD_HEX_RADIX).padStart(WORD_HEX_LENGTH, '0')
        val transferSelector = TransferERC20TokenCallData.METHOD_ID.removePrefix("0x")
        return SwapDataModel(
            toTokenAmount = SwapAmount(BigDecimal("0.5"), 8),
            transaction = ExpressTransactionModel.DEX(
                fromAmount = SwapAmount(BigDecimal("50"), 6),
                toAmount = SwapAmount(BigDecimal("0.5"), 8),
                txValue = "0",
                txId = "tx-id",
                txTo = "0xdac17f958d2ee523a2206206994597c13d831ec7",
                txExtraId = null,
                txFrom = "0xFrom",
                txData = "0x$transferSelector$recipientWord$amountWord",
                otherNativeFeeWei = null,
                gas = BigInteger.valueOf(21_000L),
            ),
        )
    }

    private fun buildProvider(type: ExchangeProviderType): SwapProvider = SwapProvider(
        providerId = "p",
        rateTypes = listOf(RateType.FLOAT),
        name = "Provider",
        type = type,
        imageLarge = "",
        termsOfUse = null,
        privacyPolicy = null,
        isRecommended = false,
        slippage = null,
        isExtraIdSupported = false,
    )

    private companion object {
        const val QUOTED = "50"
        const val WORD_HEX_LENGTH = 64
        const val WORD_HEX_RADIX = 16
    }
}