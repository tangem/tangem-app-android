package com.tangem.feature.swap.model

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchain.common.transaction.TransactionFee
import com.tangem.blockchainsdk.utils.toNetworkId
import com.tangem.features.swap.SwapFeatureEntry.AccountFlow
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.analytics.models.Basic
import com.tangem.common.ui.account.AccountIconUM
import com.tangem.common.ui.account.AccountTitleUM
import com.tangem.common.ui.account.toUM
import com.tangem.core.ui.components.currency.icon.CurrencyIconState
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.format.bigdecimal.fiat
import com.tangem.core.ui.format.bigdecimal.format
import com.tangem.core.ui.message.DialogMessage
import com.tangem.core.ui.utils.parseBigDecimal
import com.tangem.core.ui.utils.parseBigDecimalOrNull
import com.tangem.domain.account.models.AccountStatusList
import com.tangem.domain.appcurrency.model.AppCurrency
import com.tangem.domain.core.lce.Lce
import com.tangem.domain.express.models.ExpressError
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.TokensGroupType
import com.tangem.domain.models.TokensSortType
import com.tangem.domain.models.TotalFiatBalance
import com.tangem.domain.models.account.Account
import com.tangem.domain.collectibles.account.flow.CollectiblesAccountStatusFetcher
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.account.CollectiblesAccountStatusValue
import com.tangem.domain.models.account.MoneyAccountStatusValue
import com.tangem.domain.models.account.PredictionAccountStatusValue
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.network.NetworkAddress
import com.tangem.domain.models.quote.PriceChange
import com.tangem.domain.models.tokenlist.TokenList
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.moneyaccount.flow.MoneyAccountStatusFetcher
import com.tangem.domain.tangempay.WithdrawalResult
import com.tangem.domain.polymarket.PolymarketDepositWalletLock
import com.tangem.domain.polymarket.approval.PolymarketContracts
import com.tangem.domain.polymarket.interactor.PredictionWithdrawalFailure
import com.tangem.domain.polymarket.interactor.SubmitPredictionWithdrawalInteractor
import com.tangem.domain.polymarket.model.PolymarketAddresses
import com.tangem.domain.polymarket.model.PolymarketBridgeError
import com.tangem.domain.polymarket.model.PolymarketSigningError
import com.tangem.domain.polymarket.model.PredictionWithdrawDestination
import com.tangem.domain.polymarket.model.PredictionWithdrawError
import com.tangem.domain.polymarket.model.PredictionWithdrawalReceipt
import com.tangem.domain.polymarket.model.PreparedPredictionWithdrawal
import com.tangem.domain.swap.models.SwapCurrencyStatus
import com.tangem.domain.transaction.error.GetFeeError
import com.tangem.domain.transaction.usecase.IsFeeApproximateUseCase
import com.tangem.feature.swap.buildSwapCurrencyStatus
import com.tangem.feature.swap.domain.models.SwapAmount
import com.tangem.feature.swap.domain.models.domain.ExchangeProviderType
import com.tangem.feature.swap.domain.models.domain.LeastTokenInfo
import com.tangem.feature.swap.domain.models.domain.SwapPairLeast
import com.tangem.feature.swap.domain.models.domain.SwapProvider
import com.tangem.feature.swap.domain.models.ui.SwapState
import com.tangem.feature.swap.domain.models.ui.SwapTransactionState
import com.tangem.feature.swap.domain.models.ui.TokenSwapInfo
import com.tangem.feature.swap.models.ChangeCardsButtonState
import com.tangem.feature.swap.models.SwapButton
import com.tangem.feature.swap.models.SwapCardState
import com.tangem.feature.swap.models.SwapStateHolder
import com.tangem.feature.swap.models.TransactionCardType
import com.tangem.feature.swap.models.UiActions
import com.tangem.feature.swap.models.states.ProviderState
import com.tangem.feature.swap.models.PredictionTopUpLimits
import com.tangem.feature.swap.presentation.R
import com.tangem.feature.swap.router.SwapRoute
import com.tangem.feature.swap.ui.transfer.SwapTransferNotificationsFactory
import com.tangem.feature.swap.ui.transfer.SwapTransferStateBuilder
import com.tangem.features.commonfeatures.api.choosetoken.ChooseTokenBridge
import com.tangem.features.commonfeatures.api.choosetoken.ChooseTokenResult
import com.tangem.features.commonfeatures.api.choosetoken.ChooserBlock
import com.tangem.features.commonfeatures.api.choosetoken.PaymentAccountTokens
import com.tangem.test.mock.MockAccounts
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import com.tangem.utils.extensions.orZero
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.flow.flowOf
import com.tangem.features.send.api.subcomponents.feeSelector.entity.FeeItem
import com.tangem.features.send.api.subcomponents.feeSelector.entity.FeeSelectorUM
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import org.junit.jupiter.params.provider.CsvSource
import java.math.BigDecimal
import java.util.Locale

/**
 * Tests for mode-based withdrawal detection driven by [AccountFlow] plus the hidden/no-op reverse
 * (swap-direction) button whenever the swap screen is opened in an account flow (Tangem Pay
 * top-up/withdraw via swap).
 *
 * [SwapModel.isTangemPayWithdrawal] is true as soon as `accountFlow is Withdraw`, regardless of what is
 * in the FROM slot, and stays true for a FROM slot holding an [Account.Payment] token outside any account
 * flow. The reverse button is forced [ChangeCardsButtonState.HIDDEN] whenever an [AccountFlow] is present,
 * and the callback [SwapModel] exposes for it (`uiState.onChangeCardsClicked`) is a no-op.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal class SwapModelAccountFlowTest : SwapModelTestBase() {

    @BeforeEach
    fun setUp() {
        setUpBase()
        // initTokens() always reaches updateFeePaidCryptoCurrencyFor(...) for a non-null FROM slot (unless
        // the FROM account is Account.Payment); a bare relaxed mock return for this use case fails an
        // internal Either cast, which silently cancels the initTokens() coroutine under its SupervisorJob
        // and leaves uiState at its Empty-card initial value. Stub it so tests that populate real FROM/TO
        // statuses actually observe the resolved card content.
        coEvery {
            getFeePaidCryptoCurrencyStatusSyncUseCase(userWalletId = any(), cryptoCurrencyStatus = any())
        } returns Either.Right(null)
        // With a non-null FROM/TO pair, initTokens() also kicks off initSwapPairs() → swapInteractor.getPair(...)
        // under Unconfined dispatchers. A bare relaxed-mock Either return fails a downstream cast; stub a
        // real Left so that branch resolves via createInitialErrorState (which does not touch receiveCardData/
        // sendCardData's fiatSymbolOverride/isSelectionLocked/tokenSymbol, so it doesn't affect these tests).
        coEvery {
            swapInteractor.getPair(
                fromSwapCurrencyStatus = any(),
                toSwapCurrencyStatus = any(),
                filterProviderTypes = any()
            )
        } returns Either.Left(ExpressError.UnknownError())
        coEvery {
            getMinimumTransactionAmountSyncUseCase(userWalletId = any(), cryptoCurrencyStatus = any())
        } returns Either.Right(null)
    }

    @Test
    fun `GIVEN Withdraw flow WHEN isTangemPayWithdrawal THEN true regardless of FROM slot`() = runTest {
        // Arrange
        val model = createModel(accountFlow = AccountFlow.Withdraw)
        val fromWithPortfolioAccount = swapCurrencyStatus(account = mockk<Account.CryptoPortfolio>(relaxed = true))

        // Act
        val result = model.isTangemPayWithdrawal(fromWithPortfolioAccount)

        // Assert
        assertThat(result).isTrue()
    }

    @Test
    fun `GIVEN TopUp flow WHEN FROM is a normal wallet token THEN isTangemPayWithdrawal false`() =
        runTest {
            // Arrange — in a real TopUp flow, FROM is resolved to a wallet token from a crypto-portfolio
            // account (the Payment account is the TO side); it is never Account.Payment. See
            // InitialCurrenciesResolver.resolveAccountTopUpFromPriority, which only ever draws FROM from
            // cryptoPortfolioAccounts/cryptoCurrencyList.
            val model = createModel(accountFlow = AccountFlow.TopUp)
            val fromWithPortfolioAccount = swapCurrencyStatus(account = mockk<Account.CryptoPortfolio>(relaxed = true))

            // Act
            val result = model.isTangemPayWithdrawal(fromWithPortfolioAccount)

            // Assert
            assertThat(result).isFalse()
        }

    @Test
    fun `GIVEN no account flow WHEN FROM is a Payment account THEN isTangemPayWithdrawal true`() =
        runTest {
            // Arrange — a regular (non-Tangem-Pay) swap entry (accountFlow == null) still lets the user
            // manually pick the Payment account as FROM (Settings.SwapFrom keeps the payment account
            // visible). The slot-based check must catch that case so it is routed through withdrawal
            // handling (CEX-only providers).
            val model = createModel(accountFlow = null)
            val fromWithPaymentAccount = swapCurrencyStatus(account = Account.Payment(userWalletId))

            // Act
            val result = model.isTangemPayWithdrawal(fromWithPaymentAccount)

            // Assert
            assertThat(result).isTrue()
        }

    @Test
    fun `GIVEN a target-only destination WHEN state emitted THEN reverse button HIDDEN`() = runTest {
        // Arrange
        val from = buildSwapCurrencyStatus(userWallet = mockk(relaxed = true))
        val to = from.copy(account = Account.Prediction(userWalletId))
        coEvery {
            initialCurrenciesResolver.invoke(
                userWalletId = any(),
                initialCryptoCurrency = any(),
                swapCurrencyPosition = any(),
                accountFlow = any(),
                initialToCryptoCurrency = any(),
            )
        } returns (from to to)

        // Act
        val model = createModel(accountFlow = null)
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.changeCardsButtonState).isEqualTo(ChangeCardsButtonState.HIDDEN)
    }

    @Test
    fun `GIVEN a portfolio destination WHEN state emitted THEN reverse button not forced hidden`() = runTest {
        // Arrange
        val from = buildSwapCurrencyStatus(userWallet = mockk(relaxed = true))
        coEvery {
            initialCurrenciesResolver.invoke(
                userWalletId = any(),
                initialCryptoCurrency = any(),
                swapCurrencyPosition = any(),
                accountFlow = any(),
                initialToCryptoCurrency = any(),
            )
        } returns (from to from)

        // Act
        val model = createModel(accountFlow = null)
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.changeCardsButtonState).isNotEqualTo(ChangeCardsButtonState.HIDDEN)
    }

    @Test
    fun `GIVEN an account flow WHEN state emitted THEN reverse button HIDDEN`() = runTest {
        // Arrange & Act
        val model = createModel(accountFlow = AccountFlow.TopUp)

        // Assert
        assertThat(model.uiState.changeCardsButtonState).isEqualTo(ChangeCardsButtonState.HIDDEN)
    }

    @Test
    fun `GIVEN an account flow WHEN model constructed THEN the very first state is already HIDDEN`() =
        runTest {
            // Arrange — `initTokens()` (and every other `modelScope.launch { ... }` in `init {}`) is
            // dispatched on `main`/`mainImmediate`/`default`; the base's default dispatchers are all
            // `Dispatchers.Unconfined`, which would run those bodies synchronously during construction
            // and, via the setter, independently re-force HIDDEN — masking a bug in the `_uiState`
            // field initializer itself. Using `StandardTestDispatcher` for every role instead defers
            // all of that until the scheduler is advanced, so the assertion below observes the
            // initializer's value directly.
            val deferred = StandardTestDispatcher(testScheduler)

            // Act
            val model = createModel(
                accountFlow = AccountFlow.Withdraw,
                dispatchers = TestingCoroutineDispatcherProvider(
                    main = deferred,
                    mainImmediate = deferred,
                    io = deferred,
                    default = deferred,
                ),
            )

            // Assert — nothing async has run yet: the resolver `initTokens()` calls hasn't been invoked,
            // proving this is the pre-async, initializer-produced state, not a later setter-driven write.
            coVerify(exactly = 0) {
                initialCurrenciesResolver.invoke(
                    userWalletId = any(),
                    initialCryptoCurrency = any(),
                    swapCurrencyPosition = any(),
                    accountFlow = any(),
                    initialToCryptoCurrency = any(),
                )
            }
            assertThat(model.uiState.changeCardsButtonState).isEqualTo(ChangeCardsButtonState.HIDDEN)

            // Sanity: once the deferred work runs, the setter keeps enforcing the same rule.
            advanceUntilIdle()
            assertThat(model.uiState.changeCardsButtonState).isEqualTo(ChangeCardsButtonState.HIDDEN)
        }

    @Test
    fun `GIVEN no account flow WHEN state emitted THEN reverse button not forced hidden`() = runTest {
        // Arrange & Act — standalone swap screen (no Tangem Pay account flow) must not be affected.
        val model = createModel(accountFlow = null)

        // Assert
        assertThat(model.uiState.changeCardsButtonState).isNotEqualTo(ChangeCardsButtonState.HIDDEN)
    }

    @Test
    fun `GIVEN an account flow WHEN onChangeCardsClicked invoked THEN no-op`() = runTest {
        // Arrange
        val model = createModel(accountFlow = AccountFlow.Withdraw)
        val fromStatus = swapCurrencyStatus()
        val toStatus = swapCurrencyStatus()
        model.dataState = model.dataState.copy(
            fromSwapCurrencyStatus = fromStatus,
            toSwapCurrencyStatus = toStatus,
        )
        val dataStateBeforeClick = model.dataState

        // Act
        model.uiState.onChangeCardsClicked()

        // Assert — the reverse (swap-direction) action never ran: dataState is untouched.
        assertThat(model.dataState).isSameInstanceAs(dataStateBeforeClick)
    }

    // -------------------------------------------------------------------------
    // Restrict withdraw FROM selector to the Payment account + hide Markets
    // -------------------------------------------------------------------------

    @Test
    fun `GIVEN Withdraw flow WHEN from selector settings THEN Markets hidden`() = runTest {
        // Arrange & Act
        val model = createModel(accountFlow = AccountFlow.Withdraw)
        advanceUntilIdle()

        // Assert
        assertThat(model.chooseFromTokenBridge.settings.chooserBlock).isInstanceOf(ChooserBlock.None::class.java)
        model.onDestroy()
    }

    @Test
    fun `GIVEN Withdraw flow WHEN from tokenFilter applied THEN only payment account tokens pass`() = runTest {
        // Arrange
        val model = createModel(accountFlow = AccountFlow.Withdraw)
        advanceUntilIdle()
        val paymentAccountStatus = MockAccounts.createPaymentAccountStatus(userWalletId = userWalletId)
        val usdcPolygonStatus: CryptoCurrencyStatus = mockk(relaxed = true)
        val cryptoPortfolioStatus: AccountStatus.Personal = mockk(relaxed = true)
        val btcStatus: CryptoCurrencyStatus = mockk(relaxed = true)

        // Act
        val predicate = model.chooseFromTokenBridge.tokenFilter.value

        // Assert
        assertThat(predicate(paymentAccountStatus, usdcPolygonStatus)).isTrue()
        assertThat(predicate(cryptoPortfolioStatus, btcStatus)).isFalse()
        model.onDestroy()
    }

    @Test
    fun `GIVEN Withdraw flow WHEN FROM is already resolved to the payment token THEN tokenFilter still includes it`() =
        runTest {
            // Arrange — reproduces the REAL withdraw condition, where initTokens() has already resolved FROM
            // to the account's payment token before filterTokensFromSelector() runs, so
            // dataState.fromSwapCurrencyStatus is non-null and points at that very token. baseFilter
            // (the regular/non-withdraw predicate) excludes the already-picked FROM token — applying that
            // exclusion here would filter out the only row the Payment-only selector has, rendering it
            // empty. The predicate above (which leaves fromSwapCurrencyStatus null) does not catch this.
            val model = createModel(accountFlow = AccountFlow.Withdraw)
            advanceUntilIdle()
            val paymentAccountStatus = MockAccounts.createPaymentAccountStatus(userWalletId = userWalletId)
            val paymentAccount = paymentAccountStatus.account
            val usdcPolygonStatus: CryptoCurrencyStatus = mockk(relaxed = true)
            val resolvedFrom = swapCurrencyStatus(account = paymentAccount, currency = usdcPolygonStatus.currency)
            model.dataState = model.dataState.copy(fromSwapCurrencyStatus = resolvedFrom)

            // Act
            val predicate = model.chooseFromTokenBridge.tokenFilter.value

            // Assert — the payment token still appears despite being the currently-selected FROM.
            assertThat(predicate(paymentAccountStatus, usdcPolygonStatus)).isTrue()
            model.onDestroy()
        }

    @Test
    fun `GIVEN Withdraw flow WHEN to selector settings THEN Markets stays shown`() = runTest {
        // Arrange & Act — the TO bridge is unaffected by the withdraw-FROM restriction.
        val model = createModel(accountFlow = AccountFlow.Withdraw)
        advanceUntilIdle()

        // Assert
        assertThat(model.chooseToTokenBridge.settings.chooserBlock).isInstanceOf(ChooserBlock.Market::class.java)
        model.onDestroy()
    }

    @Test
    fun `GIVEN Withdraw flow WHEN from selector settings THEN payment account lists every issued token`() = runTest {
        // Arrange & Act
        val model = createModel(accountFlow = AccountFlow.Withdraw)
        advanceUntilIdle()

        // Assert
        assertThat(model.chooseFromTokenBridge.settings.paymentAccountTokens)
            .isEqualTo(PaymentAccountTokens.IssuedTokens)
        model.onDestroy()
    }

    @ParameterizedTest
    @MethodSource("provideWithdrawFlows")
    fun `GIVEN a withdraw flow WHEN to selector settings THEN the payment account is hidden`(
        accountFlow: AccountFlow,
    ) = runTest {
        // Arrange & Act
        val model = createModel(accountFlow = accountFlow)
        advanceUntilIdle()

        // Assert
        assertThat(model.chooseToTokenBridge.settings.paymentAccountTokens)
            .isEqualTo(PaymentAccountTokens.Hidden)
        model.onDestroy()
    }

    @Test
    fun `GIVEN TopUp flow WHEN from selector settings THEN the payment account is hidden`() = runTest {
        // Arrange & Act — funding the account from itself is not an operation the user can make.
        val model = createModel(accountFlow = AccountFlow.TopUp)
        advanceUntilIdle()

        // Assert
        assertThat(model.chooseFromTokenBridge.settings.paymentAccountTokens)
            .isEqualTo(PaymentAccountTokens.Hidden)
        model.onDestroy()
    }

    @Test
    fun `GIVEN TopUp flow WHEN from selector settings THEN Markets stays shown`() = runTest {
        // Arrange & Act — only Withdraw restricts the FROM selector; TopUp keeps the plain SwapFrom settings.
        val model = createModel(accountFlow = AccountFlow.TopUp)
        advanceUntilIdle()

        // Assert
        assertThat(model.chooseFromTokenBridge.settings.chooserBlock).isInstanceOf(ChooserBlock.Market::class.java)
        model.onDestroy()
    }

    @Test
    fun `GIVEN TopUp flow WHEN to selector settings THEN the account's issued tokens are the destinations`() = runTest {
        // Arrange & Act — topping up targets the account, so every network it is issued on is a destination.
        val model = createModel(accountFlow = AccountFlow.TopUp)
        advanceUntilIdle()

        // Assert
        assertThat(model.chooseToTokenBridge.settings).isEqualTo(
            ChooseTokenBridge.Settings.SwapTo.copy(paymentAccountTokens = PaymentAccountTokens.IssuedTokens),
        )
        model.onDestroy()
    }

    @ParameterizedTest
    @MethodSource("provideProviderFilters")
    fun `GIVEN an account flow and a pair source WHEN providers are filtered THEN only the allowed types are kept`(
        filter: ProviderFilter,
    ) = runTest {
        // Arrange
        val model = createModel(accountFlow = filter.accountFlow)
        val cexProvider = swapProvider(id = "cex-1", type = ExchangeProviderType.CEX)
        val dexProvider = swapProvider(id = "dex-1", type = ExchangeProviderType.DEX)
        val pair = SwapPairLeast(
            from = LeastTokenInfo(contractAddress = "0xfrom", network = "ethereum"),
            to = LeastTokenInfo(contractAddress = "0xto", network = "ethereum"),
            providers = listOf(cexProvider, dexProvider),
        )
        val from = swapCurrencyStatus(account = filter.createSourceAccount(userWalletId))
        val to = swapCurrencyStatus()
        every {
            swapInteractor.extractFromSwapCurrencyFromPair(pair, from, to)
        } returns from.takeIf { filter.isPairSourceMatched }

        // Act
        val result = invokeFilterTangemPayProviders(
            model = model,
            pairs = listOf(pair),
            fromSwapCurrencyStatus = from,
            toSwapCurrencyStatus = to,
        )

        // Assert
        assertThat(result.single().providers.map(SwapProvider::type)).containsExactlyElementsIn(filter.expectedTypes)
        model.onDestroy()
    }

    // -------------------------------------------------------------------------
    // Abstract "USD" TO card + account-flow screen titles
    // -------------------------------------------------------------------------

    @Test
    fun `GIVEN TopUp flow WHEN model constructed THEN receive card is USD locked and title is Add funds`() =
        runTest {
            // Arrange
            val wallet = accountFlowUserWallet()
            val fromStatus = buildSwapCurrencyStatus(wallet)
            val toStatus = buildSwapCurrencyStatus(wallet)
            coEvery {
                initialCurrenciesResolver.invoke(
                    userWalletId = any(),
                    initialCryptoCurrency = any(),
                    swapCurrencyPosition = any(),
                    accountFlow = any(),
                    initialToCryptoCurrency = any(),
                )
            } returns (fromStatus to toStatus)

            // Act
            val model = createModel(accountFlow = AccountFlow.TopUp)

            // Assert
            val receiveCard = model.uiState.receiveCardData as SwapCardState.SwapCardData
            assertThat(receiveCard.fiatSymbolOverride).isEqualTo("USD")
            assertThat(receiveCard.isSelectionLocked).isTrue()
            assertThat(receiveCard.currencyIconState).isInstanceOf(CurrencyIconState.PaymentAccount::class.java)
            assertThat(model.uiState.titleId).isEqualTo(R.string.tangempay_card_details_add_funds)
        }

    @Test
    fun `GIVEN TopUp flow WHEN model constructed THEN send card is not locked`() = runTest {
        // Arrange
        val wallet = accountFlowUserWallet()
        val fromStatus = buildSwapCurrencyStatus(wallet)
        val toStatus = buildSwapCurrencyStatus(wallet)
        coEvery {
            initialCurrenciesResolver.invoke(
                userWalletId = any(),
                initialCryptoCurrency = any(),
                swapCurrencyPosition = any(),
                accountFlow = any(),
                initialToCryptoCurrency = any(),
            )
        } returns (fromStatus to toStatus)

        // Act
        val model = createModel(accountFlow = AccountFlow.TopUp)

        // Assert — only the TO (receive) card is abstracted; FROM keeps its real token icon, not the
        // Payment-account avatar.
        val sendCard = model.uiState.sendCardData as SwapCardState.SwapCardData
        assertThat(sendCard.fiatSymbolOverride).isNull()
        assertThat(sendCard.isSelectionLocked).isFalse()
        assertThat(sendCard.currencyIconState).isNotInstanceOf(CurrencyIconState.PaymentAccount::class.java)
    }

    @Test
    fun `GIVEN Withdraw flow WHEN model constructed THEN title is Withdraw and receive card unaffected`() =
        runTest {
            // Arrange
            val wallet = accountFlowUserWallet()
            val fromStatus = buildSwapCurrencyStatus(wallet)
            val toStatus = buildSwapCurrencyStatus(wallet)
            coEvery {
                initialCurrenciesResolver.invoke(
                    userWalletId = any(),
                    initialCryptoCurrency = any(),
                    swapCurrencyPosition = any(),
                    accountFlow = any(),
                    initialToCryptoCurrency = any(),
                )
            } returns (fromStatus to toStatus)

            // Act
            val model = createModel(accountFlow = AccountFlow.Withdraw)

            // Assert — Withdraw only changes the title; TO stays a normal, selectable card with its real
            // token icon, not the Payment-account avatar.
            assertThat(model.uiState.titleId).isEqualTo(R.string.tangempay_card_details_withdraw)
            val receiveCard = model.uiState.receiveCardData as SwapCardState.SwapCardData
            assertThat(receiveCard.fiatSymbolOverride).isNull()
            assertThat(receiveCard.isSelectionLocked).isFalse()
            assertThat(receiveCard.currencyIconState).isNotInstanceOf(CurrencyIconState.PaymentAccount::class.java)
        }

    @Test
    fun `GIVEN no account flow WHEN model constructed THEN title stays default Swap`() = runTest {
        // Arrange & Act
        val model = createModel(accountFlow = null)

        // Assert
        assertThat(model.uiState.titleId).isEqualTo(R.string.common_swap)
    }

    @Test
    fun `GIVEN TopUp flow WHEN model constructed THEN CTA mode matches an equivalent non-account swap run`() =
        runTest {
            // Arrange — hard constraint: abstracting the TO card must NOT repurpose the main button. Rather
            // than asserting the mode is "in" the full set of Mode entries (which is tautological — no value
            // of that type could ever fail it), drive the SAME stubbed FROM/TO pair through a plain,
            // non-account swap run and an account-flow (TopUp) run and assert they land on the IDENTICAL
            // CTA mode. This directly proves the account-flow presentation layer does not alter the CTA — a
            // future change that hardcodes/repurposes the CTA under an account flow would make the two
            // diverge and fail this test.
            val wallet = accountFlowUserWallet()
            val fromStatus = buildSwapCurrencyStatus(wallet)
            val toStatus = buildSwapCurrencyStatus(wallet)
            coEvery {
                initialCurrenciesResolver.invoke(
                    userWalletId = any(),
                    initialCryptoCurrency = any(),
                    swapCurrencyPosition = any(),
                    accountFlow = any(),
                    initialToCryptoCurrency = any(),
                )
            } returns (fromStatus to toStatus)

            // Act
            val plainSwapModel = createModel(accountFlow = null)
            val topUpModel = createModel(accountFlow = AccountFlow.TopUp)

            // Assert — same CTA mode regardless of account flow, and it is a real (non-"Send") mode.
            assertThat(topUpModel.uiState.swapButton.mode).isEqualTo(plainSwapModel.uiState.swapButton.mode)
            assertThat(topUpModel.uiState.swapButton.mode).isEqualTo(SwapButton.Mode.SWAP)
        }

    @Test
    fun `GIVEN TopUp flow WHEN isTangemPayWithdrawal THEN only the FROM slot account decides`() = runTest {
        // Arrange
        val model = createModel(accountFlow = AccountFlow.TopUp)
        val fromWithPaymentAccount = swapCurrencyStatus(account = Account.Payment(userWalletId))
        val fromWithPortfolioAccount = swapCurrencyStatus(account = mockk<Account.CryptoPortfolio>(relaxed = true))

        // Act & Assert — TopUp is not a withdrawal, so only the FROM slot's Account type matters.
        assertThat(model.isTangemPayWithdrawal(fromWithPaymentAccount)).isTrue()
        assertThat(model.isTangemPayWithdrawal(fromWithPortfolioAccount)).isFalse()
    }

    // -------------------------------------------------------------------------
    // Non-account swap entries unchanged (accountFlow = null) — completes the
    // existing title/reverse coverage with the selector-settings assertion.
    // -------------------------------------------------------------------------

    @Test
    fun `GIVEN no account flow WHEN model constructed THEN from and to selector settings are SwapFrom and SwapTo`() =
        runTest {
            // Arrange & Act
            val model = createModel(accountFlow = null)
            advanceUntilIdle()

            // Assert — a regular (non-Tangem-Pay) swap entry keeps the plain selector settings.
            assertThat(model.chooseFromTokenBridge.settings).isEqualTo(ChooseTokenBridge.Settings.SwapFrom)
            assertThat(model.chooseToTokenBridge.settings).isEqualTo(ChooseTokenBridge.Settings.SwapTo)
            model.onDestroy()
        }

    // -------------------------------------------------------------------------
    // Transfer <-> swap branch on the FROM token, locked against the mode refactor.
    // `shouldTransferInsteadOfSwap`/`updateTransfer` are stubbed directly (same technique as the rest of this
    // file) rather than exercised through the real SwapTransferInteractorImpl (covered by its own domain
    // tests) — the goal here is only to prove SwapModel reacts correctly to whichever branch the interactor
    // picks: a real account top-up has FROM = the account's own USDC-Polygon token exactly when the transfer
    // branch is taken (TO is the abstract-USD card over that same underlying token).
    // -------------------------------------------------------------------------

    @Test
    fun `GIVEN TopUp flow WHEN from is transfer-eligible (account's own token) THEN transfer path taken and no provider requested`() =
        runTest {
            // Arrange
            val fromStatus = swapCurrencyStatus()
            val toStatus = swapCurrencyStatus()
            coEvery {
                initialCurrenciesResolver.invoke(
                    userWalletId = any(),
                    initialCryptoCurrency = any(),
                    swapCurrencyPosition = any(),
                    accountFlow = any(),
                    initialToCryptoCurrency = any(),
                )
            } returns (fromStatus to toStatus)
            every { swapTransferInteractor.shouldTransferInsteadOfSwap(any(), any()) } returns true
            val transferState: SwapState.Transfer = mockk(relaxed = true)
            coEvery {
                swapTransferInteractor.updateTransfer(
                    fromSwapCurrencyStatus = any(),
                    toSwapCurrencyStatus = any(),
                    fromTokenAmount = any(),
                    feePaidCurrencyStatus = any(),
                    fee = any(),
                )
            } returns transferState

            // Act
            val model = createModel(accountFlow = AccountFlow.TopUp)
            advanceUntilIdle()

            // Assert — transfer path taken: the transfer state lands in dataState and no provider list was
            // ever requested from the express backend.
            assertThat(model.dataState.currentTransferState).isSameInstanceAs(transferState)
            coVerify(exactly = 0) {
                swapInteractor.getPair(
                    fromSwapCurrencyStatus = any(),
                    toSwapCurrencyStatus = any(),
                    filterProviderTypes = any(),
                )
            }
            model.onDestroy()
        }

    @Test
    fun `GIVEN TopUp flow WHEN from is not transfer-eligible (a different token) THEN swap path taken and provider list requested`() =
        runTest {
            // Arrange
            val fromStatus = swapCurrencyStatus()
            val toStatus = swapCurrencyStatus()
            coEvery {
                initialCurrenciesResolver.invoke(
                    userWalletId = any(),
                    initialCryptoCurrency = any(),
                    swapCurrencyPosition = any(),
                    accountFlow = any(),
                    initialToCryptoCurrency = any(),
                )
            } returns (fromStatus to toStatus)
            every { swapTransferInteractor.shouldTransferInsteadOfSwap(any(), any()) } returns false

            // Act
            val model = createModel(accountFlow = AccountFlow.TopUp)
            advanceUntilIdle()

            // Assert — swap path taken: the provider list was requested for the exact FROM/TO pair, and no
            // transfer state was ever recorded.
            coVerify(exactly = 1) {
                swapInteractor.getPair(
                    fromSwapCurrencyStatus = fromStatus,
                    toSwapCurrencyStatus = toStatus,
                    filterProviderTypes = any(),
                )
            }
            assertThat(model.dataState.currentTransferState).isNull()
            model.onDestroy()
        }

    @Test
    fun `GIVEN a prediction withdraw WHEN checked THEN it is not a Tangem Pay withdrawal`() = runTest {
        // Arrange
        val model = createModel(accountFlow = AccountFlow.PredictionWithdraw)
        val fromCollateral = swapCurrencyStatus(account = Account.Prediction(userWalletId))

        // Act
        val actual = model.isTangemPayWithdrawal(fromCollateral)

        // Assert
        assertThat(actual).isFalse()
        model.onDestroy()
    }

    @Test
    fun `GIVEN a prediction withdraw WHEN reverse is clicked THEN the pair does not flip`() = runTest {
        // Arrange
        val (collateral, destination) = stubResolvedPredictionPair()
        val model = createModel(accountFlow = AccountFlow.PredictionWithdraw)
        advanceUntilIdle()

        // Act
        model.uiState.onChangeCardsClicked()
        advanceUntilIdle()

        // Assert
        assertThat(model.dataState.fromSwapCurrencyStatus).isSameInstanceAs(collateral)
        assertThat(model.dataState.toSwapCurrencyStatus).isSameInstanceAs(destination)
        model.onDestroy()
    }

    @Test
    fun `GIVEN no account flow and the collateral in FROM WHEN reverse is clicked THEN the pair does not flip`() =
        runTest {
            // Arrange
            val (collateral, destination) = stubResolvedPredictionPair()
            val model = createModel(accountFlow = null)
            advanceUntilIdle()

            // Act
            model.uiState.onChangeCardsClicked()
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.changeCardsButtonState).isEqualTo(ChangeCardsButtonState.HIDDEN)
            assertThat(model.dataState.fromSwapCurrencyStatus).isSameInstanceAs(collateral)
            assertThat(model.dataState.toSwapCurrencyStatus).isSameInstanceAs(destination)
            model.onDestroy()
        }

    @Test
    fun `GIVEN a prediction withdraw WHEN the state is built THEN the send card is locked and the title is Withdraw`() =
        runTest {
            // Arrange
            val (collateral, destination) = stubResolvedPredictionPair()
            stubTransferState()
            stubTransferStateBuilderPassthrough()
            every { getSelectedAppCurrencyUseCase.invoke() } returns flowOf(
                AppCurrency(code = "EUR", name = "Euro", symbol = "€").right(),
            )

            // Act
            val model = createModel(accountFlow = AccountFlow.PredictionWithdraw)
            advanceUntilIdle()

            // Assert
            val sendCard = model.uiState.sendCardData as SwapCardState.SwapCardData
            assertThat(sendCard.isSelectionLocked).isTrue()
            assertThat(sendCard.currencyIconState).isEqualTo(CurrencyIconState.PredictionAccount())
            assertThat(sendCard.fiatSymbolOverride).isEqualTo(AppCurrency.Default.code)
            assertThat(sendCard.amountCurrencyOverride).isEqualTo(AppCurrency.Default)
            val expectedBalance = collateral.status.value.amount.format {
                fiat(AppCurrency.Default.code, AppCurrency.Default.symbol)
            }
            assertThat(sendCard.balance)
                .isEqualTo(resourceReference(R.string.common_balance, wrappedList(expectedBalance)))
            val receiveCard = model.uiState.receiveCardData as SwapCardState.SwapCardData
            assertThat(receiveCard.tokenSymbol).isEqualTo(stringReference(destination.currency.symbol))
            assertThat(receiveCard.fiatSymbolOverride).isNull()
            assertThat(receiveCard.amountCurrencyOverride).isNull()
            assertThat(model.uiState.titleId).isEqualTo(R.string.prediction_main_withdraw)
            assertThat(model.uiState.changeCardsButtonState).isEqualTo(ChangeCardsButtonState.HIDDEN)
            model.onDestroy()
        }

    @ParameterizedTest
    @CsvSource(
        value = [
            "en-US|1.235|$1.235",
            "en-US|10.999999|$10.999999",
            "en-US|1.2399999|$1.239999",
            "en-US|1.230000|$1.23",
            "en-US|10|$10.00",
            "en-US|0|$0.00",
            "en-US|0.000001|$0.000001",
            "en-US|0.009999|$0.009999",
            "en-US|1234.567890|$1,234.56789",
            "en-US|null|—",
            "de-DE|1234.567890|1.234,56789\u00a0$",
            "de-DE|0.000001|0,000001\u00a0$",
        ],
        delimiter = '|',
        nullValues = ["null"],
    )
    fun `GIVEN a prediction balance WHEN withdrawing THEN the USD balance preserves spendable precision`(
        localeTag: String,
        balance: String?,
        expected: String,
    ) = runTest {
        // Arrange
        val originalLocale = Locale.getDefault()
        Locale.setDefault(Locale.forLanguageTag(localeTag))
        try {
            val (collateral, _) = stubResolvedPredictionPair()
            every { collateral.status.value.amount } returns balance?.toBigDecimal()
            stubTransferState()
            stubTransferStateBuilderPassthrough()

            // Act
            val model = createModel(accountFlow = AccountFlow.PredictionWithdraw)
            try {
                advanceUntilIdle()

                // Assert
                val sendCard = model.uiState.sendCardData as SwapCardState.SwapCardData
                assertThat(sendCard.balance)
                    .isEqualTo(resourceReference(R.string.common_balance, wrappedList(expected)))
            } finally {
                model.onDestroy()
            }
        } finally {
            Locale.setDefault(originalLocale)
        }
    }

    @Test
    fun `GIVEN a prediction withdraw WHEN entering USD THEN collateral amount and precision are preserved`() = runTest {
        val (collateral, destination) = stubResolvedPredictionPair(
            collateral = polygonUsdcDestination().copy(account = Account.Prediction(userWalletId)),
        )
        every { collateral.status.value.fiatRate } returns BigDecimal("0.85")
        every { collateral.currency.displayDecimals } returns 6
        every { getSelectedAppCurrencyUseCase.invoke() } returns flowOf(
            AppCurrency(code = "EUR", name = "Euro", symbol = "€").right(),
        )
        coEvery {
            swapTransferInteractor.updateTransfer(any(), any(), any(), any(), any())
        } answers {
            transferState(collateral, destination, arg<String>(2).parseBigDecimalOrNull().orZero(), false)
        }
        val model = createModel(
            accountFlow = AccountFlow.PredictionWithdraw,
            dispatchers = deferredDispatchers(),
            swapTransferStateBuilder = realSwapTransferStateBuilder(),
        )
        advanceUntilIdle()

        val sendCard = model.uiState.sendCardData as SwapCardState.SwapCardData
        (sendCard.type as TransactionCardType.Inputtable).onCurrencyChange(true)
        model.enterAmount("1.234567")
        advanceUntilIdle()

        val updatedCard = model.uiState.sendCardData as SwapCardState.SwapCardData
        val amountField = requireNotNull(updatedCard.amountField)
        assertThat(updatedCard.amountCurrencyOverride).isEqualTo(AppCurrency.Default)
        assertThat(amountField.isFiatValue).isFalse()
        assertThat(amountField.cryptoAmount.value).isEqualTo(BigDecimal("1.234567"))
        assertThat(amountField.cryptoAmount.decimals).isEqualTo(collateral.currency.displayDecimals)
        assertThat(amountField.value).isEqualTo("1.234567")
        coVerify {
            swapTransferInteractor.updateTransfer(collateral, destination, "1.234567", any(), any())
        }

        val maxAmount = BigDecimal("9.876543")
        every { swapInteractor.getTokenBalance(collateral.status) } returns SwapAmount(maxAmount, 6)
        requireNotNull(model.uiState.onMaxAmountSelected).invoke()
        advanceUntilIdle()

        val maxCard = model.uiState.sendCardData as SwapCardState.SwapCardData
        assertThat(maxCard.amountCurrencyOverride).isEqualTo(AppCurrency.Default)
        assertThat(requireNotNull(maxCard.amountField).cryptoAmount.value).isEqualTo(maxAmount)
        assertThat(requireNotNull(maxCard.amountField).value).isEqualTo(maxAmount.parseBigDecimal(decimals = 6))
        coVerify {
            swapTransferInteractor.updateTransfer(collateral, destination, maxAmount.parseBigDecimal(decimals = 6), any(), any())
        }
        model.onDestroy()
    }

    @Test
    fun `GIVEN a prediction withdraw WHEN the balance updates THEN the source balance stays in USD`() = runTest {
        val (collateral, _) = stubResolvedPredictionPair()
        stubTransferState()
        stubTransferStateBuilderPassthrough()
        val updatedAmount = BigDecimal("7.5")
        val updatedStatus = collateral.status.copy(
            value = mockk<CryptoCurrencyStatus.Value>(relaxed = true) {
                every { amount } returns updatedAmount
            },
        )
        val collateralCurrency = collateral.currency
        val predictionValue = mockk<PredictionAccountStatusValue.Active>(relaxed = true) {
            every { depositStatus(collateralCurrency, any()) } returns updatedStatus
        }
        every { singleAccountStatusSupplier(any()) } returns flowOf(
            AccountStatus.Prediction(account = Account.Prediction(userWalletId), value = predictionValue),
        )

        val model = createModel(accountFlow = AccountFlow.PredictionWithdraw)
        advanceUntilIdle()

        val sendCard = model.uiState.sendCardData as SwapCardState.SwapCardData
        val expectedBalance = updatedAmount.format { fiat(AppCurrency.Default.code, AppCurrency.Default.symbol) }
        assertThat(sendCard.balance)
            .isEqualTo(resourceReference(R.string.common_balance, wrappedList(expectedBalance)))
        assertThat(sendCard.amountCurrencyOverride).isEqualTo(AppCurrency.Default)
        model.onDestroy()
    }

    @ParameterizedTest
    @MethodSource("provideAccountTopUps")
    fun `GIVEN an account top-up WHEN the state is built THEN the receive card is locked and the title is Add funds`(
        topUp: AccountTopUp,
    ) = runTest {
        // Arrange
        stubResolvedAccountPair(toAccount = topUp.createAccount(userWalletId))

        // Act
        val model = createModel(accountFlow = topUp.accountFlow)
        advanceUntilIdle()

        // Assert
        val receiveCard = model.uiState.receiveCardData as SwapCardState.SwapCardData
        assertThat(receiveCard.isSelectionLocked).isTrue()
        assertThat(model.uiState.titleId).isEqualTo(R.string.common_add_funds)
        assertThat(model.uiState.changeCardsButtonState).isEqualTo(ChangeCardsButtonState.HIDDEN)
        model.onDestroy()
    }

    @ParameterizedTest
    @MethodSource("provideAccountTopUps")
    fun `GIVEN an account top-up with accounts mode off WHEN the state is built THEN both cards show account names`(
        topUp: AccountTopUp,
    ) = runTest {
        // Arrange
        val (from, _) = stubResolvedAccountPair(toAccount = topUp.createAccount(userWalletId))

        // Act
        val model = createModel(accountFlow = topUp.accountFlow)
        advanceUntilIdle()

        // Assert
        val sendTitle = (model.uiState.sendCardData as SwapCardState.SwapCardData).type.accountTitleUM
        val receiveTitle = (model.uiState.receiveCardData as SwapCardState.SwapCardData).type.accountTitleUM
        assertThat((sendTitle as AccountTitleUM.Account).name).isEqualTo(from.account.accountName.toUM().value)
        assertThat(receiveTitle).isEqualTo(
            AccountTitleUM.Account(
                prefixText = resourceReference(R.string.swapping_to_account_title),
                name = resourceReference(topUp.nameId),
                icon = topUp.icon,
            ),
        )
        model.onDestroy()
    }

    @Test
    fun `GIVEN a money top-up WHEN the account balance changes THEN the receive currency takes the new balance`() =
        runTest {
            // Arrange
            val accountToken = usdcPolygonToken()
            val wallet = accountFlowUserWallet()
            val updatedValue = moneyAccountValue(accountToken, BigDecimal("7.5"))
            val to = SwapCurrencyStatus(
                userWallet = wallet,
                status = requireNotNull(moneyAccountValue(accountToken, BigDecimal.ONE).cryptoCurrencyStatus),
                account = Account.Money(userWalletId),
            )
            coEvery {
                initialCurrenciesResolver.invoke(
                    userWalletId = any(),
                    initialCryptoCurrency = any(),
                    swapCurrencyPosition = any(),
                    accountFlow = any(),
                    initialToCryptoCurrency = any(),
                )
            } returns (buildSwapCurrencyStatus(wallet) to to)
            every { singleAccountStatusSupplier(any()) } returns flowOf(
                AccountStatus.Money(account = Account.Money(userWalletId), value = updatedValue),
            )

            // Act
            val model = createModel(accountFlow = AccountFlow.MoneyTopUp)
            advanceUntilIdle()

            // Assert
            assertThat(model.dataState.toSwapCurrencyStatus?.status).isEqualTo(updatedValue.cryptoCurrencyStatus)
            model.onDestroy()
        }

    @Test
    fun `GIVEN a money withdraw WHEN the state is built THEN the account is a locked source titled Withdraw`() =
        runTest {
            // Arrange
            stubResolvedAccountPair(
                fromAccount = Account.Money(userWalletId),
                toAccount = Account.Personal.createMainAccount(userWalletId),
            )

            // Act
            val model = createModel(accountFlow = AccountFlow.MoneyWithdraw)
            advanceUntilIdle()

            // Assert
            val sendCard = model.uiState.sendCardData as SwapCardState.SwapCardData
            assertThat(sendCard.isSelectionLocked).isTrue()
            assertThat(sendCard.type.accountTitleUM).isEqualTo(
                AccountTitleUM.Account(
                    prefixText = resourceReference(R.string.swapping_from_account_title),
                    name = resourceReference(R.string.money_account_main_name),
                    icon = AccountIconUM.Money,
                ),
            )
            assertThat(model.uiState.titleId).isEqualTo(R.string.tangempay_card_details_withdraw)
            assertThat(model.uiState.changeCardsButtonState).isEqualTo(ChangeCardsButtonState.HIDDEN)
            model.onDestroy()
        }

    @Test
    fun `GIVEN a money withdraw WHEN the tokens resolve THEN the fee is paid in the account token`() = runTest {
        // Arrange
        val (from, _) = stubResolvedAccountPair(
            fromAccount = Account.Money(userWalletId),
            toAccount = Account.Personal.createMainAccount(userWalletId),
        )

        // Act
        val model = createModel(accountFlow = AccountFlow.MoneyWithdraw)
        advanceUntilIdle()

        // Assert
        assertThat(model.dataState.feePaidCryptoCurrency).isSameInstanceAs(from.status)
        coVerify(exactly = 0) {
            getFeePaidCryptoCurrencyStatusSyncUseCase(userWalletId = any(), cryptoCurrencyStatus = any())
        }
        model.onDestroy()
    }

    @Test
    fun `GIVEN a money withdraw WHEN the network coin fee is requested THEN it is refused`() = runTest {
        // Arrange
        stubResolvedAccountPair(
            fromAccount = Account.Money(userWalletId),
            toAccount = Account.Personal.createMainAccount(userWalletId),
        )
        every { swapTransferInteractor.shouldTransferInsteadOfSwap(any(), any()) } returns true
        stubTransferState()
        stubTransferStateBuilderPassthrough()
        coEvery { swapTransferInteractor.loadFee(any(), any(), any()) } returns mockk<TransactionFee>().right()
        val model = createModel(accountFlow = AccountFlow.MoneyWithdraw, dispatchers = deferredDispatchers())
        advanceUntilIdle()
        model.enterAmount("5")
        advanceUntilIdle()

        // Act
        val result = model.feeSelectorRepository.loadFee()

        // Assert
        assertThat(result).isEqualTo(GetFeeError.UnknownError.left())
        coVerify(exactly = 0) { swapTransferInteractor.loadFee(any(), any(), any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN a money withdraw WHEN the transfer is sent THEN the account and its history are read again`() = runTest {
        // Arrange
        val model = createTopUpTransferModel(
            accountFlow = AccountFlow.MoneyWithdraw,
            toAccount = Account.Personal.createMainAccount(userWalletId),
            fromAccount = Account.Money(userWalletId),
        )

        // Act
        model.uiState.swapButton.onClick()
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 1) { moneyAccountStatusFetcher(MoneyAccountStatusFetcher.Params(userWalletId)) }
        coVerify(exactly = 1) { txHistoryContentUpdateEmitter.triggerUpdate() }
        model.onDestroy()
    }

    @Test
    fun `GIVEN a prediction top-up WHEN the state is built THEN the receive card shows the prediction account in USD`() =
        runTest {
            // Arrange
            val (_, collateral) = stubResolvedAccountPair()

            // Act
            val model = createModel(accountFlow = AccountFlow.PredictionTopUp)
            advanceUntilIdle()

            // Assert
            val receiveCard = model.uiState.receiveCardData as SwapCardState.SwapCardData
            val expectedBalance = collateral.status.value.amount.format {
                fiat(
                    fiatCurrencyCode = AppCurrency.Default.code,
                    fiatCurrencySymbol = AppCurrency.Default.symbol,
                )
            }
            assertThat(receiveCard.currencyIconState).isEqualTo(CurrencyIconState.PredictionAccount())
            assertThat(receiveCard.fiatSymbolOverride).isEqualTo("USD")
            assertThat(receiveCard.balance)
                .isEqualTo(resourceReference(R.string.common_balance, wrappedList(expectedBalance)))
            assertThat(receiveCard.tokenSymbol).isEqualTo(stringReference(collateral.currency.symbol))
            model.onDestroy()
        }

    @Test
    fun `GIVEN a collectibles top-up WHEN the state is built THEN the receive card shows the vault in USD and is locked`() =
        runTest {
            // Arrange
            val (_, vault) = stubResolvedAccountPair(toAccount = Account.Collectibles(userWalletId))

            // Act
            val model = createModel(accountFlow = AccountFlow.CollectiblesTopUp)
            advanceUntilIdle()

            // Assert
            val receiveCard = model.uiState.receiveCardData as SwapCardState.SwapCardData
            val expectedBalance = vault.status.value.amount.format {
                fiat(
                    fiatCurrencyCode = AppCurrency.Default.code,
                    fiatCurrencySymbol = AppCurrency.Default.symbol,
                )
            }
            assertThat(receiveCard.currencyIconState).isEqualTo(CurrencyIconState.CollectiblesAccount())
            assertThat(receiveCard.fiatSymbolOverride).isEqualTo("USD")
            assertThat(receiveCard.balance)
                .isEqualTo(resourceReference(R.string.common_balance, wrappedList(expectedBalance)))
            assertThat(receiveCard.isSelectionLocked).isTrue()
            assertThat(model.uiState.titleId).isEqualTo(R.string.common_add_funds)
            model.onDestroy()
        }

    @Test
    fun `GIVEN a prediction top-up WHEN the prediction balance changes THEN the receive card shows the new USD balance`() =
        runTest {
            // Arrange
            val (_, collateral) = stubResolvedAccountPair()
            val updatedAmount = BigDecimal("7.5")
            val updatedCollateralStatus = collateral.status.copy(
                value = mockk<CryptoCurrencyStatus.Value>(relaxed = true) {
                    every { amount } returns updatedAmount
                },
            )
            val collateralCurrency = collateral.currency
            val predictionStatusValue = mockk<PredictionAccountStatusValue.Active>(relaxed = true) {
                every { depositStatus(collateralCurrency, any()) } returns updatedCollateralStatus
            }
            every { singleAccountStatusSupplier(any()) } returns flowOf(
                AccountStatus.Prediction(account = Account.Prediction(userWalletId), value = predictionStatusValue),
            )

            // Act
            val model = createModel(accountFlow = AccountFlow.PredictionTopUp)
            advanceUntilIdle()

            // Assert
            val receiveCard = model.uiState.receiveCardData as SwapCardState.SwapCardData
            val expectedBalance = updatedAmount.format {
                fiat(
                    fiatCurrencyCode = AppCurrency.Default.code,
                    fiatCurrencySymbol = AppCurrency.Default.symbol,
                )
            }
            assertThat(receiveCard.balance)
                .isEqualTo(resourceReference(R.string.common_balance, wrappedList(expectedBalance)))
            model.onDestroy()
        }

    @Test
    fun `GIVEN a collectibles top-up WHEN the vault balance changes THEN the receive card shows the new USD balance`() =
        runTest {
            // Arrange
            val (_, vault) = stubResolvedAccountPair(toAccount = Account.Collectibles(userWalletId))
            val updatedAmount = BigDecimal("7.5")
            val updatedVaultStatus = vault.status.copy(
                value = mockk<CryptoCurrencyStatus.Value>(relaxed = true) {
                    every { amount } returns updatedAmount
                },
            )
            val vaultStatusValue = mockk<CollectiblesAccountStatusValue.Onboarded>(relaxed = true) {
                every { cryptoCurrencyStatus } returns updatedVaultStatus
            }
            every { singleAccountStatusSupplier(any()) } returns flowOf(
                AccountStatus.Collectibles(account = Account.Collectibles(userWalletId), value = vaultStatusValue),
            )

            // Act
            val model = createModel(accountFlow = AccountFlow.CollectiblesTopUp)
            advanceUntilIdle()

            // Assert
            val receiveCard = model.uiState.receiveCardData as SwapCardState.SwapCardData
            val expectedBalance = updatedAmount.format {
                fiat(
                    fiatCurrencyCode = AppCurrency.Default.code,
                    fiatCurrencySymbol = AppCurrency.Default.symbol,
                )
            }
            assertThat(receiveCard.balance)
                .isEqualTo(resourceReference(R.string.common_balance, wrappedList(expectedBalance)))
            model.onDestroy()
        }

    @Test
    fun `GIVEN a prediction top-up WHEN the state is built THEN the send card stays selectable`() = runTest {
        // Arrange
        stubResolvedAccountPair()

        // Act
        val model = createModel(accountFlow = AccountFlow.PredictionTopUp)
        advanceUntilIdle()

        // Assert
        val sendCard = model.uiState.sendCardData as SwapCardState.SwapCardData
        assertThat(sendCard.isSelectionLocked).isFalse()
        assertThat(sendCard.currencyIconState).isNotInstanceOf(CurrencyIconState.PaymentAccount::class.java)
        model.onDestroy()
    }

    @Test
    fun `GIVEN a prediction top-up WHEN the destination is unresolved THEN the empty receive card is still locked`() =
        runTest {
            // Arrange
            stubUnresolvedDestination()

            // Act
            val model = createModel(accountFlow = AccountFlow.PredictionTopUp)
            advanceUntilIdle()

            // Assert
            assertThat((model.uiState.receiveCardData as SwapCardState.Empty).isSelectionLocked).isTrue()
            assertThat((model.uiState.sendCardData as SwapCardState.SwapCardData).isSelectionLocked).isFalse()
            model.onDestroy()
        }

    @Test
    fun `GIVEN an account top-up WHEN the destination is unresolved THEN the empty receive card is still locked`() =
        runTest {
            // Arrange
            stubUnresolvedDestination()

            // Act
            val model = createModel(accountFlow = AccountFlow.TopUp)
            advanceUntilIdle()

            // Assert
            assertThat((model.uiState.receiveCardData as SwapCardState.Empty).isSelectionLocked).isTrue()
            model.onDestroy()
        }

    @Test
    fun `GIVEN a prediction top-up WHEN reverse is clicked THEN the pair does not flip`() = runTest {
        // Arrange
        val (from, collateral) = stubResolvedAccountPair()
        val model = createModel(accountFlow = AccountFlow.PredictionTopUp)
        advanceUntilIdle()

        // Act
        model.uiState.onChangeCardsClicked()
        advanceUntilIdle()

        // Assert
        assertThat(model.dataState.fromSwapCurrencyStatus).isSameInstanceAs(from)
        assertThat(model.dataState.toSwapCurrencyStatus).isSameInstanceAs(collateral)
        model.onDestroy()
    }

    @Test
    fun `GIVEN a prediction top-up WHEN the transfer is sent THEN the funding window opens`() = runTest {
        // Arrange
        val model = createTopUpTransferModel(accountFlow = AccountFlow.PredictionTopUp)

        // Act
        model.uiState.swapButton.onClick()
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { predictionFundingWindow.openForDeposit(userWalletId) }
        verify { router.replaceAll(SwapRoute.Success) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN a prediction top-up WHEN the swap is sent THEN the funding window opens`() = runTest {
        // Arrange
        val model = createTopUpSwapModel(accountFlow = AccountFlow.PredictionTopUp)

        // Act
        model.uiState.swapButton.onClick()
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { predictionFundingWindow.openForDeposit(userWalletId) }
        verify { router.replaceAll(SwapRoute.Success) }
        model.onDestroy()
    }

    @ParameterizedTest
    @MethodSource("provideAccountTopUps")
    fun `GIVEN an account top-up WHEN the transfer is sent THEN only the target account is read again`(
        topUp: AccountTopUp,
    ) = runTest {
        // Arrange
        val model = createTopUpTransferModel(
            accountFlow = topUp.accountFlow,
            toAccount = topUp.createAccount(userWalletId),
        )

        // Act
        model.uiState.swapButton.onClick()
        advanceUntilIdle()

        // Assert
        coVerify(exactly = topUp.collectiblesReads) {
            collectiblesAccountStatusFetcher(CollectiblesAccountStatusFetcher.Params(userWalletId))
        }
        coVerify(exactly = topUp.moneyReads) { moneyAccountStatusFetcher(MoneyAccountStatusFetcher.Params(userWalletId)) }
        coVerify(exactly = topUp.moneyReads) { txHistoryContentUpdateEmitter.triggerUpdate() }
        model.onDestroy()
    }

    @ParameterizedTest
    @MethodSource("provideAccountTopUps")
    fun `GIVEN an account top-up WHEN the swap is sent THEN only the target account is read again`(
        topUp: AccountTopUp,
    ) = runTest {
        // Arrange
        val model = createTopUpSwapModel(
            accountFlow = topUp.accountFlow,
            toAccount = topUp.createAccount(userWalletId),
        )

        // Act
        model.uiState.swapButton.onClick()
        advanceUntilIdle()

        // Assert
        coVerify(exactly = topUp.collectiblesReads) {
            collectiblesAccountStatusFetcher(CollectiblesAccountStatusFetcher.Params(userWalletId))
        }
        coVerify(exactly = topUp.moneyReads) { moneyAccountStatusFetcher(MoneyAccountStatusFetcher.Params(userWalletId)) }
        coVerify(exactly = topUp.moneyReads) { txHistoryContentUpdateEmitter.triggerUpdate() }
        model.onDestroy()
    }

    @Test
    fun `GIVEN a money top-up sent WHEN the screen closes before the delay THEN the account is read after the delay`() =
        runTest {
            // Arrange
            var reads = 0
            coEvery { moneyAccountStatusFetcher(any<MoneyAccountStatusFetcher.Params>()) } coAnswers {
                reads++
                Unit.right()
            }
            var historyReloads = 0
            coEvery { txHistoryContentUpdateEmitter.triggerUpdate() } coAnswers { historyReloads++ }
            val model = createTopUpTransferModel(
                accountFlow = AccountFlow.MoneyTopUp,
                toAccount = Account.Money(userWalletId),
            )
            model.uiState.swapButton.onClick()
            runCurrent()

            // Act
            model.onDestroy()
            advanceTimeBy(ACCOUNT_REFRESH_DELAY_MILLIS - 1)
            runCurrent()
            val readsBeforeDelay = reads
            val historyReloadsBeforeDelay = historyReloads
            advanceTimeBy(1)
            runCurrent()

            // Assert
            assertThat(readsBeforeDelay).isEqualTo(0)
            assertThat(reads).isEqualTo(1)
            assertThat(historyReloadsBeforeDelay).isEqualTo(0)
            assertThat(historyReloads).isEqualTo(1)
        }

    @ParameterizedTest
    @MethodSource("provideTransferFeeTypes")
    fun `GIVEN a selected fee WHEN the transfer is sent THEN one Transaction sent with Source Transfer and its fee type`(
        feeType: AnalyticsParam.FeeType,
    ) = runTest {
        // Arrange
        val model = createTopUpTransferModel(accountFlow = null, feeType = feeType)
        val events = mutableListOf<AnalyticsEvent>()
        every { analyticsEventHandler.send(capture(events)) } returns Unit

        // Act
        model.uiState.swapButton.onClick()
        advanceUntilIdle()

        // Assert
        val transactionSent = events.filterIsInstance<Basic.TransactionSent>()
        assertThat(transactionSent).hasSize(1)
        assertThat(transactionSent.single().params).containsAtLeast(
            AnalyticsParam.SOURCE, "Transfer",
            AnalyticsParam.FEE_TYPE, feeType.value,
        )
        model.onDestroy()
    }

    @Test
    fun `GIVEN a prediction top-up with a $10 minimum and a 0_5 USDC rate WHEN the transfer is built THEN the builder gets the limits in USDC`() =
        runTest {
            // Arrange
            coEvery { getPredictionTopUpMinimumUseCase(userWalletId, any()) } returns BigDecimal("10")
            coEvery { getCurrencyUSDQuoteUseCase(CryptoCurrency.RawID("usd-coin")) } returns BigDecimal("0.5")

            // Act
            val model = createTopUpTransferModel(accountFlow = AccountFlow.PredictionTopUp)

            // Assert
            val limits = capturedTopUpLimits().last()
            assertThat(limits?.minimum).isEqualTo(BigDecimal("20.000000"))
            assertThat(limits?.maximum).isEqualTo(BigDecimal("100000.000000"))
            coVerify { getCurrencyUSDQuoteUseCase(CryptoCurrency.RawID("usd-coin")) }
            model.onDestroy()
        }

    @Test
    fun `GIVEN a prediction top-up without a USD quote WHEN the transfer is built THEN the limits are converted one to one`() =
        runTest {
            // Arrange
            coEvery { getPredictionTopUpMinimumUseCase(userWalletId, any()) } returns BigDecimal("10")
            coEvery { getCurrencyUSDQuoteUseCase(any()) } returns null

            // Act
            val model = createTopUpTransferModel(accountFlow = AccountFlow.PredictionTopUp)

            // Assert
            assertThat(capturedTopUpLimits().last()?.minimum).isEqualTo(BigDecimal("10.000000"))
            model.onDestroy()
        }

    @Test
    fun `GIVEN no account flow WHEN the transfer is built THEN the prediction limits are not resolved`() = runTest {
        // Arrange
        coEvery { getPredictionTopUpMinimumUseCase(userWalletId, any()) } returns BigDecimal("10")

        // Act
        val model = createTopUpTransferModel(accountFlow = null)

        // Assert
        assertThat(capturedTopUpLimits().toSet()).containsExactly(null)
        coVerify(exactly = 0) { getPredictionTopUpMinimumUseCase(any(), any()) }
        model.onDestroy()
    }

    private fun capturedTopUpLimits(): List<PredictionTopUpLimits?> {
        val captured = mutableListOf<PredictionTopUpLimits?>()
        verify {
            swapTransferStateBuilder.createTransferState(
                actions = any(),
                transferState = any(),
                uiStateHolder = any(),
                feePaidCryptoCurrencyStatus = any(),
                feeSelectorUM = any(),
                isHighNetworkFee = any(),
                predictionTopUpLimits = captureNullable(captured),
            )
        }
        return captured
    }

    @Test
    fun `GIVEN no account flow WHEN the same transfer is sent THEN no funding window opens`() = runTest {
        // Arrange
        val model = createTopUpTransferModel(accountFlow = null)

        // Act
        model.uiState.swapButton.onClick()
        advanceUntilIdle()

        // Assert
        verify(exactly = 0) { predictionFundingWindow.openForDeposit(any()) }
        verify(exactly = 0) { predictionFundingWindow.open(any()) }
        verify { router.replaceAll(SwapRoute.Success) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN a prediction withdraw WHEN to selector settings THEN the chooser offers USDC on Polygon to add, hides payment tokens and joint accounts`() =
        runTest {
            // Arrange
            val model = createModel(accountFlow = AccountFlow.PredictionWithdraw)
            advanceUntilIdle()

            // Act
            val settings = model.chooseToTokenBridge.settings

            // Assert
            val chooserBlock = settings.chooserBlock as ChooserBlock.Predefined
            val predefinedTokens = chooserBlock.predefinedTokens.value
            assertThat(predefinedTokens).hasSize(1)
            val predefinedToken = predefinedTokens.single()
            assertThat(predefinedToken.token.id).isEqualTo(CryptoCurrency.RawID("usd-coin"))
            assertThat(predefinedToken.network.networkId).isEqualTo("polygon-pos")
            assertThat(predefinedToken.network.contractAddress)
                .isEqualTo(PolymarketContracts.USDC_TOKEN_ADDRESS)
            assertThat(predefinedToken.network.decimalCount).isEqualTo(6)
            assertThat(settings.paymentAccountTokens).isEqualTo(PaymentAccountTokens.Hidden)
            assertThat(settings.isJointAccountsShown).isFalse()
            model.onDestroy()
        }

    @Test
    fun `GIVEN a prediction withdraw WHEN the currencies settle THEN the to tokenFilter is left to the predefined chooser`() =
        runTest {
            // Arrange
            stubResolvedPredictionPair()
            val model = createModel(accountFlow = AccountFlow.PredictionWithdraw)
            advanceUntilIdle()
            val cryptoPortfolioStatus: AccountStatus.Personal = mockk(relaxed = true)
            val customStatus: CryptoCurrencyStatus = mockk(relaxed = true) {
                every { currency.isCustom } returns true
            }

            // Act
            val toPredicate = model.chooseToTokenBridge.tokenFilter.value

            // Assert
            assertThat(toPredicate(cryptoPortfolioStatus, customStatus)).isTrue()
            model.onDestroy()
        }

    @Test
    fun `GIVEN a prediction withdraw WHEN no amount is entered yet THEN the button already reads Withdraw`() = runTest {
        // Arrange
        stubResolvedPredictionPair()
        stubTransferState()
        stubTransferStateBuilderPassthrough()

        // Act
        val model = createModel(accountFlow = AccountFlow.PredictionWithdraw)
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.swapButton.mode).isEqualTo(SwapButton.Mode.TRANSFER)
        assertThat(model.uiState.swapButton.title).isEqualTo(resourceReference(R.string.prediction_main_withdraw))
        model.onDestroy()
    }

    @Test
    fun `GIVEN a prediction withdraw WHEN the button goes into progress THEN it reads Withdrawing`() = runTest {
        // Arrange
        stubResolvedPredictionPair()
        stubTransferState()
        stubTransferStateBuilderPassthrough()
        val model = createModel(accountFlow = AccountFlow.PredictionWithdraw)
        advanceUntilIdle()

        // Act
        model.uiState = model.uiState.copy(
            swapButton = model.uiState.swapButton.copy(mode = SwapButton.Mode.SWAP_PROGRESSING),
        )

        // Assert
        assertThat(model.uiState.swapButton.mode).isEqualTo(SwapButton.Mode.TRANSFER_PROGRESSING)
        assertThat(model.uiState.swapButton.title).isEqualTo(resourceReference(R.string.common_withdrawing))
        model.onDestroy()
    }

    @Test
    fun `GIVEN a Tangem Pay withdraw WHEN no amount is entered yet THEN the button keeps its default label`() =
        runTest {
            // Arrange

            // Act
            val model = createModel(accountFlow = AccountFlow.Withdraw)
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.swapButton.title).isNull()
            model.onDestroy()
        }

    @Test
    fun `GIVEN a prediction withdraw WHEN the destinations request fails THEN an error is shown`() = runTest {
        // Arrange
        val currencyStatus: CryptoCurrencyStatus = mockk(relaxed = true)
        val portfolioStatus = personalAccountStatus(listOf(currencyStatus))
        every { multiAccountStatusListSupplier() } returns
            flowOf(listOf(accountStatusList(listOf(portfolioStatus))))
        coEvery { getPredictionWithdrawDestinationsUseCase(any()) } returns PolymarketBridgeError.Network.left()

        // Act
        val model = createModel(accountFlow = AccountFlow.PredictionWithdraw)
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { messageSender.send(any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN a prediction withdraw WHEN a destination is picked THEN the transfer path is taken and no provider is requested`() =
        runTest {
            // Arrange
            stubResolvedPredictionPair()
            every { swapTransferInteractor.shouldTransferInsteadOfSwap(any(), any()) } returns false
            val transferState = stubTransferState()

            // Act
            val model = createModel(accountFlow = AccountFlow.PredictionWithdraw)
            advanceUntilIdle()

            // Assert
            assertThat(model.dataState.currentTransferState).isSameInstanceAs(transferState)
            coVerify(exactly = 0) {
                swapInteractor.getPair(
                    fromSwapCurrencyStatus = any(),
                    toSwapCurrencyStatus = any(),
                    filterProviderTypes = any(),
                )
            }
            model.onDestroy()
        }

    @Test
    fun `GIVEN a prediction withdraw WHEN the amount is entered THEN no network fee is requested, none is shown and the button needs none`() =
        runTest {
            // Arrange
            stubResolvedPredictionPair()
            stubTransferState()
            stubTransferStateBuilderPassthrough()
            val model = createModel(accountFlow = AccountFlow.PredictionWithdraw, dispatchers = deferredDispatchers())
            advanceUntilIdle()

            // Act
            model.enterAmount("5")
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 0) { feeSelectorReloadTrigger.triggerUpdate(any()) }
            verify {
                swapTransferStateBuilder.updateTransferButtonEnableState(
                    dataState = any(),
                    transferState = any(),
                    actions = any(),
                    uiStateHolder = any(),
                    feePaidCryptoCurrencyStatus = any(),
                    fee = null,
                    isTangemPayWithdrawal = true,
                    feeSelectorUM = null,
                    isHighNetworkFee = any(),
                )
            }
            model.onDestroy()
        }

    @Test
    fun `GIVEN a prediction withdraw WHEN the transfer state is built THEN the fee selector state is withheld from the builder`() =
        runTest {
            // Arrange
            stubResolvedPredictionPair()
            stubTransferState()
            stubTransferStateBuilderPassthrough()
            val model = createModel(accountFlow = AccountFlow.PredictionWithdraw, dispatchers = deferredDispatchers())
            advanceUntilIdle()

            // Act
            model.enterAmount("5")
            advanceUntilIdle()

            // Assert
            verify {
                swapTransferStateBuilder.createTransferState(
                    actions = any(),
                    transferState = any(),
                    uiStateHolder = any(),
                    feePaidCryptoCurrencyStatus = any(),
                    feeSelectorUM = null,
                    isHighNetworkFee = any(),
                )
            }
            model.onDestroy()
        }

    @Test
    fun `GIVEN a prediction withdraw WHEN confirmed THEN it is signed at once, tracked and the transfer success screen opens`() =
        runTest {
            // Arrange
            stubResolvedPredictionPair(destination = polygonUsdcDestination())
            stubTransferState(sendingAmount = BigDecimal("5"))
            stubTransferStateBuilderPassthrough()
            stubStoredPolymarketAddresses()
            every { swapTransferStateBuilder.createPredictionWithdrawalSentState(any(), any()) } answers { firstArg() }
            val prepared = preparedWithdrawal()
            val receipt: PredictionWithdrawalReceipt = mockk()
            coEvery { submitPredictionWithdrawalInteractor.prepare(any()) } returns prepared.right()
            coEvery { submitPredictionWithdrawalInteractor.confirm(prepared) } returns receipt.right()
            val model = createModel(accountFlow = AccountFlow.PredictionWithdraw, dispatchers = deferredDispatchers())
            val bottomSheetSlot = SlotTracker(model.flatSheetSlotNavigation)
            advanceUntilIdle()
            model.enterAmount("5")
            advanceUntilIdle()

            // Act
            model.uiState.swapButton.onClick()
            advanceUntilIdle()

            // Assert
            coVerifyOrder {
                submitPredictionWithdrawalInteractor.prepare(any())
                submitPredictionWithdrawalInteractor.confirm(prepared)
                predictionWithdrawalTracker.track(userWalletId)
            }
            verify { swapTransferStateBuilder.createPredictionWithdrawalSentState(any(), any()) }
            verify { router.replaceAll(SwapRoute.Success) }
            verify(exactly = 0) { messageSender.send(any()) }
            assertThat(bottomSheetSlot.results).isEmpty()
            coVerify(exactly = 0) { swapTransferInteractor.withdrawTangemPay(any(), any(), any(), any()) }
            model.onDestroy()
        }

    @Test
    fun `GIVEN the destinations are not loaded yet WHEN confirmed THEN they are fetched on demand and the withdrawal is submitted`() =
        runTest {
            // Arrange
            val destination = polygonUsdcDestination()
            stubResolvedPredictionPair(destination = destination)
            val withdrawDestination = PredictionWithdrawDestination(
                currencyId = destination.currency.id,
                chainId = POLYGON_CHAIN_ID,
                tokenAddress = USDC_CONTRACT_ADDRESS.lowercase(),
            )
            coEvery { getPredictionWithdrawDestinationsUseCase(any()) } returnsMany listOf(
                PolymarketBridgeError.Network.left(),
                mapOf(destination.currency.id to withdrawDestination).right(),
            )
            stubTransferState(sendingAmount = BigDecimal("5"))
            stubTransferStateBuilderPassthrough()
            stubStoredPolymarketAddresses()
            val params = slot<SubmitPredictionWithdrawalInteractor.Params>()
            coEvery { submitPredictionWithdrawalInteractor.prepare(capture(params)) } returns
                PredictionWithdrawalFailure.NothingToResend.left()
            val model = createModel(accountFlow = AccountFlow.PredictionWithdraw, dispatchers = deferredDispatchers())
            advanceUntilIdle()
            model.enterAmount("5")
            advanceUntilIdle()

            // Act
            model.uiState.swapButton.onClick()
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 2) { getPredictionWithdrawDestinationsUseCase(any()) }
            assertThat(params.captured.toChainId).isEqualTo(POLYGON_CHAIN_ID)
            assertThat(params.captured.toTokenAddress).isEqualTo(USDC_CONTRACT_ADDRESS.lowercase())
            model.onDestroy()
        }

    @Test
    fun `GIVEN a prediction withdraw WHEN confirmed THEN the recipient is the user's address on the destination network`() =
        runTest {
            // Arrange
            stubResolvedPredictionPair(destination = polygonUsdcDestination())
            stubTransferState(sendingAmount = BigDecimal("5"))
            stubTransferStateBuilderPassthrough()
            stubStoredPolymarketAddresses()
            val params = slot<SubmitPredictionWithdrawalInteractor.Params>()
            coEvery { submitPredictionWithdrawalInteractor.prepare(capture(params)) } returns
                mockk<PreparedPredictionWithdrawal>().right()
            coEvery { submitPredictionWithdrawalInteractor.confirm(any()) } returns
                mockk<PredictionWithdrawalReceipt>().right()
            val model = createModel(accountFlow = AccountFlow.PredictionWithdraw, dispatchers = deferredDispatchers())
            advanceUntilIdle()
            model.enterAmount("5")
            advanceUntilIdle()

            // Act
            model.uiState.swapButton.onClick()
            advanceUntilIdle()

            // Assert
            assertThat(params.captured).isEqualTo(
                SubmitPredictionWithdrawalInteractor.Params(
                    userWalletId = userWalletId,
                    walletId = userWalletId.stringValue,
                    ownerAddress = OWNER_ADDRESS,
                    depositWalletAddress = DEPOSIT_WALLET_ADDRESS,
                    amount = BigDecimal("5"),
                    toChainId = "137",
                    toTokenAddress = USDC_CONTRACT_ADDRESS.lowercase(),
                    recipientAddress = RECIPIENT_ADDRESS,
                ),
            )
            model.onDestroy()
        }

    @Test
    fun `GIVEN a native destination WHEN confirmed THEN the bridge's own chain and asset are sent back`() =
        runTest {
            // Arrange
            val destination = polygonCoinDestination()
            stubResolvedPredictionPair(
                destination = destination,
                withdrawDestination = PredictionWithdrawDestination(
                    currencyId = destination.currency.id,
                    chainId = POLYGON_CHAIN_ID,
                    tokenAddress = NATIVE_ASSET_ADDRESS,
                ),
            )
            stubTransferState(sendingAmount = BigDecimal("5"))
            stubTransferStateBuilderPassthrough()
            stubStoredPolymarketAddresses()
            val params = slot<SubmitPredictionWithdrawalInteractor.Params>()
            coEvery { submitPredictionWithdrawalInteractor.prepare(capture(params)) } returns
                mockk<PreparedPredictionWithdrawal>().right()
            coEvery { submitPredictionWithdrawalInteractor.confirm(any()) } returns
                mockk<PredictionWithdrawalReceipt>().right()
            val model = createModel(accountFlow = AccountFlow.PredictionWithdraw, dispatchers = deferredDispatchers())
            advanceUntilIdle()
            model.enterAmount("5")
            advanceUntilIdle()

            // Act
            model.uiState.swapButton.onClick()
            advanceUntilIdle()

            // Assert
            assertThat(params.captured.toChainId).isEqualTo(POLYGON_CHAIN_ID)
            assertThat(params.captured.toTokenAddress).isEqualTo(NATIVE_ASSET_ADDRESS)
            model.onDestroy()
        }

    @Test
    fun `GIVEN a prediction withdraw WHEN the interactor fails THEN an alert is shown and nothing is tracked`() =
        runTest {
            // Arrange
            stubResolvedPredictionPair(destination = polygonUsdcDestination())
            stubTransferState(sendingAmount = BigDecimal("5"))
            stubTransferStateBuilderPassthrough()
            stubStoredPolymarketAddresses()
            coEvery { submitPredictionWithdrawalInteractor.prepare(any()) } returns
                PredictionWithdrawalFailure.AddressUnavailable.left()
            val model = createModel(accountFlow = AccountFlow.PredictionWithdraw, dispatchers = deferredDispatchers())
            advanceUntilIdle()
            model.enterAmount("5")
            advanceUntilIdle()

            // Act
            model.uiState.swapButton.onClick()
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 0) { submitPredictionWithdrawalInteractor.confirm(any()) }
            verify(exactly = 0) { predictionWithdrawalTracker.track(any()) }
            verify(exactly = 1) { messageSender.send(any()) }
            verify(exactly = 0) { router.replaceAll(SwapRoute.Success) }
            model.onDestroy()
        }

    @Test
    fun `GIVEN a withdrawal already in flight WHEN confirmed THEN it is tracked, an alert is shown and the screen stays`() =
        runTest {
            // Arrange
            stubResolvedPredictionPair(destination = polygonUsdcDestination())
            stubTransferState(sendingAmount = BigDecimal("5"))
            stubTransferStateBuilderPassthrough()
            stubStoredPolymarketAddresses()
            coEvery { submitPredictionWithdrawalInteractor.prepare(any()) } returns
                PredictionWithdrawalFailure.AlreadyInFlight.left()
            coEvery { submitPredictionWithdrawalInteractor.resendUnacknowledged(any(), any()) } returns
                PredictionWithdrawalFailure.NothingToResend.left()
            val model = createModel(accountFlow = AccountFlow.PredictionWithdraw, dispatchers = deferredDispatchers())
            advanceUntilIdle()
            model.enterAmount("5")
            advanceUntilIdle()

            // Act
            model.uiState.swapButton.onClick()
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { predictionWithdrawalTracker.track(userWalletId) }
            coVerify(exactly = 0) { submitPredictionWithdrawalInteractor.confirm(any()) }
            val alert = slot<DialogMessage>()
            verify(exactly = 1) { messageSender.send(capture(alert)) }
            assertThat(alert.captured.message)
                .isEqualTo(resourceReference(R.string.prediction_withdraw_in_progress_message))
            verify(exactly = 0) { router.replaceAll(SwapRoute.Success) }
            model.onDestroy()
        }

    @Test
    fun `GIVEN an unsent withdrawal in flight refused as unlinked WHEN the wallet gets linked THEN the stored batch is resent and tracked`() =
        runTest {
            // Arrange
            stubWithdrawalInFlight(resent = unlinked())
            coEvery { polymarketWalletRelinker.relink(userWalletId) } returns true
            coEvery { submitPredictionWithdrawalInteractor.resend(userWalletId, userWalletId.stringValue) } returns
                mockk<PredictionWithdrawalReceipt>().right()
            val model = createPredictionWithdrawModel()

            // Act
            model.uiState.swapButton.onClick()
            advanceUntilIdle()

            // Assert
            coVerifyOrder {
                submitPredictionWithdrawalInteractor.resendUnacknowledged(userWalletId, userWalletId.stringValue)
                polymarketWalletRelinker.relink(userWalletId)
                submitPredictionWithdrawalInteractor.resend(userWalletId, userWalletId.stringValue)
                predictionWithdrawalTracker.track(userWalletId)
            }
            coVerify(exactly = 0) { submitPredictionWithdrawalInteractor.confirm(any()) }
            verify(exactly = 0) { polymarketWalletRelinker.stopAsking(any()) }
            assertInProgressAlertShown()
            verify(exactly = 0) { router.replaceAll(SwapRoute.Success) }
            model.onDestroy()
        }

    @Test
    fun `GIVEN an unsent withdrawal in flight refused as unlinked WHEN linking is dismissed THEN it is not resent again and stays tracked`() =
        runTest {
            // Arrange
            stubWithdrawalInFlight(resent = unlinked())
            coEvery { polymarketWalletRelinker.relink(userWalletId) } returns false
            val model = createPredictionWithdrawModel()

            // Act
            model.uiState.swapButton.onClick()
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 0) { submitPredictionWithdrawalInteractor.resend(any(), any()) }
            coVerify(exactly = 1) { polymarketWalletRelinker.relink(userWalletId) }
            verify(exactly = 0) { polymarketWalletRelinker.stopAsking(any()) }
            coVerify(exactly = 0) { submitPredictionWithdrawalInteractor.discardUnsent(any()) }
            verify(exactly = 1) { predictionWithdrawalTracker.track(userWalletId) }
            assertInProgressAlertShown()
            model.onDestroy()
        }

    @Test
    fun `GIVEN an unsent withdrawal in flight WHEN it is refused as unlinked again after linking THEN linking is not asked again`() =
        runTest {
            // Arrange
            stubWithdrawalInFlight(resent = unlinked())
            coEvery { polymarketWalletRelinker.relink(userWalletId) } returns true
            coEvery { submitPredictionWithdrawalInteractor.resend(userWalletId, userWalletId.stringValue) } returns
                unlinked()
            val model = createPredictionWithdrawModel()

            // Act
            model.uiState.swapButton.onClick()
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 1) { submitPredictionWithdrawalInteractor.resend(any(), any()) }
            verify(exactly = 1) { polymarketWalletRelinker.stopAsking(userWalletId) }
            verify(exactly = 1) { predictionWithdrawalTracker.track(userWalletId) }
            assertInProgressAlertShown()
            model.onDestroy()
        }

    @Test
    fun `GIVEN an unsent withdrawal in flight WHEN its resend may still have landed THEN linking is not asked and it stays tracked`() =
        runTest {
            // Arrange
            stubWithdrawalInFlight(
                resent = PredictionWithdrawalFailure.Rejected(PredictionWithdrawError.RelayerUnavailable).left(),
            )
            val model = createPredictionWithdrawModel()

            // Act
            model.uiState.swapButton.onClick()
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 0) { polymarketWalletRelinker.relink(any()) }
            verify(exactly = 1) { predictionWithdrawalTracker.track(userWalletId) }
            assertInProgressAlertShown()
            model.onDestroy()
        }

    @Test
    fun `GIVEN an unsent withdrawal in flight WHEN the relayer refuses its resend THEN an error is shown and nothing is tracked`() =
        runTest {
            // Arrange
            stubWithdrawalInFlight(
                resent = PredictionWithdrawalFailure.Rejected(PredictionWithdrawError.RelayerRejected(detail = null)).left(),
            )
            val model = createPredictionWithdrawModel()

            // Act
            model.uiState.swapButton.onClick()
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 0) { polymarketWalletRelinker.relink(any()) }
            verify(exactly = 0) { predictionWithdrawalTracker.track(any()) }
            val alert = slot<DialogMessage>()
            verify(exactly = 1) { messageSender.send(capture(alert)) }
            assertThat(alert.captured.message)
                .isNotEqualTo(resourceReference(R.string.prediction_withdraw_in_progress_message))
            verify(exactly = 0) { router.replaceAll(SwapRoute.Success) }
            model.onDestroy()
        }

    @Test
    fun `GIVEN an unsent withdrawal in flight WHEN another withdrawal holds its nonce THEN in progress is shown and nothing is tracked`() =
        runTest {
            // Arrange
            stubWithdrawalInFlight(
                resent = PredictionWithdrawalFailure.Rejected(PredictionWithdrawError.NonceTaken(detail = null)).left(),
            )
            val model = createPredictionWithdrawModel()

            // Act
            model.uiState.swapButton.onClick()
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 0) { polymarketWalletRelinker.relink(any()) }
            verify(exactly = 0) { predictionWithdrawalTracker.track(any()) }
            assertInProgressAlertShown()
            verify(exactly = 0) { router.replaceAll(SwapRoute.Success) }
            model.onDestroy()
        }

    @Test
    fun `GIVEN an unsent withdrawal in flight WHEN its resend is accepted THEN it is tracked without linking`() = runTest {
        // Arrange
        stubWithdrawalInFlight(resent = mockk<PredictionWithdrawalReceipt>().right())
        val model = createPredictionWithdrawModel()

        // Act
        model.uiState.swapButton.onClick()
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 0) { polymarketWalletRelinker.relink(any()) }
        coVerify(exactly = 0) { submitPredictionWithdrawalInteractor.resend(any(), any()) }
        verify(exactly = 1) { predictionWithdrawalTracker.track(userWalletId) }
        assertInProgressAlertShown()
        model.onDestroy()
    }

    @Test
    fun `GIVEN no unsent withdrawal in flight WHEN confirmed THEN it is only tracked`() = runTest {
        // Arrange
        stubWithdrawalInFlight()
        val model = createPredictionWithdrawModel()

        // Act
        model.uiState.swapButton.onClick()
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 0) { submitPredictionWithdrawalInteractor.resend(any(), any()) }
        coVerify(exactly = 0) { polymarketWalletRelinker.relink(any()) }
        verify(exactly = 1) { predictionWithdrawalTracker.track(userWalletId) }
        assertInProgressAlertShown()
        model.onDestroy()
    }

    @Test
    fun `GIVEN the withdrawal is unconfirmed WHEN confirmed THEN it is tracked and an alert is shown`() =
        runTest {
            // Arrange
            stubPredictionWithdrawal()
            coEvery { submitPredictionWithdrawalInteractor.confirm(any()) } returns
                PredictionWithdrawalFailure.Unconfirmed.left()
            val model = createPredictionWithdrawModel()

            // Act
            model.uiState.swapButton.onClick()
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { predictionWithdrawalTracker.track(userWalletId) }
            val alert = slot<DialogMessage>()
            verify(exactly = 1) { messageSender.send(capture(alert)) }
            assertThat(alert.captured.message)
                .isEqualTo(resourceReference(R.string.prediction_withdraw_in_progress_message))
            verify(exactly = 0) { router.replaceAll(SwapRoute.Success) }
            model.onDestroy()
        }

    @Test
    fun `GIVEN a session key operation holds the wallet WHEN confirmed THEN the wallet busy alert is shown`() = runTest {
        // Arrange
        stubResolvedPredictionPair(destination = polygonUsdcDestination())
        stubTransferState(sendingAmount = BigDecimal("5"))
        stubTransferStateBuilderPassthrough()
        stubStoredPolymarketAddresses()
        coEvery { submitPredictionWithdrawalInteractor.prepare(any()) } returns
            mockk<PreparedPredictionWithdrawal>().right()
        coEvery { submitPredictionWithdrawalInteractor.confirm(any()) } returns
            PredictionWithdrawalFailure.WalletBusy(PolymarketDepositWalletLock.Busy.FAST_TRADING_CHANGE).left()
        val model = createModel(accountFlow = AccountFlow.PredictionWithdraw, dispatchers = deferredDispatchers())
        advanceUntilIdle()
        model.enterAmount("5")
        advanceUntilIdle()

        // Act
        model.uiState.swapButton.onClick()
        advanceUntilIdle()

        // Assert
        val alert = slot<DialogMessage>()
        verify(exactly = 1) { messageSender.send(capture(alert)) }
        assertThat(alert.captured.message).isEqualTo(resourceReference(R.string.prediction_session_key_wallet_busy))
        verify(exactly = 0) { predictionWithdrawalTracker.track(any()) }
        verify(exactly = 0) { router.replaceAll(SwapRoute.Success) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN another operation holds the wallet WHEN confirmed THEN the busy alert is shown`() = runTest {
        // Arrange
        stubResolvedPredictionPair(destination = polygonUsdcDestination())
        stubTransferState(sendingAmount = BigDecimal("5"))
        stubTransferStateBuilderPassthrough()
        stubStoredPolymarketAddresses()
        coEvery { submitPredictionWithdrawalInteractor.prepare(any()) } returns
            mockk<PreparedPredictionWithdrawal>().right()
        coEvery { submitPredictionWithdrawalInteractor.confirm(any()) } returns
            PredictionWithdrawalFailure.WalletBusy(PolymarketDepositWalletLock.Busy.CLAIM).left()
        val model = createModel(accountFlow = AccountFlow.PredictionWithdraw, dispatchers = deferredDispatchers())
        advanceUntilIdle()
        model.enterAmount("5")
        advanceUntilIdle()

        // Act
        model.uiState.swapButton.onClick()
        advanceUntilIdle()

        // Assert
        val alert = slot<DialogMessage>()
        verify(exactly = 1) { messageSender.send(capture(alert)) }
        assertThat(alert.captured.message).isEqualTo(resourceReference(R.string.prediction_session_key_toast_busy))
        verify(exactly = 0) { predictionWithdrawalTracker.track(any()) }
        verify(exactly = 0) { router.replaceAll(SwapRoute.Success) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN the card tap is cancelled WHEN confirmed THEN no alert is shown`() = runTest {
        // Arrange
        stubResolvedPredictionPair(destination = polygonUsdcDestination())
        stubTransferState(sendingAmount = BigDecimal("5"))
        stubTransferStateBuilderPassthrough()
        stubStoredPolymarketAddresses()
        coEvery { submitPredictionWithdrawalInteractor.prepare(any()) } returns
            mockk<PreparedPredictionWithdrawal>().right()
        coEvery { submitPredictionWithdrawalInteractor.confirm(any()) } returns
            PredictionWithdrawalFailure.SigningFailed(PolymarketSigningError.UserCancelled).left()
        val model = createModel(accountFlow = AccountFlow.PredictionWithdraw, dispatchers = deferredDispatchers())
        advanceUntilIdle()
        model.enterAmount("5")
        advanceUntilIdle()

        // Act
        model.uiState.swapButton.onClick()
        advanceUntilIdle()

        // Assert
        verify(exactly = 0) { messageSender.send(any()) }
        verify(exactly = 0) { router.replaceAll(SwapRoute.Success) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN the card signing fails WHEN confirmed THEN an alert is shown`() = runTest {
        // Arrange
        stubResolvedPredictionPair(destination = polygonUsdcDestination())
        stubTransferState(sendingAmount = BigDecimal("5"))
        stubTransferStateBuilderPassthrough()
        stubStoredPolymarketAddresses()
        coEvery { submitPredictionWithdrawalInteractor.prepare(any()) } returns
            mockk<PreparedPredictionWithdrawal>().right()
        coEvery { submitPredictionWithdrawalInteractor.confirm(any()) } returns
            PredictionWithdrawalFailure.SigningFailed(PolymarketSigningError.CardError).left()
        val model = createModel(accountFlow = AccountFlow.PredictionWithdraw, dispatchers = deferredDispatchers())
        advanceUntilIdle()
        model.enterAmount("5")
        advanceUntilIdle()

        // Act
        model.uiState.swapButton.onClick()
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { messageSender.send(any()) }
        verify(exactly = 0) { predictionWithdrawalTracker.track(any()) }
        verify(exactly = 0) { router.replaceAll(SwapRoute.Success) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN an amount above the collateral balance WHEN entered THEN the primary button is disabled`() = runTest {
        // Arrange
        val (collateral, destination) = stubResolvedPredictionPair()
        val aboveBalance = requireNotNull(collateral.status.value.amount) + BigDecimal.ONE
        coEvery {
            swapTransferInteractor.updateTransfer(
                fromSwapCurrencyStatus = collateral,
                toSwapCurrencyStatus = destination,
                fromTokenAmount = aboveBalance.toPlainString(),
                feePaidCurrencyStatus = any(),
                fee = null,
            )
        } returns transferState(
            from = collateral,
            to = destination,
            amount = aboveBalance,
            isInsufficientBalance = true
        )
        val model = createModel(
            accountFlow = AccountFlow.PredictionWithdraw,
            dispatchers = deferredDispatchers(),
            swapTransferStateBuilder = realSwapTransferStateBuilder(),
        )
        advanceUntilIdle()

        // Act
        model.enterAmount(aboveBalance.toPlainString())
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.isInsufficientFunds).isTrue()
        model.onDestroy()
    }

    private fun realSwapTransferStateBuilder(): SwapTransferStateBuilder {
        val notificationsFactory: SwapTransferNotificationsFactory = mockk {
            every { getNotifications(any(), any(), any(), any(), any(), any()) } returns persistentListOf()
        }
        val isFeeApproximateUseCase: IsFeeApproximateUseCase = mockk {
            every { invoke(networkId = any(), amountType = any()) } returns false
        }
        return SwapTransferStateBuilder(
            notificationsFactory = notificationsFactory,
            isFeeApproximateUseCase = isFeeApproximateUseCase,
        )
    }

    private fun transferState(
        from: SwapCurrencyStatus,
        to: SwapCurrencyStatus,
        amount: BigDecimal,
        isInsufficientBalance: Boolean,
    ): SwapState.Transfer = SwapState.Transfer(
        userWallet = from.userWallet,
        fromTokenInfo = TokenSwapInfo(
            tokenAmount = SwapAmount(value = amount, decimals = from.currency.decimals),
            amountFiat = BigDecimal.ZERO,
            swapCurrencyStatus = from,
        ),
        toTokenInfo = TokenSwapInfo(
            tokenAmount = SwapAmount(value = amount, decimals = to.currency.decimals),
            amountFiat = BigDecimal.ZERO,
            swapCurrencyStatus = to,
        ),
        cryptoCurrencyWarning = null,
        isInsufficientBalance = isInsufficientBalance,
        appCurrency = AppCurrency.Default,
        isBalanceHidden = false,
        isAccountsMode = false,
        isFeeCoverage = false,
        sendingAmount = amount,
        tronFeeNotificationShowCount = 0,
        isAmountSubtractAvailable = false,
    )

    private fun TestScope.deferredDispatchers(): TestingCoroutineDispatcherProvider {
        val deferred = StandardTestDispatcher(testScheduler)
        return TestingCoroutineDispatcherProvider(
            main = deferred,
            mainImmediate = deferred,
            io = deferred,
            default = deferred,
        )
    }

    @Test
    fun `GIVEN the signed withdrawal is refused as unlinked WHEN the wallet gets linked THEN the signed batch is resent and its receipt used`() =
        runTest {
            // Arrange
            val prepared = stubUnlinkedWithdrawal()
            coEvery { polymarketWalletRelinker.relink(userWalletId) } returns true
            coEvery {
                submitPredictionWithdrawalInteractor.resend(
                    userWalletId,
                    userWalletId.stringValue,
                    followsRefusal = true,
                )
            } returns
                mockk<PredictionWithdrawalReceipt>().right()
            every { swapTransferStateBuilder.createPredictionWithdrawalSentState(any(), any()) } answers { firstArg() }
            val model = createPredictionWithdrawModel()

            // Act
            model.uiState.swapButton.onClick()
            advanceUntilIdle()

            // Assert
            coVerifyOrder {
                submitPredictionWithdrawalInteractor.confirm(prepared)
                polymarketWalletRelinker.relink(userWalletId)
                submitPredictionWithdrawalInteractor.resend(
                    userWalletId,
                    userWalletId.stringValue,
                    followsRefusal = true,
                )
                predictionWithdrawalTracker.track(userWalletId)
            }
            coVerify(exactly = 1) { submitPredictionWithdrawalInteractor.confirm(any()) }
            verify(exactly = 0) { polymarketWalletRelinker.stopAsking(any()) }
            coVerify(exactly = 0) { submitPredictionWithdrawalInteractor.discardUnsent(any()) }
            verify(exactly = 0) { messageSender.send(any()) }
            verify { router.replaceAll(SwapRoute.Success) }
            model.onDestroy()
        }

    @Test
    fun `GIVEN the signed withdrawal is refused as unlinked WHEN linking is dismissed THEN it is discarded unsent and an alert is shown`() =
        runTest {
            // Arrange
            stubUnlinkedWithdrawal()
            coEvery { polymarketWalletRelinker.relink(userWalletId) } returns false
            val model = createPredictionWithdrawModel()

            // Act
            model.uiState.swapButton.onClick()
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 1) { submitPredictionWithdrawalInteractor.confirm(any()) }
            coVerify(exactly = 0) { submitPredictionWithdrawalInteractor.resend(any(), any(), any()) }
            coVerify(exactly = 1) { submitPredictionWithdrawalInteractor.discardUnsent(any()) }
            verify(exactly = 1) { messageSender.send(any()) }
            verify(exactly = 0) { predictionWithdrawalTracker.track(any()) }
            verify(exactly = 0) { router.replaceAll(SwapRoute.Success) }
            model.onDestroy()
        }

    @Test
    fun `GIVEN the resent withdrawal is refused as unlinked again WHEN confirmed THEN it is discarded unsent and linking is not asked again`() =
        runTest {
            // Arrange
            stubUnlinkedWithdrawal()
            coEvery { polymarketWalletRelinker.relink(userWalletId) } returns true
            coEvery {
                submitPredictionWithdrawalInteractor.resend(
                    userWalletId,
                    userWalletId.stringValue,
                    followsRefusal = true,
                )
            } returns
                PredictionWithdrawalFailure.Rejected(PredictionWithdrawError.WalletNotAuthorized).left()
            val model = createPredictionWithdrawModel()

            // Act
            model.uiState.swapButton.onClick()
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 1) { submitPredictionWithdrawalInteractor.resend(any(), any(), any()) }
            verify(exactly = 1) { polymarketWalletRelinker.stopAsking(userWalletId) }
            coVerify(exactly = 1) { submitPredictionWithdrawalInteractor.discardUnsent(any()) }
            verify(exactly = 1) { messageSender.send(any()) }
            verify(exactly = 0) { router.replaceAll(SwapRoute.Success) }
            model.onDestroy()
        }

    @Test
    fun `GIVEN the signed withdrawal is rejected for another reason WHEN confirmed THEN linking is not asked and an alert is shown`() =
        runTest {
            // Arrange
            stubPredictionWithdrawal()
            coEvery { submitPredictionWithdrawalInteractor.confirm(any()) } returns
                PredictionWithdrawalFailure.Rejected(PredictionWithdrawError.RelayerUnavailable).left()
            val model = createPredictionWithdrawModel()

            // Act
            model.uiState.swapButton.onClick()
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 0) { polymarketWalletRelinker.relink(any()) }
            coVerify(exactly = 0) { submitPredictionWithdrawalInteractor.resend(any(), any(), any()) }
            coVerify(exactly = 0) { submitPredictionWithdrawalInteractor.discardUnsent(any()) }
            verify(exactly = 1) { messageSender.send(any()) }
            model.onDestroy()
        }

    @Test
    fun `GIVEN another withdrawal holds the nonce WHEN confirmed THEN the in progress alert is shown and nothing is tracked`() =
        runTest {
            // Arrange
            stubPredictionWithdrawal()
            coEvery { submitPredictionWithdrawalInteractor.confirm(any()) } returns
                PredictionWithdrawalFailure.Rejected(PredictionWithdrawError.NonceTaken(detail = "A different withdrawal with nonce 9")).left()
            val model = createPredictionWithdrawModel()

            // Act
            model.uiState.swapButton.onClick()
            advanceUntilIdle()

            // Assert
            val alert = slot<DialogMessage>()
            verify(exactly = 1) { messageSender.send(capture(alert)) }
            assertThat(alert.captured.message)
                .isEqualTo(resourceReference(R.string.prediction_withdraw_in_progress_message))
            verify(exactly = 0) { predictionWithdrawalTracker.track(any()) }
            verify(exactly = 0) { router.replaceAll(SwapRoute.Success) }
            model.onDestroy()
        }

    @Test
    fun `GIVEN the resent withdrawal finds another withdrawal on the nonce WHEN confirmed THEN the in progress alert is shown`() =
        runTest {
            // Arrange
            stubUnlinkedWithdrawal()
            coEvery { polymarketWalletRelinker.relink(userWalletId) } returns true
            coEvery {
                submitPredictionWithdrawalInteractor.resend(
                    userWalletId,
                    userWalletId.stringValue,
                    followsRefusal = true,
                )
            } returns
                PredictionWithdrawalFailure.Rejected(
                    PredictionWithdrawError.NonceTaken(detail = "A different withdrawal with nonce 9"),
                ).left()
            val model = createPredictionWithdrawModel()

            // Act
            model.uiState.swapButton.onClick()
            advanceUntilIdle()

            // Assert
            val alert = slot<DialogMessage>()
            verify(exactly = 1) { messageSender.send(capture(alert)) }
            assertThat(alert.captured.message)
                .isEqualTo(resourceReference(R.string.prediction_withdraw_in_progress_message))
            coVerify(exactly = 1) {
                submitPredictionWithdrawalInteractor.resend(
                    userWalletId,
                    userWalletId.stringValue,
                    followsRefusal = true,
                )
            }
            verify(exactly = 0) { predictionWithdrawalTracker.track(any()) }
            verify(exactly = 0) { router.replaceAll(SwapRoute.Success) }
            model.onDestroy()
        }

    @Test
    fun `GIVEN the relinked resend is rejected by the relayer WHEN confirmed THEN the generic alert is shown`() =
        runTest {
            // Arrange
            stubUnlinkedWithdrawal()
            coEvery { polymarketWalletRelinker.relink(userWalletId) } returns true
            coEvery {
                submitPredictionWithdrawalInteractor.resend(
                    userWalletId,
                    userWalletId.stringValue,
                    followsRefusal = true,
                )
            } returns
                PredictionWithdrawalFailure.Rejected(PredictionWithdrawError.RelayerRejected(detail = null)).left()
            val model = createPredictionWithdrawModel()

            // Act
            model.uiState.swapButton.onClick()
            advanceUntilIdle()

            // Assert
            val alert = slot<DialogMessage>()
            verify(exactly = 1) { messageSender.send(capture(alert)) }
            assertThat(alert.captured.message).isEqualTo(resourceReference(R.string.common_unknown_error))
            coVerify(exactly = 1) {
                submitPredictionWithdrawalInteractor.resend(
                    userWalletId,
                    userWalletId.stringValue,
                    followsRefusal = true,
                )
            }
            coVerify(exactly = 0) { submitPredictionWithdrawalInteractor.discardUnsent(any()) }
            verify(exactly = 0) { predictionWithdrawalTracker.track(any()) }
            model.onDestroy()
        }

    @Test
    fun `GIVEN the resent withdrawal gets another conflict WHEN confirmed THEN the generic alert is shown`() =
        runTest {
            // Arrange
            stubUnlinkedWithdrawal()
            coEvery { polymarketWalletRelinker.relink(userWalletId) } returns true
            coEvery {
                submitPredictionWithdrawalInteractor.resend(
                    userWalletId,
                    userWalletId.stringValue,
                    followsRefusal = true,
                )
            } returns
                PredictionWithdrawalFailure.Rejected(PredictionWithdrawError.Conflict(detail = "not deployed")).left()
            val model = createPredictionWithdrawModel()

            // Act
            model.uiState.swapButton.onClick()
            advanceUntilIdle()

            // Assert
            val alert = slot<DialogMessage>()
            verify(exactly = 1) { messageSender.send(capture(alert)) }
            assertThat(alert.captured.message).isEqualTo(resourceReference(R.string.common_unknown_error))
            verify(exactly = 0) { predictionWithdrawalTracker.track(any()) }
            verify(exactly = 0) { router.replaceAll(SwapRoute.Success) }
            model.onDestroy()
        }

    private fun stubPredictionWithdrawal(): PreparedPredictionWithdrawal {
        stubResolvedPredictionPair(destination = polygonUsdcDestination())
        stubTransferState(sendingAmount = BigDecimal("5"))
        stubTransferStateBuilderPassthrough()
        stubStoredPolymarketAddresses()
        val prepared: PreparedPredictionWithdrawal = mockk {
            every { this@mockk.userWalletId } returns this@SwapModelAccountFlowTest.userWalletId
            every { walletId } returns this@SwapModelAccountFlowTest.userWalletId.stringValue
        }
        coEvery { submitPredictionWithdrawalInteractor.prepare(any()) } returns prepared.right()
        return prepared
    }

    private fun unlinked(): Either<PredictionWithdrawalFailure, PredictionWithdrawalReceipt> =
        PredictionWithdrawalFailure.Rejected(PredictionWithdrawError.WalletNotAuthorized).left()

    private fun assertInProgressAlertShown() {
        val alert = slot<DialogMessage>()
        verify(exactly = 1) { messageSender.send(capture(alert)) }
        assertThat(alert.captured.message).isEqualTo(resourceReference(R.string.prediction_withdraw_in_progress_message))
    }

    private fun stubWithdrawalInFlight(
        resent: Either<PredictionWithdrawalFailure, PredictionWithdrawalReceipt> =
            PredictionWithdrawalFailure.NothingToResend.left(),
    ) {
        stubPredictionWithdrawal()
        coEvery { submitPredictionWithdrawalInteractor.prepare(any()) } returns
            PredictionWithdrawalFailure.AlreadyInFlight.left()
        coEvery { submitPredictionWithdrawalInteractor.resendUnacknowledged(userWalletId, userWalletId.stringValue) } returns
            resent
    }

    private fun stubUnlinkedWithdrawal(): PreparedPredictionWithdrawal {
        val prepared = stubPredictionWithdrawal()
        coEvery { submitPredictionWithdrawalInteractor.confirm(prepared) } returns
            PredictionWithdrawalFailure.Rejected(PredictionWithdrawError.WalletNotAuthorized).left()
        coEvery { submitPredictionWithdrawalInteractor.discardUnsent(any()) } returns Unit.right()
        return prepared
    }

    private fun TestScope.createPredictionWithdrawModel(): SwapModel {
        val model = createModel(accountFlow = AccountFlow.PredictionWithdraw, dispatchers = deferredDispatchers())
        advanceUntilIdle()
        model.enterAmount("5")
        advanceUntilIdle()
        return model
    }

    private fun SwapModel.enterAmount(value: String) {
        val sendCard = uiState.sendCardData as SwapCardState.SwapCardData
        requireNotNull(sendCard.amountField).onValueChange(value)
    }

    private fun stubTransferState(sendingAmount: BigDecimal = BigDecimal.ZERO): SwapState.Transfer {
        val transferState: SwapState.Transfer = mockk(relaxed = true) {
            every { this@mockk.sendingAmount } returns sendingAmount
        }
        coEvery {
            swapTransferInteractor.updateTransfer(
                fromSwapCurrencyStatus = any(),
                toSwapCurrencyStatus = any(),
                fromTokenAmount = any(),
                feePaidCurrencyStatus = any(),
                fee = any(),
            )
        } returns transferState
        return transferState
    }

    private fun stubTransferStateBuilderPassthrough() {
        every {
            swapTransferStateBuilder.createTransferState(any(), any(), any(), any(), any(), any(), any())
        } answers {
            arg<SwapStateHolder>(2).copy(
                swapButton = SwapButton(
                    walletInteractionIcon = null,
                    isEnabled = false,
                    mode = SwapButton.Mode.TRANSFER,
                    onClick = arg<UiActions>(0).onTransferClick,
                ),
            )
        }
        every {
            swapTransferStateBuilder.updateTransferButtonEnableState(
                any(), any(), any(), any(), any(), any(), any(), any(), any(), any(),
            )
        } answers { arg<SwapStateHolder>(3) }
        every { swapTransferStateBuilder.updateTransferTitle(any()) } answers { firstArg() }
        every { swapTransferStateBuilder.createTransferInProgressState(any()) } answers { firstArg() }
    }

    private fun preparedWithdrawal(): PreparedPredictionWithdrawal = mockk()

    private fun stubStoredPolymarketAddresses() {
        val addresses: PolymarketAddresses = mockk {
            every { ownerAddress } returns OWNER_ADDRESS
            every { depositWalletAddress } returns DEPOSIT_WALLET_ADDRESS
        }
        coEvery { derivePolymarketAddressesUseCase.stored(userWalletId) } returns addresses
    }

    private fun polygonUsdcDestination(): SwapCurrencyStatus {
        val usdc: CryptoCurrency.Token = mockk(relaxed = true) {
            every { symbol } returns "USDC"
            every { decimals } returns 6
            every { contractAddress } returns USDC_CONTRACT_ADDRESS
            every { network } returns mockk(relaxed = true) {
                every { id } returns mockk(relaxed = true)
                every { name } returns "Polygon"
                every { rawId } returns "polygon-pos"
            }
        }
        val statusValue: CryptoCurrencyStatus.Value = mockk(relaxed = true) {
            every { amount } returns BigDecimal("10")
            every { fiatRate } returns BigDecimal.ONE
            every { networkAddress } returns NetworkAddress.Single(
                defaultAddress = NetworkAddress.Address(
                    type = NetworkAddress.Address.Type.Primary,
                    value = RECIPIENT_ADDRESS,
                ),
            )
        }
        return SwapCurrencyStatus(
            userWallet = accountFlowUserWallet(),
            status = CryptoCurrencyStatus(currency = usdc, value = statusValue),
            account = Account.Personal.createMainAccount(userWalletId),
        )
    }

    private fun polygonCoinDestination(): SwapCurrencyStatus {
        val pol: CryptoCurrency.Coin = mockk(relaxed = true) {
            every { symbol } returns "POL"
            every { decimals } returns 18
            every { network } returns mockk(relaxed = true) {
                every { id } returns mockk(relaxed = true)
                every { name } returns "Polygon"
                every { rawId } returns "polygon-pos"
            }
        }
        val statusValue: CryptoCurrencyStatus.Value = mockk(relaxed = true) {
            every { amount } returns BigDecimal("10")
            every { fiatRate } returns BigDecimal.ONE
            every { networkAddress } returns NetworkAddress.Single(
                defaultAddress = NetworkAddress.Address(
                    type = NetworkAddress.Address.Type.Primary,
                    value = RECIPIENT_ADDRESS,
                ),
            )
        }
        return SwapCurrencyStatus(
            userWallet = accountFlowUserWallet(),
            status = CryptoCurrencyStatus(currency = pol, value = statusValue),
            account = Account.Personal.createMainAccount(userWalletId),
        )
    }

    private fun accountStatusList(accountStatuses: List<AccountStatus>) = AccountStatusList(
        userWalletId = userWalletId,
        accountStatuses = accountStatuses,
        totalAccounts = accountStatuses.size,
        totalArchivedAccounts = 0,
        totalFiatBalance = TotalFiatBalance.Loaded(amount = BigDecimal.ZERO, source = StatusSource.ACTUAL),
        sortType = TokensSortType.NONE,
        groupType = TokensGroupType.NONE,
    )

    private fun personalAccountStatus(
        currencies: List<CryptoCurrencyStatus>,
        userWalletId: UserWalletId = this.userWalletId,
    ): AccountStatus.Personal {
        return AccountStatus.Personal(
            account = Account.Personal.createMainAccount(userWalletId),
            tokenList = TokenList.Ungrouped(
                totalFiatBalance = TotalFiatBalance.Loaded(amount = BigDecimal.ZERO, source = StatusSource.ACTUAL),
                sortedBy = TokensSortType.NONE,
                currencies = currencies,
            ),
            priceChangeLce = Lce.Content(PriceChange(value = BigDecimal.ZERO, source = StatusSource.ACTUAL)),
        )
    }

    private fun stubResolvedPredictionPair(
        destination: SwapCurrencyStatus = buildSwapCurrencyStatus(accountFlowUserWallet()),
        withdrawDestination: PredictionWithdrawDestination = PredictionWithdrawDestination(
            currencyId = destination.currency.id,
            chainId = POLYGON_CHAIN_ID,
            tokenAddress = USDC_CONTRACT_ADDRESS.lowercase(),
        ),
        collateral: SwapCurrencyStatus = buildSwapCurrencyStatus(accountFlowUserWallet())
            .copy(account = Account.Prediction(userWalletId)),
    ): Pair<SwapCurrencyStatus, SwapCurrencyStatus> {
        every { multiAccountStatusListSupplier() } returns
            flowOf(listOf(accountStatusList(listOf(personalAccountStatus(listOf(destination.status))))))
        coEvery { getPredictionWithdrawDestinationsUseCase(any()) } returns
            mapOf(destination.currency.id to withdrawDestination).right()
        coEvery {
            initialCurrenciesResolver.invoke(
                userWalletId = any(),
                initialCryptoCurrency = any(),
                swapCurrencyPosition = any(),
                accountFlow = any(),
                initialToCryptoCurrency = any(),
            )
        } returns (collateral to destination)
        return collateral to destination
    }

    private fun stubUnresolvedDestination(): SwapCurrencyStatus {
        val from = buildSwapCurrencyStatus(accountFlowUserWallet())
        coEvery {
            initialCurrenciesResolver.invoke(
                userWalletId = any(),
                initialCryptoCurrency = any(),
                swapCurrencyPosition = any(),
                accountFlow = any(),
                initialToCryptoCurrency = any(),
            )
        } returns (from to null)
        return from
    }

    private fun TestScope.createTopUpTransferModel(
        accountFlow: AccountFlow?,
        feeType: AnalyticsParam.FeeType = AnalyticsParam.FeeType.Normal,
        toAccount: Account = Account.Prediction(userWalletId),
        fromAccount: Account = mockk<Account.CryptoPortfolio>(relaxed = true),
    ): SwapModel {
        val from = swapCurrencyStatus(account = fromAccount)
        val collateral = swapCurrencyStatus(currency = usdcPolygonToken(), account = toAccount)
        coEvery {
            initialCurrenciesResolver.invoke(
                userWalletId = any(),
                initialCryptoCurrency = any(),
                swapCurrencyPosition = any(),
                accountFlow = any(),
                initialToCryptoCurrency = any(),
            )
        } returns (from to collateral)
        every { swapTransferInteractor.shouldTransferInsteadOfSwap(any(), any()) } returns true
        stubTransferState(sendingAmount = BigDecimal("5"))
        stubTransferStateBuilderPassthrough()
        coEvery {
            swapTransferInteractor.sendTransfer(any(), any(), any(), any(), any())
        } returns TRANSFER_TX_HASH.right()
        every { getExplorerTransactionUrlUseCase(txHash = any(), currency = any()) } returns EXPLORER_URL.right()

        val model = createModel(accountFlow = accountFlow, dispatchers = deferredDispatchers())
        advanceUntilIdle()
        model.feeSelectorRepository.state.value = mockk<FeeSelectorUM.Content>(relaxed = true) {
            every { selectedFeeItem } returns FeeItem.Market(fee = mockk(relaxed = true))
            every { toAnalyticType() } returns feeType
        }
        return model
    }

    private fun TestScope.createWithdrawTransferModel(): SwapModel {
        val payToken = swapCurrencyStatus(account = Account.Payment(userWalletId))
        val portfolioToken = swapCurrencyStatus()
        coEvery {
            initialCurrenciesResolver.invoke(
                userWalletId = any(),
                initialCryptoCurrency = any(),
                swapCurrencyPosition = any(),
                accountFlow = any(),
                initialToCryptoCurrency = any(),
            )
        } returns (payToken to portfolioToken)
        every { swapTransferInteractor.shouldTransferInsteadOfSwap(any(), any()) } returns true
        stubTransferState(sendingAmount = BigDecimal("5"))
        stubTransferStateBuilderPassthrough()
        coEvery {
            swapTransferInteractor.withdrawTangemPay(any(), any(), any(), any())
        } returns WithdrawalResult.Success.right()

        val model = createModel(accountFlow = AccountFlow.Withdraw, dispatchers = deferredDispatchers())
        advanceUntilIdle()
        return model
    }

    @Test
    fun `GIVEN a payment account withdrawal WHEN the transfer succeeds THEN the pair is recorded`() = runTest {
        // Arrange
        val model = createWithdrawTransferModel()

        // Act
        model.uiState.swapButton.onClick()
        advanceUntilIdle()

        // Assert — the arguments are read outside the verification block because MockK runs that block in
        // recording mode, where a mock's property yields a fresh signature value instead of the stubbed one.
        val from = requireNotNull(model.dataState.fromSwapCurrencyStatus)
        val to = requireNotNull(model.dataState.toSwapCurrencyStatus)
        val fromUserWalletId = from.userWalletId
        val fromAccount = from.account
        val fromCurrency = from.currency
        val toUserWalletId = to.userWalletId
        val toAccount = to.account
        val toCurrency = to.currency
        coVerify(exactly = 1) {
            recordTokenTransferFromSwapUseCase(
                fromUserWalletId = fromUserWalletId,
                fromAccount = fromAccount,
                fromCurrency = fromCurrency,
                toUserWalletId = toUserWalletId,
                toAccount = toAccount,
                toCurrency = toCurrency,
            )
        }
        model.onDestroy()
    }

    private fun TestScope.createTopUpToPaymentTransferModel(): SwapModel {
        val portfolioToken = swapCurrencyStatus()
        val payToken = swapCurrencyStatus(account = Account.Payment(userWalletId))
        coEvery {
            initialCurrenciesResolver.invoke(
                userWalletId = any(),
                initialCryptoCurrency = any(),
                swapCurrencyPosition = any(),
                accountFlow = any(),
                initialToCryptoCurrency = any(),
            )
        } returns (portfolioToken to payToken)
        every { swapTransferInteractor.shouldTransferInsteadOfSwap(any(), any()) } returns true
        stubTransferState(sendingAmount = BigDecimal("5"))
        stubTransferStateBuilderPassthrough()
        coEvery {
            swapTransferInteractor.sendTransfer(any(), any(), any(), any(), any())
        } returns TRANSFER_TX_HASH.right()
        every { getExplorerTransactionUrlUseCase(txHash = any(), currency = any()) } returns EXPLORER_URL.right()

        val model = createModel(accountFlow = AccountFlow.TopUp, dispatchers = deferredDispatchers())
        advanceUntilIdle()
        // Without a selected fee onTransferClick falls through to the "Illegal state" branch instead of
        // reaching sendTransfer; the withdrawal helper needs none, its branch is checked earlier.
        model.feeSelectorRepository.state.value = mockk<FeeSelectorUM.Content>(relaxed = true) {
            every { selectedFeeItem } returns FeeItem.Market(fee = mockk(relaxed = true))
        }
        return model
    }

    @Test
    fun `GIVEN a payment account top up WHEN the transfer succeeds THEN the pair is recorded`() = runTest {
        // Arrange
        val model = createTopUpToPaymentTransferModel()

        // Act
        model.uiState.swapButton.onClick()
        advanceUntilIdle()

        // Assert
        val from = requireNotNull(model.dataState.fromSwapCurrencyStatus)
        val to = requireNotNull(model.dataState.toSwapCurrencyStatus)
        val fromUserWalletId = from.userWalletId
        val fromAccount = from.account
        val fromCurrency = from.currency
        val toUserWalletId = to.userWalletId
        val toAccount = to.account
        val toCurrency = to.currency
        coVerify(exactly = 1) {
            recordTokenTransferFromSwapUseCase(
                fromUserWalletId = fromUserWalletId,
                fromAccount = fromAccount,
                fromCurrency = fromCurrency,
                toUserWalletId = toUserWalletId,
                toAccount = toAccount,
                toCurrency = toCurrency,
            )
        }
        model.onDestroy()
    }

    private fun TestScope.createTopUpSwapModel(
        accountFlow: AccountFlow?,
        toAccount: Account = Account.Prediction(userWalletId),
    ): SwapModel {
        stubResolvedAccountPair(toAccount)
        val provider = swapProvider(id = "changelly", type = ExchangeProviderType.CEX)
        every { swapTransferInteractor.shouldTransferInsteadOfSwap(any(), any()) } returns false
        coEvery { swapInteractor.getUnfulfilledReceiveRequirement(any()) } returns null
        coEvery {
            swapInteractor.onSwap(any(), any(), any(), any(), any(), any(), any(), any(), any(), any())
        } returns SwapTransactionState.TxSent(txHash = TRANSFER_TX_HASH, timestamp = 0L)
        every { getExplorerTransactionUrlUseCase(txHash = any(), currency = any()) } returns EXPLORER_URL.right()

        val model = createModel(accountFlow = accountFlow, dispatchers = deferredDispatchers())
        advanceUntilIdle()
        model.dataState = model.dataState.copy(
            amount = "5",
            selectedProvider = provider,
            lastLoadedSwapStates = mapOf(provider to quotesLoadedState(provider)),
        )
        model.uiState = model.uiState.copy(providerState = providerContentState(provider))
        model.feeSelectorRepository.state.value = mockk<FeeSelectorUM.Content>(relaxed = true) {
            every { selectedFeeItem } returns FeeItem.Market(fee = mockk(relaxed = true))
        }
        return model
    }

    private fun providerContentState(provider: SwapProvider) = ProviderState.Content(
        id = provider.providerId,
        name = provider.name,
        type = provider.type.providerName,
        iconUrl = "",
        subtitle = stringReference(""),
        selectionType = ProviderState.SelectionType.CLICK,
        additionalBadge = ProviderState.AdditionalBadge.Empty,
        namePrefix = ProviderState.PrefixType.NONE,
        onProviderClick = {},
    )

    class AccountTopUp(
        val accountFlow: AccountFlow,
        val nameId: Int,
        val icon: AccountIconUM,
        val collectiblesReads: Int,
        val moneyReads: Int,
        val createAccount: (UserWalletId) -> Account,
    ) {
        override fun toString(): String = accountFlow.toString()
    }

    private fun moneyAccountValue(token: CryptoCurrency.Token, amount: BigDecimal) =
        MoneyAccountStatusValue.Account.Active(
            source = StatusSource.ACTUAL,
            cryptoCurrency = token,
            balance = MoneyAccountStatusValue.Balance(
                cryptoAmount = amount,
                depositAddress = "0xdeposit",
                currencyCode = "USD",
                fiatRate = BigDecimal.ONE,
            ),
            customerId = "customer",
            productInstanceId = "instance",
            error = null,
            isKycAdditionalInfoRequired = false,
        )

    private fun stubResolvedAccountPair(
        toAccount: Account = Account.Prediction(userWalletId),
        fromAccount: Account = Account.Personal.createMainAccount(userWalletId),
    ): Pair<SwapCurrencyStatus, SwapCurrencyStatus> {
        val wallet = accountFlowUserWallet()
        val from = buildSwapCurrencyStatus(wallet).copy(account = fromAccount)
        val to = buildSwapCurrencyStatus(wallet).copy(account = toAccount)
        coEvery {
            initialCurrenciesResolver.invoke(
                userWalletId = any(),
                initialCryptoCurrency = any(),
                swapCurrencyPosition = any(),
                accountFlow = any(),
                initialToCryptoCurrency = any(),
            )
        } returns (from to to)
        return from to to
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    /**
     * A real (non-relaxed-mock-for-`value`) [SwapCurrencyStatus] source wallet, built via the shared
     * [buildSwapCurrencyStatus] helper so the resulting card actually reaches [SwapCardState.SwapCardData]
     * (a fully relaxed [CryptoCurrencyStatus] mock's sealed `value` fails the state builder's `when`).
     */
    private fun accountFlowUserWallet(): UserWallet.Cold = mockk(relaxed = true) {
        every { walletId } returns userWalletId
    }

    // Multi-token payment account: the account owns one currency per issued network once the multichain
    // data is available, and collapses back to a single one when it is not.

    @Test
    fun `GIVEN withdraw and a multi token account WHEN from filter applied THEN every account currency passes`() =
        runTest {
            // Arrange
            val polygonCurrency = accountCurrencyStatus(polygonCurrencyId, polygonNetworkId)
            val tronCurrency = accountCurrencyStatus(tronCurrencyId, tronNetworkId)
            val model = createModel(accountFlow = AccountFlow.Withdraw)
            advanceUntilIdle()
            val paymentAccountStatus = MockAccounts.createPaymentAccountStatus(userWalletId = userWalletId)

            // Act
            val predicate = model.chooseFromTokenBridge.tokenFilter.value

            // Assert — the withdrawal endpoints take the source network, so every issued network can be drawn from.
            assertThat(predicate(paymentAccountStatus, polygonCurrency)).isTrue()
            assertThat(predicate(paymentAccountStatus, tronCurrency)).isTrue()
            model.onDestroy()
        }

    @Test
    fun `GIVEN top up and source matches an account currency WHEN model constructed THEN that currency becomes TO`() =
        runTest {
            // Arrange
            val tronAccountCurrency = accountCurrencyStatus(tronCurrencyId, tronNetworkId)
            val model = createTopUpModelWithAccountCurrencies(
                sourceStatus = accountCurrencyStatus(tronCurrencyId, tronNetworkId),
                accountCurrencies = listOf(
                    accountCurrencyStatus(polygonCurrencyId, polygonNetworkId),
                    tronAccountCurrency,
                ),
            )
            advanceUntilIdle()

            // Assert — same currency on both sides, so the operation becomes a plain transfer.
            assertThat(model.dataState.toSwapCurrencyStatus?.status).isSameInstanceAs(tronAccountCurrency)
            model.onDestroy()
        }

    @Test
    fun `GIVEN top up and source shares a network with an account currency WHEN model constructed THEN TO stays in that network`() =
        runTest {
            // Arrange — the wallet's USDT on Tron is not held by the account, but the account has Tron.
            val tronAccountCurrency = accountCurrencyStatus(tronCurrencyId, tronNetworkId)
            val model = createTopUpModelWithAccountCurrencies(
                sourceStatus = accountCurrencyStatus(mockk(relaxed = true), tronNetworkId),
                accountCurrencies = listOf(
                    accountCurrencyStatus(polygonCurrencyId, polygonNetworkId),
                    tronAccountCurrency,
                ),
            )
            advanceUntilIdle()

            // Assert — the swap stays inside the source's network instead of crossing to the default one.
            assertThat(model.dataState.toSwapCurrencyStatus?.status).isSameInstanceAs(tronAccountCurrency)
            model.onDestroy()
        }

    @Test
    fun `GIVEN top up and source network is not held by the account WHEN model constructed THEN TO keeps the default currency`() =
        runTest {
            // Arrange
            val defaultCurrency = accountCurrencyStatus(polygonCurrencyId, polygonNetworkId)
            val model = createTopUpModelWithAccountCurrencies(
                sourceStatus = accountCurrencyStatus(mockk(relaxed = true), mockk(relaxed = true)),
                accountCurrencies = listOf(defaultCurrency, accountCurrencyStatus(tronCurrencyId, tronNetworkId)),
                anchoredToStatus = defaultCurrency,
            )
            advanceUntilIdle()

            // Assert
            assertThat(model.dataState.toSwapCurrencyStatus?.status).isSameInstanceAs(defaultCurrency)
            model.onDestroy()
        }

    @Test
    fun `GIVEN top up and a single currency account WHEN model constructed THEN TO is left untouched`() = runTest {
        // Arrange — without multichain data the account owns one currency and nothing may re-anchor TO.
        val defaultCurrency = accountCurrencyStatus(polygonCurrencyId, polygonNetworkId)
        val model = createTopUpModelWithAccountCurrencies(
            sourceStatus = accountCurrencyStatus(tronCurrencyId, tronNetworkId),
            accountCurrencies = listOf(defaultCurrency),
            anchoredToStatus = defaultCurrency,
        )
        advanceUntilIdle()

        // Assert
        assertThat(model.dataState.toSwapCurrencyStatus?.status).isSameInstanceAs(defaultCurrency)
        model.onDestroy()
    }

    @Test
    fun `GIVEN a prediction top-up from a deposit token WHEN model constructed THEN TO is that token on its own chain`() =
        runTest {
            // Arrange
            val arbitrumDeposit = tokenStatus(Blockchain.Arbitrum, ARBITRUM_USDC)
            val depositStatuses = listOf(tokenStatus(Blockchain.Polygon, USDC_CONTRACT_ADDRESS), arbitrumDeposit)

            // Act
            val model = createPredictionTopUpModel(
                source = tokenStatus(Blockchain.Arbitrum, ARBITRUM_USDC_CHECKSUM),
                depositStatuses = depositStatuses,
            )
            advanceUntilIdle()

            // Assert
            assertThat(model.dataState.toSwapCurrencyStatus?.status).isSameInstanceAs(arbitrumDeposit)
            assertThat(model.dataState.toSwapCurrencyStatus?.account).isEqualTo(Account.Prediction(userWalletId))
            model.onDestroy()
        }

    @Test
    fun `GIVEN a prediction top-up from a coin on a deposit chain WHEN model constructed THEN TO stays on that chain`() =
        runTest {
            // Arrange
            val arbitrumDeposit = tokenStatus(Blockchain.Arbitrum, ARBITRUM_USDC)
            val depositStatuses = listOf(tokenStatus(Blockchain.Polygon, USDC_CONTRACT_ADDRESS), arbitrumDeposit)

            // Act
            val model = createPredictionTopUpModel(source = coinStatus(Blockchain.Arbitrum), depositStatuses)
            advanceUntilIdle()

            // Assert
            assertThat(model.dataState.toSwapCurrencyStatus?.status).isSameInstanceAs(arbitrumDeposit)
            model.onDestroy()
        }

    @Test
    fun `GIVEN a prediction top-up from a chain without a deposit token WHEN model constructed THEN TO is the default`() =
        runTest {
            // Arrange
            val polygonDeposit = tokenStatus(Blockchain.Polygon, USDC_CONTRACT_ADDRESS)
            val arbitrumDeposit = tokenStatus(Blockchain.Arbitrum, ARBITRUM_USDC)

            // Act
            val model = createPredictionTopUpModel(
                source = coinStatus(Blockchain.Bitcoin),
                depositStatuses = listOf(polygonDeposit, arbitrumDeposit),
                initialTo = arbitrumDeposit,
            )
            advanceUntilIdle()

            // Assert
            assertThat(model.dataState.toSwapCurrencyStatus?.status).isSameInstanceAs(polygonDeposit)
            model.onDestroy()
        }

    @Test
    fun `GIVEN a prediction top-up WHEN a source on another deposit chain is picked THEN TO and the minimum follow it`() =
        runTest {
            // Arrange
            val polygonDeposit = tokenStatus(Blockchain.Polygon, USDC_CONTRACT_ADDRESS)
            val arbitrumDeposit = tokenStatus(Blockchain.Arbitrum, ARBITRUM_USDC)
            val arbitrumCurrency = arbitrumDeposit.currency
            val model = createPredictionTopUpModel(
                source = tokenStatus(Blockchain.Polygon, USDC_CONTRACT_ADDRESS),
                depositStatuses = listOf(polygonDeposit, arbitrumDeposit),
            )
            advanceUntilIdle()

            // Act
            model.chooseFromTokenBridge.onCurrencyChosen.trySend(
                personalChooseTokenResult(tokenStatus(Blockchain.Arbitrum, ARBITRUM_USDC_CHECKSUM)),
            )
            advanceUntilIdle()

            // Assert
            assertThat(model.dataState.toSwapCurrencyStatus?.status).isSameInstanceAs(arbitrumDeposit)
            coVerify { getPredictionTopUpMinimumUseCase(userWalletId, arbitrumCurrency) }
            model.onDestroy()
        }

    @Test
    fun `GIVEN no deposit statuses WHEN a prediction top-up model is constructed THEN TO stays the anchored one`() =
        runTest {
            // Arrange
            val polygonDeposit = tokenStatus(Blockchain.Polygon, USDC_CONTRACT_ADDRESS)

            // Act
            val model = createPredictionTopUpModel(
                source = tokenStatus(Blockchain.Arbitrum, ARBITRUM_USDC),
                depositStatuses = emptyList(),
                initialTo = polygonDeposit,
            )
            advanceUntilIdle()

            // Assert
            assertThat(model.dataState.toSwapCurrencyStatus?.status).isSameInstanceAs(polygonDeposit)
            model.onDestroy()
        }

    @Test
    fun `GIVEN a prediction top-up from Solana USDC WHEN model constructed THEN TO is the Solana deposit`() = runTest {
        // Arrange
        val solanaDeposit = tokenStatus(Blockchain.Solana, SOLANA_USDC_MINT)
        val depositStatuses = listOf(tokenStatus(Blockchain.Polygon, USDC_CONTRACT_ADDRESS), solanaDeposit)

        // Act
        val model = createPredictionTopUpModel(source = tokenStatus(Blockchain.Solana, SOLANA_USDC_MINT), depositStatuses)
        advanceUntilIdle()

        // Assert
        assertThat(model.dataState.toSwapCurrencyStatus?.status).isSameInstanceAs(solanaDeposit)
        model.onDestroy()
    }

    @Test
    fun `GIVEN a prediction top-up WHEN a source on another deposit chain is picked THEN the transfer gets that chain's minimum`() =
        runTest {
            // Arrange
            val polygonDeposit = tokenStatus(Blockchain.Polygon, USDC_CONTRACT_ADDRESS)
            val arbitrumDeposit = tokenStatus(Blockchain.Arbitrum, ARBITRUM_USDC)
            val polygonCurrency = polygonDeposit.currency
            val arbitrumCurrency = arbitrumDeposit.currency
            coEvery { getPredictionTopUpMinimumUseCase(userWalletId, polygonCurrency) } returns BigDecimal("2")
            coEvery { getPredictionTopUpMinimumUseCase(userWalletId, arbitrumCurrency) } returns BigDecimal("7")
            coEvery { getCurrencyUSDQuoteUseCase(any()) } returns BigDecimal.ONE
            every { swapTransferInteractor.shouldTransferInsteadOfSwap(any(), any()) } returns true
            stubTransferState()
            stubTransferStateBuilderPassthrough()
            val model = createPredictionTopUpModel(
                source = tokenStatus(Blockchain.Polygon, USDC_CONTRACT_ADDRESS),
                depositStatuses = listOf(polygonDeposit, arbitrumDeposit),
            )
            advanceUntilIdle()

            // Act
            model.chooseFromTokenBridge.onCurrencyChosen.trySend(
                personalChooseTokenResult(tokenStatus(Blockchain.Arbitrum, ARBITRUM_USDC_CHECKSUM)),
            )
            advanceUntilIdle()

            // Assert
            assertThat(capturedTopUpLimits().last()?.minimum).isEqualTo(BigDecimal("7"))
            model.onDestroy()
        }

    @Test
    fun `GIVEN a prediction top-up WHEN a source keeping the same deposit is picked THEN the minimum is not read again`() =
        runTest {
            // Arrange
            val polygonDeposit = tokenStatus(Blockchain.Polygon, USDC_CONTRACT_ADDRESS)
            val polygonCurrency = polygonDeposit.currency
            val model = createPredictionTopUpModel(
                source = tokenStatus(Blockchain.Polygon, USDC_CONTRACT_ADDRESS),
                depositStatuses = listOf(polygonDeposit, tokenStatus(Blockchain.Arbitrum, ARBITRUM_USDC)),
            )
            advanceUntilIdle()

            // Act
            model.chooseFromTokenBridge.onCurrencyChosen.trySend(
                personalChooseTokenResult(coinStatus(Blockchain.Polygon)),
            )
            advanceUntilIdle()

            // Assert
            assertThat(model.dataState.toSwapCurrencyStatus?.status).isSameInstanceAs(polygonDeposit)
            coVerify(exactly = 1) { getPredictionTopUpMinimumUseCase(userWalletId, polygonCurrency) }
            model.onDestroy()
        }

    @Test
    fun `GIVEN a prediction top-up switched to another deposit chain WHEN the account balance updates THEN TO keeps that chain`() =
        runTest {
            // Arrange
            val polygonDeposit = tokenStatus(Blockchain.Polygon, USDC_CONTRACT_ADDRESS)
            val arbitrumDeposit = tokenStatus(Blockchain.Arbitrum, ARBITRUM_USDC)
            val polygonCurrency = polygonDeposit.currency
            val arbitrumCurrency = arbitrumDeposit.currency
            val updatedArbitrum = tokenStatus(Blockchain.Arbitrum, ARBITRUM_USDC)
            every { updatedArbitrum.currency } returns arbitrumCurrency
            every { updatedArbitrum.value.amount } returns BigDecimal("12")
            val predictionValue = mockk<PredictionAccountStatusValue.Active>(relaxed = true) {
                every { depositStatus(arbitrumCurrency, any()) } returns updatedArbitrum
                every { depositStatus(polygonCurrency, any()) } returns polygonDeposit
            }
            every { singleAccountStatusSupplier(any()) } returns flowOf(
                AccountStatus.Prediction(account = Account.Prediction(userWalletId), value = predictionValue),
            )
            val model = createPredictionTopUpModel(
                source = tokenStatus(Blockchain.Polygon, USDC_CONTRACT_ADDRESS),
                depositStatuses = listOf(polygonDeposit, arbitrumDeposit),
            )
            advanceUntilIdle()

            // Act
            model.chooseFromTokenBridge.onCurrencyChosen.trySend(
                personalChooseTokenResult(tokenStatus(Blockchain.Arbitrum, ARBITRUM_USDC_CHECKSUM)),
            )
            advanceUntilIdle()

            // Assert
            assertThat(model.dataState.toSwapCurrencyStatus?.status).isSameInstanceAs(updatedArbitrum)
            model.onDestroy()
        }

    private fun personalChooseTokenResult(status: CryptoCurrencyStatus): ChooseTokenResult = ChooseTokenResult(
        currency = status,
        account = mockk<AccountStatus.Personal>(relaxed = true) {
            every { account } returns Account.Personal.createMainAccount(userWalletId)
        },
        wallet = accountFlowUserWallet(),
    )

    private suspend fun createPredictionTopUpModel(
        source: CryptoCurrencyStatus,
        depositStatuses: List<CryptoCurrencyStatus>,
        initialTo: CryptoCurrencyStatus = depositStatuses.first(),
    ): SwapModel {
        val wallet = accountFlowUserWallet()
        val from = SwapCurrencyStatus(
            userWallet = wallet,
            status = source,
            account = Account.Personal.createMainAccount(userWalletId),
        )
        val to = SwapCurrencyStatus(
            userWallet = wallet,
            status = initialTo,
            account = Account.Prediction(userWalletId),
        )
        coEvery {
            initialCurrenciesResolver.invoke(
                userWalletId = any(),
                initialCryptoCurrency = any(),
                swapCurrencyPosition = any(),
                accountFlow = any(),
                initialToCryptoCurrency = any(),
            )
        } returns (from to to)
        coEvery { getPredictionDepositCurrencyStatusesUseCase(userWalletId) } returns depositStatuses

        return createModel(accountFlow = AccountFlow.PredictionTopUp)
    }

    private fun tokenStatus(blockchain: Blockchain, contractAddress: String): CryptoCurrencyStatus =
        mockk(relaxed = true) {
            every { currency } returns mockk<CryptoCurrency.Token>(relaxed = true) {
                every { network.rawId } returns blockchain.toNetworkId()
                every { this@mockk.contractAddress } returns contractAddress
            }
        }

    private fun coinStatus(blockchain: Blockchain): CryptoCurrencyStatus = mockk(relaxed = true) {
        every { currency } returns mockk<CryptoCurrency.Coin>(relaxed = true) {
            every { network.rawId } returns blockchain.toNetworkId()
        }
    }

    private val polygonCurrencyId: CryptoCurrency.ID = mockk(relaxed = true)
    private val polygonNetworkId: Network.ID = mockk(relaxed = true)
    private val tronCurrencyId: CryptoCurrency.ID = mockk(relaxed = true)
    private val tronNetworkId: Network.ID = mockk(relaxed = true)

    private fun accountCurrencyStatus(
        currencyId: CryptoCurrency.ID,
        networkId: Network.ID,
    ): CryptoCurrencyStatus = mockk(relaxed = true) {
        every { currency } returns mockk(relaxed = true) {
            every { id } returns currencyId
            every { network } returns mockk(relaxed = true) { every { id } returns networkId }
        }
    }

    private suspend fun createTopUpModelWithAccountCurrencies(
        sourceStatus: CryptoCurrencyStatus,
        accountCurrencies: List<CryptoCurrencyStatus>,
        anchoredToStatus: CryptoCurrencyStatus = accountCurrencies.first(),
    ): SwapModel {
        val wallet = accountFlowUserWallet()
        val paymentAccount = MockAccounts.createPaymentAccountStatus(userWalletId = userWalletId).account
        val from = SwapCurrencyStatus(
            userWallet = wallet,
            status = sourceStatus,
            account = Account.Personal.createMainAccount(userWalletId),
        )
        val to = SwapCurrencyStatus(userWallet = wallet, status = anchoredToStatus, account = paymentAccount)
        coEvery {
            initialCurrenciesResolver.invoke(
                userWalletId = any(),
                initialCryptoCurrency = any(),
                swapCurrencyPosition = any(),
                accountFlow = any(),
                initialToCryptoCurrency = any(),
            )
        } returns (from to to)
        coEvery { accountUnderlyingCurrencies.get(userWalletId) } returns accountCurrencies

        return createModel(accountFlow = AccountFlow.TopUp)
    }

    /**
     * [SwapModel.filterTangemPayProviders] is a private member extension function on
     * `List<SwapPairLeast>`; it is exercised via reflection here (same technique used in
     * [SwapModelCombineFeesTest] for other pure private functions) rather than through the full
     * `initSwapPairs` pipeline, which requires a large amount of unrelated async wiring.
     */
    @Suppress("UNCHECKED_CAST")
    private fun invokeFilterTangemPayProviders(
        model: SwapModel,
        pairs: List<SwapPairLeast>,
        fromSwapCurrencyStatus: com.tangem.domain.swap.models.SwapCurrencyStatus,
        toSwapCurrencyStatus: com.tangem.domain.swap.models.SwapCurrencyStatus,
    ): List<SwapPairLeast> {
        val method = SwapModel::class.java.declaredMethods.first { it.name == "filterTangemPayProviders" }
            .apply { isAccessible = true }
        return method.invoke(model, pairs, fromSwapCurrencyStatus, toSwapCurrencyStatus) as List<SwapPairLeast>
    }

    class ProviderFilter(
        val accountFlow: AccountFlow,
        val source: String,
        val createSourceAccount: (UserWalletId) -> Account,
        val expectedTypes: List<ExchangeProviderType>,
        val isPairSourceMatched: Boolean = true,
    ) {
        override fun toString(): String = "$accountFlow from $source"
    }

    private companion object {
        @JvmStatic
        fun provideTransferFeeTypes() = listOf(
            AnalyticsParam.FeeType.Normal,
            AnalyticsParam.FeeType.Custom,
            AnalyticsParam.FeeType.Fixed,
        )

        @JvmStatic
        fun provideWithdrawFlows() = listOf(AccountFlow.Withdraw, AccountFlow.MoneyWithdraw)

        @JvmStatic
        fun provideProviderFilters() = listOf(
            ProviderFilter(
                accountFlow = AccountFlow.Withdraw,
                source = "portfolio",
                createSourceAccount = { userWalletId -> Account.Personal.createMainAccount(userWalletId) },
                expectedTypes = listOf(ExchangeProviderType.CEX),
            ),
            ProviderFilter(
                accountFlow = AccountFlow.TopUp,
                source = "portfolio",
                createSourceAccount = { userWalletId -> Account.Personal.createMainAccount(userWalletId) },
                expectedTypes = listOf(ExchangeProviderType.CEX, ExchangeProviderType.DEX),
            ),
            ProviderFilter(
                accountFlow = AccountFlow.MoneyTopUp,
                source = "portfolio",
                createSourceAccount = { userWalletId -> Account.Personal.createMainAccount(userWalletId) },
                expectedTypes = listOf(ExchangeProviderType.CEX, ExchangeProviderType.DEX),
            ),
            ProviderFilter(
                accountFlow = AccountFlow.MoneyWithdraw,
                source = "money account",
                createSourceAccount = { userWalletId -> Account.Money(userWalletId) },
                expectedTypes = listOf(ExchangeProviderType.CEX),
            ),
            ProviderFilter(
                accountFlow = AccountFlow.MoneyWithdraw,
                source = "money account the pair does not match",
                createSourceAccount = { userWalletId -> Account.Money(userWalletId) },
                expectedTypes = listOf(ExchangeProviderType.CEX),
                isPairSourceMatched = false,
            ),
        )

        @JvmStatic
        fun provideAccountTopUps() = listOf(
            AccountTopUp(
                accountFlow = AccountFlow.PredictionTopUp,
                nameId = R.string.prediction_account_title,
                icon = AccountIconUM.Prediction,
                collectiblesReads = 0,
                moneyReads = 0,
                createAccount = { userWalletId -> Account.Prediction(userWalletId) },
            ),
            AccountTopUp(
                accountFlow = AccountFlow.CollectiblesTopUp,
                nameId = R.string.collectibles_main_title,
                icon = AccountIconUM.Collectibles,
                collectiblesReads = 1,
                moneyReads = 0,
                createAccount = { userWalletId -> Account.Collectibles(userWalletId) },
            ),
            AccountTopUp(
                accountFlow = AccountFlow.MoneyTopUp,
                nameId = R.string.money_account_main_name,
                icon = AccountIconUM.Money,
                collectiblesReads = 0,
                moneyReads = 1,
                createAccount = { userWalletId -> Account.Money(userWalletId) },
            ),
        )

        const val ACCOUNT_REFRESH_DELAY_MILLIS = 11_000L

        const val OWNER_ADDRESS = "0xOwner"
        const val DEPOSIT_WALLET_ADDRESS = "0xDepositWallet"
        const val USDC_CONTRACT_ADDRESS = "0x3c499c542cEF5E3811e1192ce70d8cC03d5c3359"
        const val ARBITRUM_USDC = "0xaf88d065e77c8cc2239327c5edb3a432268e5831"
        const val ARBITRUM_USDC_CHECKSUM = "0xaf88d065e77c8cC2239327C5EDb3A432268e5831"
        const val SOLANA_USDC_MINT = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v"
        const val POLYGON_CHAIN_ID = "137"
        const val NATIVE_ASSET_ADDRESS = "0xEeeeeEeeeEeEeeEeEeEeeEEEeeeeEeeeeeeeEEeE"
        const val RECIPIENT_ADDRESS = "0xRecipientOnPolygon"
        const val TRANSFER_TX_HASH = "0xTransferHash"
        const val EXPLORER_URL = "https://polygonscan.com/tx/0xTransferHash"
    }
}