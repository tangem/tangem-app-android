package com.tangem.features.yield.supply.impl.subcomponents.startearning.model

import arrow.core.left
import arrow.core.none
import arrow.core.right
import arrow.core.some
import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Amount
import com.tangem.blockchain.common.Token
import com.tangem.blockchain.common.TransactionData
import com.tangem.blockchain.common.transaction.Fee
import com.tangem.blockchain.common.transaction.TransactionFee
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.analytics.models.Basic
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.format.bigdecimal.fiat
import com.tangem.core.ui.format.bigdecimal.format
import com.tangem.domain.appcurrency.model.AppCurrency
import com.tangem.domain.account.models.AccountStatusList
import com.tangem.domain.account.status.utils.CryptoCurrencyStatusOperations
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.network.Network
import com.tangem.domain.tokens.repository.CurrencyChecksRepository
import com.tangem.domain.transaction.GaslessTransactionRepository
import com.tangem.domain.transaction.error.GetFeeError
import com.tangem.domain.transaction.models.AvailableFeeTokens
import com.tangem.domain.transaction.models.GaslessFeePlan
import com.tangem.domain.transaction.models.GaslessProtocolData
import com.tangem.domain.transaction.models.TransactionFeeExtended
import com.tangem.domain.transaction.models.YieldModuleSameTokenRule
import com.tangem.domain.transaction.usecase.gasless.GetAvailableFeeTokensUseCase
import com.tangem.domain.yield.supply.YieldSupplyTransactionRepository
import com.tangem.domain.yield.supply.models.YieldSupplyPendingStatus
import com.tangem.domain.yield.supply.usecase.YieldSupplyApplyEnterAmountUseCase
import com.tangem.features.send.api.analytics.CommonSendAnalyticEvents
import com.tangem.features.yield.supply.api.YieldSupplyFeatureEntry.AccountKind
import com.tangem.features.yield.supply.impl.common.entity.YieldSupplyFeeUM
import com.tangem.features.yield.supply.impl.subcomponents.notifications.entity.YieldSupplyNotificationData
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import org.junit.jupiter.params.provider.ValueSource
import java.math.BigDecimal
import java.math.BigInteger
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
internal class YieldSupplyStartEarningModelSmartGasTest : YieldSupplyStartEarningModelTestBase() {

    private val usdc: CryptoCurrency.Token = token().copy(
        id = CryptoCurrency.ID(
            prefix = CryptoCurrency.ID.Prefix.TOKEN_PREFIX,
            body = CryptoCurrency.ID.Body.NetworkId("ethereum"),
            suffix = CryptoCurrency.ID.Suffix.RawID("usd-coin"),
        ),
        name = "USD Coin",
        symbol = "USDC",
        contractAddress = "0xUSDC",
    )
    private val usdcStatus: CryptoCurrencyStatus = statusOf(usdc)
    private val nativeFeeStatus: CryptoCurrencyStatus = statusOf(coin)
    private val estimatedCalls = listOf(uncompiledTx(), uncompiledTx())
    private val rewrittenCalls = listOf(uncompiledTx(), uncompiledTx(fee = ethFee(BigDecimal("0.002"))))

    @BeforeEach
    fun setUp() {
        coEvery { getFeePaidCryptoCurrencyStatusSyncUseCase(any(), any()) } returns nativeFeeStatus.right()
        coEvery { estimateEnterFeeUseCase(any(), any(), any()) } returns estimatedCalls.right()
        coEvery {
            applyEnterAmountUseCase(
                userWalletId = any(),
                cryptoCurrencyStatus = any(),
                calls = any(),
                feeAmount = any(),
            )
        } returns rewrittenCalls.right()
        coEvery { createAndSendEvmGaslessTransactionUseCase(any(), any<List<TransactionData>>(), any()) } returns
            GASLESS_HASH.right()
        stubFeeTokenLookup(usdc.id, usdcStatus)
    }

    @Test
    fun `GIVEN native fee estimate WHEN fee loaded THEN batch estimated with enter rule and estimated calls`() = runTest {
        // Arrange
        stubBatchEstimate(nativeFee().right())

        // Act
        createModel()
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 1) {
            estimateFeeForGaslessBatchUseCase(
                userWallet = userWallet,
                operationTokenStatus = cryptoCurrencyStatus,
                calls = estimatedCalls,
                sameTokenRule = YieldModuleSameTokenRule.Enter,
            )
        }
    }

    @Test
    fun `GIVEN same-token Smart Gas fee WHEN fee loaded THEN enter amount applied and fee shown in token`() = runTest {
        // Arrange
        stubBatchEstimate(gaslessFee(token.id).right())

        // Act
        val model = createModel()
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 1) {
            applyEnterAmountUseCase(
                userWalletId = userWalletId,
                cryptoCurrencyStatus = cryptoCurrencyStatus,
                calls = estimatedCalls,
                feeAmount = TOKEN_FEE,
            )
        }
        val feeUM = model.uiState.value.yieldSupplyFeeUM as YieldSupplyFeeUM.Content
        assertThat(feeUM.transactionDataList).containsExactlyElementsIn(rewrittenCalls).inOrder()
        assertThat(feeUM.gaslessFee).isEqualTo(gaslessFee(token.id))
        assertThat(model.feeCryptoCurrencyStatusFlow.value).isEqualTo(cryptoCurrencyStatus)
        coVerify {
            notificationsUpdateTrigger.triggerUpdate(
                YieldSupplyNotificationData(feeValue = TOKEN_FEE, feeError = null),
            )
        }
    }

    @Test
    fun `GIVEN same-token Smart Gas fee WHEN onClick THEN sends gasless batch and saves one enter hash`() = runTest {
        // Arrange
        stubBatchEstimate(gaslessFee(token.id).right())
        val model = createModel()
        advanceUntilIdle()

        // Act
        model.onClick()
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 1) {
            createAndSendEvmGaslessTransactionUseCase(userWallet, rewrittenCalls, gaslessFee(token.id))
        }
        coVerify(exactly = 0) {
            sendTransactionUseCase(txsData = any(), userWallet = any(), network = any(), sendMode = any())
        }
        coVerify {
            yieldSupplyRepository.saveTokenProtocolPendingStatus(
                userWalletId = userWalletId,
                cryptoCurrency = token,
                yieldSupplyPendingStatus = match<YieldSupplyPendingStatus.Enter> {
                    it.txIds == listOf(GASLESS_HASH)
                },
            )
        }
        coVerify {
            pendingTracker.addPending(
                userWalletId = userWalletId,
                cryptoCurrency = token,
                txIds = listOf(GASLESS_HASH),
                depositContext = any(),
            )
        }
        verify { callback.onTransactionSent() }
    }

    @Test
    fun `GIVEN other-token Smart Gas fee WHEN fee loaded THEN fee token status shown and calls kept`() = runTest {
        // Arrange
        stubBatchEstimate(gaslessFee(usdc.id).right())

        // Act
        val model = createModel()
        advanceUntilIdle()

        // Assert
        coVerify(
            exactly = 0,
        ) {
            applyEnterAmountUseCase(
                userWalletId = any(),
                cryptoCurrencyStatus = any(),
                calls = any(),
                feeAmount = any(),
            )
        }
        val feeUM = model.uiState.value.yieldSupplyFeeUM as YieldSupplyFeeUM.Content
        assertThat(feeUM.transactionDataList).containsExactlyElementsIn(estimatedCalls).inOrder()
        assertThat(feeUM.gaslessFee).isEqualTo(gaslessFee(usdc.id))
        assertThat(model.feeCryptoCurrencyStatusFlow.value).isEqualTo(usdcStatus)
    }

    @Test
    fun `GIVEN other-token Smart Gas fee WHEN onClick THEN transaction sent once with token fee asset`() = runTest {
        // Arrange
        stubBatchEstimate(gaslessFee(usdc.id).right())
        val model = createModel()
        advanceUntilIdle()

        // Act
        model.onClick()
        advanceUntilIdle()

        // Assert
        val expectedEvent = Basic.TransactionSent(
            sentFrom = AnalyticsParam.TxSentFrom.Earning(
                blockchain = "Ethereum",
                token = "TTK",
                feeType = AnalyticsParam.FeeType.Normal,
                feeToken = "USDC",
                feeAssetType = AnalyticsParam.FeeAssetType.Token,
            ),
            memoType = Basic.TransactionSent.MemoType.Null,
            isCustomToken = false,
            isCustomFeeToken = false,
        )
        verify(exactly = 1) { analytics.send(expectedEvent) }
        verify(exactly = 1) { analytics.send(ofType<Basic.TransactionSent>()) }
    }

    @Test
    fun `GIVEN native batch fee WHEN onClick THEN sent through send use case with coin fee asset`() = runTest {
        // Arrange
        stubBatchEstimate(nativeFee().right())
        coEvery {
            sendTransactionUseCase(txsData = any(), userWallet = any(), network = any(), sendMode = any())
        } returns listOf("0xfirst", "0xsecond").right()
        val model = createModel()
        advanceUntilIdle()

        // Act
        model.onClick()
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 1) {
            sendTransactionUseCase(txsData = estimatedCalls, userWallet = any(), network = any(), sendMode = any())
        }
        coVerify(exactly = 0) {
            createAndSendEvmGaslessTransactionUseCase(any(), any<List<TransactionData>>(), any())
        }
        val expectedEvent = Basic.TransactionSent(
            sentFrom = AnalyticsParam.TxSentFrom.Earning(
                blockchain = "Ethereum",
                token = "TTK",
                feeType = AnalyticsParam.FeeType.Normal,
                feeToken = "ETH",
                feeAssetType = AnalyticsParam.FeeAssetType.Coin,
            ),
            memoType = Basic.TransactionSent.MemoType.Null,
            isCustomToken = false,
            isCustomFeeToken = false,
        )
        verify(exactly = 2) { analytics.send(expectedEvent) }
    }

    @Test
    fun `GIVEN network not gasless WHEN fee loaded THEN native fee kept`() = runTest {
        // Arrange
        stubBatchEstimate(null.right())

        // Act
        val model = createModel()
        advanceUntilIdle()

        // Assert
        assertNativeFeeKept(model)
    }

    @Test
    fun `GIVEN batch estimate fails WHEN fee loaded THEN native fee kept`() = runTest {
        // Arrange
        stubBatchEstimate(GetFeeError.UnknownError.left())

        // Act
        val model = createModel()
        advanceUntilIdle()

        // Assert
        assertNativeFeeKept(model)
    }

    @Test
    fun `GIVEN enter amount cannot be applied WHEN fee loaded THEN native fee kept`() = runTest {
        // Arrange
        stubBatchEstimate(gaslessFee(token.id).right())
        coEvery {
            applyEnterAmountUseCase(
                userWalletId = any(),
                cryptoCurrencyStatus = any(),
                calls = any(),
                feeAmount = any(),
            )
        } returns IllegalStateException("old").left()

        // Act
        val model = createModel()
        advanceUntilIdle()

        // Assert
        assertNativeFeeKept(model)
    }

    @Test
    fun `GIVEN enter amount cannot be applied WHEN another token can pay THEN its fee shown and calls kept`() =
        runTest {
            // Arrange
            stubBatchEstimate(gaslessFee(token.id).right(), isOperationTokenExcluded = false)
            stubBatchEstimate(gaslessFee(usdc.id).right(), isOperationTokenExcluded = true)
            coEvery {
                applyEnterAmountUseCase(
                    userWalletId = any(),
                    cryptoCurrencyStatus = any(),
                    calls = any(),
                    feeAmount = any(),
                )
            } returns IllegalStateException("old").left()

            // Act
            val model = createModel()
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 1) {
                estimateFeeForGaslessBatchUseCase(
                    userWallet = userWallet,
                    operationTokenStatus = cryptoCurrencyStatus,
                    calls = estimatedCalls,
                    sameTokenRule = YieldModuleSameTokenRule.Enter,
                    isOperationTokenExcluded = true,
                )
            }
            val feeUM = model.uiState.value.yieldSupplyFeeUM as YieldSupplyFeeUM.Content
            assertThat(feeUM.transactionDataList).containsExactlyElementsIn(estimatedCalls).inOrder()
            assertThat(feeUM.gaslessFee).isEqualTo(gaslessFee(usdc.id))
            assertThat(model.feeCryptoCurrencyStatusFlow.value).isEqualTo(usdcStatus)
        }

    @Test
    fun `GIVEN fee token missing from portfolio WHEN fee loaded THEN native fee kept`() = runTest {
        // Arrange
        stubBatchEstimate(gaslessFee(usdc.id).right())
        every {
            with(CryptoCurrencyStatusOperations) {
                accountStatusList.getCryptoCurrencyStatus(usdc.id, any<Network>())
            }
        } returns none()

        // Act
        val model = createModel()
        advanceUntilIdle()

        // Assert
        assertNativeFeeKept(model)
    }

    @Test
    fun `GIVEN Smart Gas fee shown WHEN fee reloaded THEN enter fee estimated in native coin`() = runTest {
        // Arrange
        stubBatchEstimate(gaslessFee(usdc.id).right())
        val model = createModel()
        advanceUntilIdle()

        // Act
        model.onFeeReload()
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 0) { estimateEnterFeeUseCase(any(), usdc, any()) }
        coVerify(exactly = 2) { estimateEnterFeeUseCase(userWallet, coin, any()) }
    }

    @Test
    fun `GIVEN gasless fee load overtaken by a native one WHEN both finish THEN native fee and analytics kept`() =
        runTest {
            // Arrange
            val updatedStatus = cryptoCurrencyStatus.copy(
                value = (cryptoCurrencyStatus.value as CryptoCurrencyStatus.Custom).copy(amount = BigDecimal("11")),
            )
            val updatedAccountStatusList: AccountStatusList = mockk()
            every {
                with(CryptoCurrencyStatusOperations) {
                    updatedAccountStatusList.getCryptoCurrencyStatus(any<CryptoCurrency>())
                }
            } returns updatedStatus.some()
            val accountStatusLists = MutableStateFlow(accountStatusList)
            every { accountStatusListSupplier(userWalletId) } returns accountStatusLists
            coEvery {
                estimateFeeForGaslessBatchUseCase(
                    userWallet = any(),
                    operationTokenStatus = any(),
                    calls = any(),
                    sameTokenRule = any(),
                )
            } coAnswers {
                delay(1_000)
                gaslessFee(usdc.id).right()
            } andThen nativeFee().right()
            val model = createModel()
            runCurrent()
            accountStatusLists.value = updatedAccountStatusList
            advanceUntilIdle()

            // Act
            model.onClick()
            advanceUntilIdle()

            // Assert
            val feeUM = model.uiState.value.yieldSupplyFeeUM as YieldSupplyFeeUM.Content
            assertThat(feeUM.gaslessFee).isNull()
            assertThat(feeUM.feeCurrency).isEqualTo(coin)
            assertThat(model.feeCryptoCurrencyStatusFlow.value).isEqualTo(nativeFeeStatus)
            coVerify(exactly = 0) {
                createAndSendEvmGaslessTransactionUseCase(any(), any<List<TransactionData>>(), any())
            }
            val expectedEvent = Basic.TransactionSent(
                sentFrom = AnalyticsParam.TxSentFrom.Earning(
                    blockchain = "Ethereum",
                    token = "TTK",
                    feeType = AnalyticsParam.FeeType.Normal,
                    feeToken = "ETH",
                    feeAssetType = AnalyticsParam.FeeAssetType.Coin,
                ),
                memoType = Basic.TransactionSent.MemoType.Null,
                isCustomToken = false,
                isCustomFeeToken = false,
            )
            verify(exactly = 2) { analytics.send(expectedEvent) }
            verify(exactly = 2) { analytics.send(ofType<Basic.TransactionSent>()) }
        }

    @Test
    fun `GIVEN gasless network with a token to offer WHEN fee loaded THEN fee currency selectable`() = runTest {
        // Arrange
        stubBatchEstimate(nativeFee().right())

        // Act
        val model = createModel()
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value.isFeeCurrencySelectable).isTrue()
    }

    @Test
    fun `GIVEN network without gasless WHEN fee loaded THEN fee currency not selectable`() = runTest {
        // Arrange
        stubBatchEstimate(nativeFee().right())
        every { isEvmGaslessFeeSupportedForNetwork(any()) } returns false

        // Act
        val model = createModel()
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value.isFeeCurrencySelectable).isFalse()
    }

    @Test
    fun `GIVEN only the native coin offered WHEN fee loaded THEN fee currency not selectable`() = runTest {
        // Arrange
        stubBatchEstimate(nativeFee().right())
        coEvery {
            getAvailableFeeTokensUseCase(
                userWallet = any(),
                network = any(),
                sentCurrencyStatus = any(),
                nativeFeeAmount = any(),
                hiddenFeeTokenId = any(),
            )
        } returns AvailableFeeTokens(tokens = listOf(nativeFeeStatus)).right()

        // Act
        val model = createModel()
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value.isFeeCurrencySelectable).isFalse()
    }

    /** Runs the real fee token list and enter-amount check: the case [REDACTED_TASK_KEY]'s mocks could not catch. */
    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `GIVEN entered token is the only Smart Gas token WHEN fee loaded THEN offered only if module takes an amount`(
        isEnterAmountSupported: Boolean,
    ) = runTest {
        // Arrange
        stubBatchEstimate(nativeFee().right())
        val yieldSupplyTransactionRepository: YieldSupplyTransactionRepository = mockk()
        coEvery {
            yieldSupplyTransactionRepository.supportsEnterWithAmount(userWalletId, token.network)
        } returns isEnterAmountSupported
        val gaslessTransactionRepository: GaslessTransactionRepository = mockk()
        coEvery { gaslessTransactionRepository.getSupportedTokens(network = any()) } returns setOf(token)
        val currencyChecksRepository: CurrencyChecksRepository = mockk()
        coEvery { currencyChecksRepository.isNetworkSupportedForGaslessTx(any()) } returns true
        every { accountStatusList.flattenPersonalCurrencies() } returns listOf(nativeFeeStatus, cryptoCurrencyStatus)
        every {
            with(CryptoCurrencyStatusOperations) { accountStatusList.getCoinStatus(any<Network>()) }
        } returns nativeFeeStatus.some()

        // Act
        val model = createModel(
            feeTokensUseCase = GetAvailableFeeTokensUseCase(
                singleAccountStatusListSupplier = accountStatusListSupplier,
                nonPortfolioCurrenciesProvider = mockk(),
                gaslessTransactionRepository = gaslessTransactionRepository,
                currencyChecksRepository = currencyChecksRepository,
                isTronGaslessSupportedUseCase = mockk(),
            ),
            enterAmountUseCase = YieldSupplyApplyEnterAmountUseCase(yieldSupplyTransactionRepository),
        )
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value.isFeeCurrencySelectable).isEqualTo(isEnterAmountSupported)
        val params = checkNotNull(model.createFeeSelectorParams(callback = mockk()))
        assertThat(params.hiddenFeeTokenId).isEqualTo(token.id.takeUnless { isEnterAmountSupported })
    }

    @Test
    fun `GIVEN another token picked WHEN fee reloaded THEN fee quoted in the picked token`() = runTest {
        // Arrange
        stubBatchEstimate(nativeFee().right())
        stubPickedEstimate(usdcStatus, gaslessFee(usdc.id).right())
        val model = createModel()
        advanceUntilIdle()

        // Act
        model.onFeeCurrencyPicked(usdcStatus)
        advanceUntilIdle()

        // Assert
        val feeUM = model.uiState.value.yieldSupplyFeeUM as YieldSupplyFeeUM.Content
        assertThat(feeUM.gaslessFee).isEqualTo(gaslessFee(usdc.id))
        assertThat(feeUM.feeCurrency).isEqualTo(usdc)
        assertThat(model.feeCryptoCurrencyStatusFlow.value).isEqualTo(usdcStatus)
    }

    @Test
    fun `GIVEN coin picked WHEN fee reloaded THEN native fee kept without a token quote`() = runTest {
        // Arrange
        stubBatchEstimate(gaslessFee(usdc.id).right())
        val model = createModel()
        advanceUntilIdle()

        // Act
        model.onFeeCurrencyPicked(nativeFeeStatus)
        advanceUntilIdle()

        // Assert
        assertNativeFeeKept(model)
        coVerify(exactly = 1) {
            estimateFeeForGaslessBatchUseCase(
                userWallet = any(),
                operationTokenStatus = any(),
                calls = any(),
                sameTokenRule = any(),
                isOperationTokenExcluded = any(),
                feeCurrencyStatus = any(),
            )
        }
    }

    @ParameterizedTest
    @MethodSource("pickedFeeErrors")
    fun `GIVEN picked token fails WHEN fee reloaded THEN error shown in the picked token`(model: PickedFeeErrorModel) =
        runTest {
            // Arrange
            stubBatchEstimate(nativeFee().right())
            stubPickedEstimate(usdcStatus, model.estimateError.left())
            val yieldModel = createModel()
            advanceUntilIdle()

            // Act
            yieldModel.onFeeCurrencyPicked(usdcStatus)
            advanceUntilIdle()

            // Assert
            assertThat(yieldModel.uiState.value.yieldSupplyFeeUM).isEqualTo(YieldSupplyFeeUM.Error)
            assertThat(yieldModel.feeCryptoCurrencyStatusFlow.value).isEqualTo(usdcStatus)
            coVerify {
                notificationsUpdateTrigger.triggerUpdate(
                    YieldSupplyNotificationData(feeValue = null, feeError = model.shownError),
                )
            }
        }

    @Test
    fun `GIVEN entered token hidden and picked token fails WHEN fee selector params created THEN it stays hidden`() =
        runTest {
            // Arrange
            stubBatchEstimate(nativeFee().right())
            coEvery { applyEnterAmountUseCase.supportsEnterAmount(any(), any(), any()) } returns false
            stubPickedEstimate(usdcStatus, GetFeeError.UnknownError.left())
            val model = createModel()
            advanceUntilIdle()
            model.onFeeCurrencyPicked(usdcStatus)
            advanceUntilIdle()

            // Act
            val params = checkNotNull(model.createFeeSelectorParams(callback = mockk()))

            // Assert
            assertThat(model.uiState.value.yieldSupplyFeeUM).isEqualTo(YieldSupplyFeeUM.Error)
            assertThat(params.hiddenFeeTokenId).isEqualTo(token.id)
        }

    @ParameterizedTest
    @MethodSource("pickedTokenCannotPayErrors")
    fun `GIVEN picked token cannot pay WHEN fee reloaded THEN enter fee shown in the picked token`(
        estimateError: GetFeeError,
    ) = runTest {
        // Arrange
        coEvery { getFeePaidCryptoCurrencyStatusSyncUseCase(any(), any()) } returns
            nativeFeeStatus.withFiatRate(BigDecimal("2000")).right()
        stubBatchEstimate(nativeFee().right())
        stubPickedEstimate(usdcStatus, estimateError.left())
        val model = createModel()
        advanceUntilIdle()

        // Act
        model.onFeeCurrencyPicked(usdcStatus)
        advanceUntilIdle()

        // Assert
        val feeUM = model.uiState.value.yieldSupplyFeeUM as YieldSupplyFeeUM.Content
        assertThat(feeUM.feeFiatValue).isEqualTo(stringReference(fiatText(BigDecimal("4.000000"))))
        assertThat(feeUM.feeCurrency).isEqualTo(usdc)
        assertThat(feeUM.gaslessFee).isNull()
        assertThat(feeUM.transactionDataList).containsExactlyElementsIn(estimatedCalls).inOrder()
        assertThat(model.feeCryptoCurrencyStatusFlow.value).isEqualTo(usdcStatus)
        coVerify {
            notificationsUpdateTrigger.triggerUpdate(
                YieldSupplyNotificationData(feeValue = null, feeError = GetFeeError.GaslessError.NotEnoughFunds),
            )
        }
    }

    @Test
    fun `GIVEN picked token without fiat rate cannot pay WHEN fee reloaded THEN error shown`() = runTest {
        // Arrange
        val usdcWithoutRate = usdcStatus.withFiatRate(null)
        stubBatchEstimate(nativeFee().right())
        stubPickedEstimate(usdcWithoutRate, GetFeeError.GaslessError.NotEnoughFunds.left())
        val model = createModel()
        advanceUntilIdle()

        // Act
        model.onFeeCurrencyPicked(usdcWithoutRate)
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value.yieldSupplyFeeUM).isEqualTo(YieldSupplyFeeUM.Error)
    }

    @Test
    fun `GIVEN enter fee shown for a token that cannot pay WHEN onClick THEN nothing sent`() = runTest {
        // Arrange
        stubBatchEstimate(nativeFee().right())
        stubPickedEstimate(usdcStatus, GetFeeError.GaslessError.NotEnoughFunds.left())
        val model = createModel()
        advanceUntilIdle()
        model.onFeeCurrencyPicked(usdcStatus)
        advanceUntilIdle()

        // Act
        model.onClick()
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 0) {
            sendTransactionUseCase(txsData = any(), userWallet = any(), network = any(), sendMode = any())
        }
        coVerify(exactly = 0) {
            createAndSendEvmGaslessTransactionUseCase(any(), any<List<TransactionData>>(), any())
        }
    }

    @Test
    fun `GIVEN Money account token cannot pay WHEN fee loaded THEN enter fee shown in the token not the native coin`() =
        runTest {
            // Arrange
            stubBatchEstimate(nativeFee().right())
            stubPickedEstimate(cryptoCurrencyStatus, GetFeeError.GaslessError.NoSupportedTokensFound.left())
            val model = createMoneyAccountModel()

            // Act
            advanceUntilIdle()

            // Assert
            val feeUM = model.uiState.value.yieldSupplyFeeUM as YieldSupplyFeeUM.Content
            assertThat(feeUM.feeFiatValue).isEqualTo(stringReference(fiatText(BigDecimal("0.002000"))))
            assertThat(feeUM.feeCurrency).isEqualTo(token)
            assertThat(feeUM.gaslessFee).isNull()
            assertThat(model.feeCryptoCurrencyStatusFlow.value).isEqualTo(cryptoCurrencyStatus)
            coVerify {
                notificationsUpdateTrigger.triggerUpdate(
                    YieldSupplyNotificationData(feeValue = null, feeError = GetFeeError.GaslessError.NotEnoughFunds),
                )
            }
        }

    @Test
    fun `GIVEN Money account token can pay WHEN fee loaded THEN fee quoted in the token`() = runTest {
        // Arrange
        stubBatchEstimate(nativeFee().right())
        stubPickedEstimate(cryptoCurrencyStatus, gaslessFee(token.id).right())
        val model = createMoneyAccountModel()

        // Act
        advanceUntilIdle()

        // Assert
        val feeUM = model.uiState.value.yieldSupplyFeeUM as YieldSupplyFeeUM.Content
        assertThat(feeUM.gaslessFee).isEqualTo(gaslessFee(token.id))
        assertThat(model.feeCryptoCurrencyStatusFlow.value).isEqualTo(cryptoCurrencyStatus)
    }

    @Test
    fun `GIVEN entered token picked and module lacks enter amount WHEN fee reloaded THEN auto fee used`() = runTest {
        // Arrange
        stubBatchEstimate(nativeFee().right())
        coEvery { applyEnterAmountUseCase.supportsEnterAmount(any(), any(), any()) } returns false
        val model = createModel()
        advanceUntilIdle()

        // Act
        model.onFeeCurrencyPicked(cryptoCurrencyStatus)
        advanceUntilIdle()

        // Assert
        assertNativeFeeKept(model)
        coVerify(exactly = 0) {
            estimateFeeForGaslessBatchUseCase(
                userWallet = any(),
                operationTokenStatus = any(),
                calls = any(),
                sameTokenRule = any(),
                isOperationTokenExcluded = any(),
                feeCurrencyStatus = cryptoCurrencyStatus,
            )
        }
    }

    @Test
    fun `GIVEN fee shown WHEN fee selector params created THEN token list opens on the shown fee`() = runTest {
        // Arrange
        stubBatchEstimate(gaslessFee(usdc.id).right())
        val model = createModel()
        advanceUntilIdle()

        // Act
        val params = checkNotNull(model.createFeeSelectorParams(callback = mockk()))

        // Assert
        assertThat(params.shouldShowOnlyTokenOption).isTrue()
        assertThat(params.analyticsCategoryName).isEqualTo("Earning")
        assertThat(params.analyticsSendSource).isEqualTo(CommonSendAnalyticEvents.CommonSendSource.Earning)
        assertThat(params.feeCryptoCurrencyStatus).isEqualTo(nativeFeeStatus)
        val shownFee = checkNotNull(params.onLoadFeeExtended).invoke(null).getOrNull()
        assertThat(shownFee?.feeTokenId).isEqualTo(usdc.id)
    }

    private fun TestScope.createMoneyAccountModel(): YieldSupplyStartEarningModel {
        every { currencyStatusResolver.observe(userWalletId, token, any()) } returns flowOf(cryptoCurrencyStatus.some())
        coEvery { getFeePaidCryptoCurrencyStatusSyncUseCase(any(), any(), true) } returns nativeFeeStatus.right()
        return createModel(account = AccountKind.Money, statusResolver = currencyStatusResolver)
    }

    private fun stubPickedEstimate(
        pickedStatus: CryptoCurrencyStatus,
        result: arrow.core.Either<GetFeeError, TransactionFeeExtended?>,
    ) {
        coEvery {
            estimateFeeForGaslessBatchUseCase(
                userWallet = any(),
                operationTokenStatus = any(),
                calls = any(),
                sameTokenRule = YieldModuleSameTokenRule.Enter,
                isOperationTokenExcluded = any(),
                feeCurrencyStatus = pickedStatus,
            )
        } returns result
    }

    private fun assertNativeFeeKept(model: YieldSupplyStartEarningModel) {
        val feeUM = model.uiState.value.yieldSupplyFeeUM as YieldSupplyFeeUM.Content
        assertThat(feeUM.transactionDataList).containsExactlyElementsIn(estimatedCalls).inOrder()
        assertThat(feeUM.gaslessFee).isNull()
        assertThat(model.feeCryptoCurrencyStatusFlow.value).isEqualTo(nativeFeeStatus)
        coVerify {
            notificationsUpdateTrigger.triggerUpdate(
                YieldSupplyNotificationData(feeValue = BigDecimal("0.002"), feeError = null),
            )
        }
    }

    private fun stubBatchEstimate(
        result: arrow.core.Either<GetFeeError, TransactionFeeExtended?>,
        isOperationTokenExcluded: Boolean? = null,
    ) {
        coEvery {
            estimateFeeForGaslessBatchUseCase(
                userWallet = any(),
                operationTokenStatus = any(),
                calls = any(),
                sameTokenRule = any(),
                isOperationTokenExcluded = isOperationTokenExcluded ?: any(),
            )
        } returns result
    }

    private fun stubFeeTokenLookup(id: CryptoCurrency.ID, status: CryptoCurrencyStatus) {
        every {
            with(CryptoCurrencyStatusOperations) {
                accountStatusList.getCryptoCurrencyStatus(id, any<Network>())
            }
        } returns status.some()
    }

    private fun nativeFee(): TransactionFeeExtended = TransactionFeeExtended(
        transactionFee = transactionFee(BigDecimal("0.002")),
        feeTokenId = coin.id,
        nativeFee = transactionFee(BigDecimal("0.002")),
    )

    private fun gaslessFee(feeTokenId: CryptoCurrency.ID): TransactionFeeExtended {
        val feeToken = if (feeTokenId == usdc.id) usdc else token
        val tokenFee = Fee.Ethereum.TokenCurrency(
            amount = Amount(
                token = Token(symbol = feeToken.symbol, contractAddress = feeToken.contractAddress, decimals = 6),
                value = TOKEN_FEE,
            ),
            gasLimit = BigInteger("100000"),
            coinPriceInToken = BigInteger("2000000000"),
            feeTransferGasLimit = BigInteger("60000"),
            baseGas = BigInteger("21000"),
        )
        return TransactionFeeExtended(
            transactionFee = TransactionFee.Single(normal = tokenFee),
            feeTokenId = feeTokenId,
            gaslessFeePlan = GaslessFeePlan.TokenPay(feeToken = feeToken, fee = tokenFee),
            callGasLimits = listOf(BigInteger("29400"), BigInteger("29400")),
            gaslessProtocolData = GaslessProtocolData.Evm,
            nativeFee = transactionFee(BigDecimal("0.002")),
        )
    }

    private fun CryptoCurrencyStatus.withFiatRate(fiatRate: BigDecimal?): CryptoCurrencyStatus =
        copy(value = (value as CryptoCurrencyStatus.Custom).copy(fiatRate = fiatRate))

    private fun fiatText(value: BigDecimal): String =
        value.format { fiat(AppCurrency.Default.code, AppCurrency.Default.symbol) }

    data class PickedFeeErrorModel(val estimateError: GetFeeError, val shownError: GetFeeError)

    private companion object {
        const val GASLESS_HASH = "0xgasless"
        val TOKEN_FEE = BigDecimal("0.5")

        @JvmStatic
        fun pickedTokenCannotPayErrors() = listOf(
            GetFeeError.GaslessError.NotEnoughFunds,
            GetFeeError.GaslessError.NoSupportedTokensFound,
        )

        @JvmStatic
        fun pickedFeeErrors() = listOf(
            PickedFeeErrorModel(
                estimateError = GetFeeError.GaslessError.YieldBalanceUnavailable,
                shownError = GetFeeError.UnknownError,
            ),
            PickedFeeErrorModel(
                estimateError = GetFeeError.GaslessError.DataError(cause = null),
                shownError = GetFeeError.UnknownError,
            ),
        )
    }
}