package com.tangem.features.send.mcp.model

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.navigation.Route
import com.tangem.core.navigation.Router
import com.tangem.core.remote.response.ApiResponseError
import com.tangem.core.ui.ds2.modalstatus.TangemModalStatus
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.mcp.models.McpAgent
import com.tangem.domain.mcp.models.analytics.McpIntentAnalyticsEvent.IntentType
import com.tangem.domain.mcp.models.analytics.McpIntentHistoryAnalyticsEvent
import com.tangem.domain.mcp.repository.McpRepository
import com.tangem.domain.models.account.AccountId
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.transaction.error.SendIntentError
import com.tangem.domain.transaction.models.SendIntent
import com.tangem.domain.transaction.usecase.GetSendIntentUseCase
import com.tangem.features.send.api.SendFeatureEntry
import com.tangem.features.send.api.mcp.SendIntentComponent
import com.tangem.features.send.impl.R
import com.tangem.features.send.mcp.SendIntentSendRouteConverter
import com.tangem.features.send.mcp.SendIntentSource
import com.tangem.features.send.mcp.SendIntentSourceResolver
import com.tangem.features.send.mcp.createSendIntent
import com.tangem.features.send.mcp.createToken
import com.tangem.features.tokendetails.TokenDetailsFeatureEntry
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.api.parallel.ResourceLock
import org.junit.jupiter.api.parallel.Resources
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.math.BigDecimal
import java.util.Locale

@OptIn(ExperimentalCoroutinesApi::class)
@ResourceLock(Resources.LOCALE)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class SendIntentModelTest {

    private val router: Router = mockk(relaxed = true)
    private val getSendIntentUseCase: GetSendIntentUseCase = mockk()
    private val userWalletsListRepository: UserWalletsListRepository = mockk()
    private val sourceResolver: SendIntentSourceResolver = mockk()
    private val mcpRepository: McpRepository = mockk()
    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxed = true)
    private val amountTextConverter = SendIntentAmountTextConverter()
    private val offerConverter = SendIntentOfferConverter(amountTextConverter)
    private val processedConverter = SendIntentProcessedConverter(amountTextConverter)
    private val cantReachConverter = SendIntentCantReachConverter()
    private val sendRouteConverter = SendIntentSendRouteConverter()

    private val walletId = UserWalletId("011")
    private val intent = createSendIntent(id = INTENT_ID, memo = "memo-7")

    private val usdt = createToken()
    private val usdtStatus: CryptoCurrencyStatus = mockk { every { currency } returns usdt }
    private val claude = McpAgent(
        clientId = "client",
        origin = "mcp.claude.com",
        name = "Claude",
        iconUrl = "https://icons.tangem.com/claude.png",
    )

    /** Root stack the [router] falls back to; the model navigates it only through [Router.navigate]. */
    private var rootStack: List<Route> = emptyList()

    private lateinit var originalLocale: Locale

    @BeforeEach
    fun setUp() {
        originalLocale = Locale.getDefault()
        Locale.setDefault(Locale.US)
        clearMocks(
            router,
            getSendIntentUseCase,
            userWalletsListRepository,
            sourceResolver,
            mcpRepository,
            analyticsEventHandler,
        )
        rootStack = emptyList()
        every { router.navigate(any(), any()) } answers {
            rootStack = firstArg<(List<Route>) -> List<Route>>().invoke(rootStack)
            secondArg<(Boolean) -> Unit>().invoke(true)
        }
        coEvery { userWalletsListRepository.selectedUserWalletSync() } returns
            mockk<UserWallet> { every { this@mockk.walletId } returns this@SendIntentModelTest.walletId }
        coEvery { getSendIntentUseCase(INTENT_ID) } returns intent.right()
        coEvery { sourceResolver.resolve(walletId, any()) } returns
            SendIntentSource.Found(accountId = mockk<AccountId>(), status = usdtStatus)
        coEvery { mcpRepository.getAgent(any()) } returns claude
    }

    @AfterEach
    fun restoreLocale() {
        Locale.setDefault(originalLocale)
    }

    @Test
    fun `GIVEN history wallet differs from selected WHEN proceeding THEN send uses the history wallet`() = runTest {
        // Arrange
        val historyWalletId = UserWalletId("aabbcc")
        coEvery { sourceResolver.resolve(historyWalletId, any()) } returns
            SendIntentSource.Found(accountId = mockk<AccountId>(), status = usdtStatus)
        val model = createModel(testScope = this, requestedWalletId = historyWalletId)
        advanceUntilIdle()

        // Act
        model.shownOffer().primaryButton.onClick()

        // Assert
        val expected = sendRouteConverter.convert(
            SendIntentSendRouteConverter.Input(intent = intent, userWalletId = historyWalletId, currency = usdt),
        ).getOrNull()
        assertThat(expected).isNotNull()
        assertThat(rootStack).containsExactly(expected)
        coVerify(exactly = 1) { sourceResolver.resolve(historyWalletId, intent) }
        coVerify(exactly = 0) { userWalletsListRepository.selectedUserWalletSync() }
        model.onDestroy()
    }

    @Test
    fun `GIVEN source resolution in flight WHEN model created THEN nothing is shown yet`() = runTest {
        // Arrange
        val response = CompletableDeferred<SendIntentSource?>()
        coEvery { sourceResolver.resolve(walletId, any()) } coAnswers { response.await() }

        // Act
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Assert
        assertThat(model.sheet.value).isNull()
        model.onDestroy()
    }

    @Test
    fun `GIVEN open intent the wallet carries WHEN model created THEN offer sheet opens naming the send`() = runTest {
        // Act
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Assert
        assertThat(model.shownOffer().title).isEqualTo(
            resourceReference(
                R.string.mcp_send_intent_offer_title,
                wrappedList(stringReference("Claude"), "42.00\u00A0USDT"),
            ),
        )
        model.onDestroy()
    }

    @Test
    fun `GIVEN known agent WHEN model created THEN offer shows its verified origin`() = runTest {
        // Act
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Assert
        assertThat(model.shownOffer().agent).isEqualTo(
            SendIntentAgentUM.Verified(iconUrl = claude.iconUrl, label = stringReference(claude.origin.orEmpty())),
        )
        model.onDestroy()
    }

    @Test
    fun `GIVEN agent unknown to the repository WHEN model created THEN offer shows the unknown agent card`() =
        runTest {
            // Arrange
            coEvery { mcpRepository.getAgent(any()) } returns McpAgent.unknown(clientId = "client")

            // Act
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Assert
            assertThat(model.shownOffer().agent).isEqualTo(
                SendIntentAgentUM.Unknown(iconUrl = null, label = resourceReference(R.string.mcp_intent_host)),
            )
            model.onDestroy()
        }

    @Test
    fun `GIVEN agent lookup that never answers WHEN time passes THEN offer is made for the unknown agent`() = runTest {
        // Arrange
        coEvery { mcpRepository.getAgent(any()) } coAnswers { awaitCancellation() }

        // Act
        val model = createModel(testScope = this)
        advanceTimeBy(AGENT_LOOKUP_TIMEOUT_MILLIS - 1)
        runCurrent()
        val offerBeforeTimeout = model.sheet.value
        advanceTimeBy(2)
        runCurrent()

        // Assert
        assertThat(offerBeforeTimeout).isNull()
        assertThat(model.shownOffer().title).isEqualTo(
            resourceReference(
                R.string.mcp_send_intent_offer_title,
                wrappedList(resourceReference(R.string.mcp_intent_unknown_agent_name), "42.00\u00A0USDT"),
            ),
        )
        model.onDestroy()
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN intent that cannot be reached WHEN model created THEN can't reach sheet is shown and closes once`(
        model: CloseModel,
    ) = runTest {
        // Arrange
        model.arrange()

        // Act
        val sendIntentModel = createModel(testScope = this)
        advanceUntilIdle()
        val status = sendIntentModel.shownStatus()
        status.primaryButton.onClick()
        status.primaryButton.onClick()

        // Assert
        assertThat(status.variant).isEqualTo(TangemModalStatus.Variant.Warning)
        assertThat(status.title).isEqualTo(resourceReference(R.string.mcp_send_intent_cant_reach_title))
        assertThat(status.subtitle).isNull()
        assertThat(status.primaryButton.text).isEqualTo(resourceReference(R.string.common_got_it))
        verify(exactly = 1) { router.pop(any()) }
        verify(exactly = 0) { router.navigate(any(), any()) }
        coVerify(exactly = 0) { mcpRepository.getAgent(any()) }
        sendIntentModel.onDestroy()
    }

    data class CloseModel(val description: String, val arrange: () -> Unit) {
        override fun toString() = description
    }

    @Suppress("unused")
    private fun provideTestModels() = listOf(
        CloseModel(description = "intent not found") {
            coEvery { getSendIntentUseCase(INTENT_ID) } returns
                SendIntentError.NotFound(INTENT_ID, code = "INTENT_NOT_FOUND").left()
        },
        CloseModel(description = "network failure") {
            coEvery { getSendIntentUseCase(INTENT_ID) } returns ApiResponseError.NetworkException().left()
        },
        CloseModel(description = "wallet does not send from the intent address") {
            coEvery { sourceResolver.resolve(walletId, any()) } returns SendIntentSource.TokenMissing
        },
        CloseModel(description = "accounts of the wallet cannot be read") {
            coEvery { sourceResolver.resolve(walletId, any()) } returns null
        },
        CloseModel(description = "zero amount") {
            coEvery { getSendIntentUseCase(INTENT_ID) } returns intent.copy(amount = BigDecimal.ZERO).right()
        },
        CloseModel(description = "negative amount") {
            coEvery { getSendIntentUseCase(INTENT_ID) } returns intent.copy(amount = BigDecimal("-1")).right()
        },
        CloseModel(description = "amount would be rounded up") {
            coEvery { getSendIntentUseCase(INTENT_ID) } returns intent.copy(amount = BigDecimal("0.1234565")).right()
        },
        CloseModel(description = "amount would be rounded down") {
            coEvery { getSendIntentUseCase(INTENT_ID) } returns intent.copy(amount = BigDecimal("0.1234564")).right()
        },
        CloseModel(description = "amount would become zero") {
            coEvery { getSendIntentUseCase(INTENT_ID) } returns intent.copy(amount = BigDecimal("0.0000004")).right()
        },
        CloseModel(description = "amount would become a token unit") {
            coEvery { getSendIntentUseCase(INTENT_ID) } returns intent.copy(amount = BigDecimal("0.0000005")).right()
        },
        CloseModel(description = "amount scale overflows") {
            coEvery { getSendIntentUseCase(INTENT_ID) } returns intent.copy(amount = BigDecimal("100E+2147483647")).right()
        },
    )

    @Test
    fun `GIVEN no wallet is selected WHEN model created THEN no sheet is shown and the slot is released once`() =
        runTest {
            // Arrange
            coEvery { userWalletsListRepository.selectedUserWalletSync() } returns null

            // Act
            val model = createModel(testScope = this)
            advanceUntilIdle()
            model.onClose()

            // Assert
            assertThat(model.sheet.value).isNull()
            verify(exactly = 1) { router.pop(any()) }
            model.onDestroy()
        }

    @Test
    fun `GIVEN intent already carried out WHEN model created THEN processed sheet names the send`() = runTest {
        // Arrange
        coEvery { getSendIntentUseCase(INTENT_ID) } returns intent.copy(isHandled = true).right()

        // Act
        val model = createModel(testScope = this)
        advanceUntilIdle()
        val status = model.shownStatus()

        // Assert
        assertThat(status.variant).isEqualTo(TangemModalStatus.Variant.Info)
        assertThat(status.title).isEqualTo(resourceReference(R.string.mcp_intent_processed_title))
        assertThat(status.subtitle).isEqualTo(
            resourceReference(R.string.mcp_send_intent_processed_subtitle, wrappedList("42.00\u00a0USDT")),
        )
        assertThat(status.primaryButton.text).isEqualTo(resourceReference(R.string.mcp_intent_to_transactions))
        model.onDestroy()
    }

    @Test
    fun `GIVEN intent already carried out WHEN To transactions THEN the token screen opens and the sheet closes once`() =
        runTest {
            // Arrange
            coEvery { getSendIntentUseCase(INTENT_ID) } returns intent.copy(isHandled = true).right()
            val model = createModel(testScope = this)
            advanceUntilIdle()
            val underlying = UnderlyingScreen
            rootStack = listOf(underlying)

            // Act
            val status = model.shownStatus()
            status.primaryButton.onClick()
            status.primaryButton.onClick()

            // Assert
            assertThat(rootStack).containsExactly(
                underlying,
                TokenDetailsFeatureEntry(userWalletId = walletId, currency = usdt),
            ).inOrder()
            verify(exactly = 1) { router.navigate(any(), any()) }
            verify(exactly = 1) { router.pop(any()) }
            model.onDestroy()
        }

    @Test
    fun `GIVEN intent opened from history WHEN To transactions THEN the history analytics event is sent once`() =
        runTest {
            // Arrange
            coEvery { getSendIntentUseCase(INTENT_ID) } returns intent.copy(isHandled = true).right()
            val model = createModel(testScope = this, isFromHistory = true)
            advanceUntilIdle()

            // Act
            val status = model.shownStatus()
            status.primaryButton.onClick()
            status.primaryButton.onClick()

            // Assert
            verify(exactly = 1) {
                analyticsEventHandler.send(
                    McpIntentHistoryAnalyticsEvent.ButtonToTransactions(IntentType.Send),
                )
            }
            model.onDestroy()
        }

    @Test
    fun `GIVEN intent opened outside history WHEN To transactions THEN no history analytics event is sent`() =
        runTest {
            // Arrange
            coEvery { getSendIntentUseCase(INTENT_ID) } returns intent.copy(isHandled = true).right()
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.shownStatus().primaryButton.onClick()

            // Assert
            verify(exactly = 0) {
                analyticsEventHandler.send(
                    McpIntentHistoryAnalyticsEvent.ButtonToTransactions(IntentType.Send),
                )
            }
            model.onDestroy()
        }

    @Test
    fun `GIVEN the token screen cannot open WHEN To transactions THEN the failure is reported and the sheet closes`() =
        runTest {
            // Arrange
            coEvery { getSendIntentUseCase(INTENT_ID) } returns intent.copy(isHandled = true).right()
            every { router.navigate(any(), any()) } answers { secondArg<(Boolean) -> Unit>().invoke(false) }
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.shownStatus().primaryButton.onClick()

            // Assert
            verify(exactly = 1) { router.defaultCompletionHandler(isSuccess = false, errorMessage = any()) }
            verify(exactly = 1) { router.pop(any()) }
            model.onDestroy()
        }

    @Test
    fun `GIVEN its token screen in the stack WHEN To transactions THEN it pops back to that screen`() = runTest {
        // Arrange
        coEvery { getSendIntentUseCase(INTENT_ID) } returns intent.copy(isHandled = true).right()
        val model = createModel(testScope = this)
        advanceUntilIdle()
        val tokenScreen = TokenDetailsFeatureEntry(
            userWalletId = walletId,
            currency = usdt,
            shouldShowMarketBlock = false,
        )
        val underlying = UnderlyingScreen
        rootStack = listOf(tokenScreen, underlying)

        // Act
        model.shownStatus().primaryButton.onClick()

        // Assert
        assertThat(rootStack).containsExactly(tokenScreen)
        verify(exactly = 1) { router.pop(any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN intent already carried out and not sent from the wallet WHEN model created THEN Got it closes once`() =
        runTest {
            // Arrange
            coEvery { getSendIntentUseCase(INTENT_ID) } returns intent.copy(isHandled = true).right()
            coEvery { sourceResolver.resolve(walletId, any()) } returns SendIntentSource.TokenMissing

            // Act
            val model = createModel(testScope = this)
            advanceUntilIdle()
            val status = model.shownStatus()
            status.primaryButton.onClick()
            status.primaryButton.onClick()

            // Assert
            assertThat(status.primaryButton.text).isEqualTo(resourceReference(R.string.common_got_it))
            verify(exactly = 1) { router.pop(any()) }
            model.onDestroy()
        }

    @Test
    fun `GIVEN intent already carried out and not sent from the wallet WHEN model created THEN processed has no subtitle`() =
        runTest {
            // Arrange
            coEvery { getSendIntentUseCase(INTENT_ID) } returns intent.copy(isHandled = true).right()
            coEvery { sourceResolver.resolve(walletId, any()) } returns SendIntentSource.TokenMissing

            // Act
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Assert
            assertThat(model.shownStatus().subtitle).isNull()
            model.onDestroy()
        }

    @Test
    fun `GIVEN the service reports the intent as completed WHEN model created THEN processed sheet has no subtitle`() =
        runTest {
            // Arrange
            coEvery { getSendIntentUseCase(INTENT_ID) } returns
                SendIntentError.AlreadyCompleted(INTENT_ID, code = "INTENT_ALREADY_COMPLETED").left()

            // Act
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Assert
            val status = model.shownStatus()
            assertThat(status.variant).isEqualTo(TangemModalStatus.Variant.Info)
            assertThat(status.subtitle).isNull()
            model.onDestroy()
        }

    @Test
    fun `GIVEN no connection WHEN model created THEN can't reach sheet offers to try again`() = runTest {
        // Arrange
        coEvery { getSendIntentUseCase(INTENT_ID) } returns SendIntentError.Unreachable(INTENT_ID).left()

        // Act
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Assert
        val status = model.shownStatus()
        assertThat(status.variant).isEqualTo(TangemModalStatus.Variant.Warning)
        assertThat(status.primaryButton.text).isEqualTo(resourceReference(R.string.alert_button_try_again))
        verify(exactly = 0) { router.pop(any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN no connection WHEN try again and the intent is read THEN the offer replaces the status`() = runTest {
        // Arrange
        val unreachable: Either<Throwable, SendIntent> = SendIntentError.Unreachable(INTENT_ID).left()
        coEvery { getSendIntentUseCase(INTENT_ID) } returnsMany listOf(unreachable, intent.right())
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        model.shownStatus().primaryButton.onClick()
        advanceUntilIdle()

        // Assert
        assertThat(model.shownOffer().title.toString()).contains("USDT")
        coVerify(exactly = 2) { getSendIntentUseCase(INTENT_ID) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN no connection WHEN try again is tapped while reading THEN the sheet stays and reading is not repeated`() =
        runTest {
            // Arrange
            val response = CompletableDeferred<Either<Throwable, SendIntent>>()
            val unreachable: Either<Throwable, SendIntent> =
                SendIntentError.Unreachable(INTENT_ID).left()
            var calls = 0
            coEvery { getSendIntentUseCase(INTENT_ID) } coAnswers { if (calls++ == 0) unreachable else response.await() }
            val model = createModel(testScope = this)
            advanceUntilIdle()
            val status = model.shownStatus()

            // Act
            status.primaryButton.onClick()
            status.primaryButton.onClick()
            advanceUntilIdle()

            // Assert
            assertThat(model.sheet.value).isSameInstanceAs(status)
            coVerify(exactly = 2) { getSendIntentUseCase(INTENT_ID) }
            response.complete(intent.right())
            advanceUntilIdle()
            assertThat(model.shownOffer().title.toString()).contains("USDT")
            model.onDestroy()
        }

    @Test
    fun `GIVEN offer WHEN proceed THEN send opens bound to the intent and sheet closes`() = runTest {
        // Arrange
        val model = createModel(testScope = this)
        advanceUntilIdle()
        val expectedRoute = SendFeatureEntry.Send(
            userWalletId = walletId,
            currency = usdt,
            transactionId = null,
            amount = "42",
            tag = "memo-7",
            destinationAddress = intent.toAddress,
            intentId = INTENT_ID,
        )
        val offer = model.shownOffer()

        // Act
        offer.primaryButton.onClick()

        // Assert
        assertThat(rootStack).containsExactly(expectedRoute)
        verify(exactly = 1) { router.pop(any()) }
        assertThat(model.sheet.value).isEqualTo(offer)
        model.onDestroy()
    }

    @ParameterizedTest
    @ValueSource(strings = ["", "another_intent"])
    fun `GIVEN another send on top WHEN proceed THEN it is preserved below the new send`(intentId: String) = runTest {
        // Arrange
        val existing = SendFeatureEntry.Send(
            userWalletId = walletId,
            currency = usdt,
            intentId = intentId.takeIf(String::isNotEmpty),
        )
        rootStack = listOf(existing)
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        model.shownOffer().primaryButton.onClick()

        // Assert
        assertThat(rootStack).containsExactly(existing, expectedSendRoute()).inOrder()
        verify(exactly = 1) { router.pop(any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN sell redirect send on top WHEN proceed THEN intent send is pushed without replacing it`() = runTest {
        // Arrange
        val sellRedirect = SendFeatureEntry.Send(userWalletId = walletId, currency = usdt, transactionId = "sell-tx")
        rootStack = listOf(sellRedirect)
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        model.shownOffer().primaryButton.onClick()

        // Assert
        assertThat(rootStack).containsExactly(sellRedirect, expectedSendRoute()).inOrder()
        verify(exactly = 1) { router.pop(any()) }
        model.onDestroy()
    }

    @ParameterizedTest
    @ValueSource(strings = ["", "sell-tx"])
    fun `GIVEN equal send covered by another send WHEN proceed THEN covering send is preserved`(transactionId: String) =
        runTest {
            // Arrange
            val covering = SendFeatureEntry.Send(
                userWalletId = walletId,
                currency = usdt,
                transactionId = transactionId.takeIf(String::isNotEmpty),
            )
            rootStack = listOf(expectedSendRoute(), covering)
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.shownOffer().primaryButton.onClick()

            // Assert
            assertThat(rootStack).containsExactly(expectedSendRoute(), covering).inOrder()
            val status = model.shownStatus()
            verify(exactly = 0) { router.pop(any()) }
            status.primaryButton.onClick()
            verify(exactly = 1) { router.pop(any()) }
            assertThat(status.title).isEqualTo(resourceReference(R.string.mcp_send_intent_cant_reach_title))
            model.onDestroy()
        }

    @Test
    fun `GIVEN equal send on top WHEN proceed THEN send is reused without navigation`() = runTest {
        // Arrange
        rootStack = listOf(expectedSendRoute())
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        model.shownOffer().primaryButton.onClick()
        model.onClose()

        // Assert
        assertThat(rootStack).containsExactly(expectedSendRoute())
        verify(exactly = 1) { router.pop(any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN offer WHEN proceed twice THEN send opens once and the queue slot is released once`() = runTest {
        // Arrange
        val model = createModel(testScope = this)
        advanceUntilIdle()
        val proceed = model.shownOffer().primaryButton.onClick

        // Act
        proceed()
        proceed()
        model.onClose()

        // Assert
        assertThat(rootStack).containsExactly(expectedSendRoute())
        verify(exactly = 1) { router.pop(any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN offer WHEN sheet is dismissed twice THEN the queue slot is released once and nothing else happens`() =
        runTest {
            // Arrange
            val model = createModel(testScope = this)
            advanceUntilIdle()
            val offer = model.shownOffer()

            // Act
            model.onClose()
            model.onClose()

            // Assert
            assertThat(model.sheet.value).isEqualTo(offer)
            verify(exactly = 1) { router.pop(any()) }
            verify(exactly = 0) { router.navigate(any(), any()) }
            model.onDestroy()
        }

    @Test
    fun `GIVEN offer dismissed WHEN proceed callback fires later THEN send does not open`() = runTest {
        // Arrange
        val model = createModel(testScope = this)
        advanceUntilIdle()
        val proceed = model.shownOffer().primaryButton.onClick

        // Act
        model.onClose()
        proceed()

        // Assert
        verify(exactly = 0) { router.navigate(any(), any()) }
        verify(exactly = 1) { router.pop(any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN intent still loading WHEN closed and the answer arrives later THEN nothing more happens`() = runTest {
        // Arrange
        val response = CompletableDeferred<Either<Throwable, SendIntent>>()
        coEvery { getSendIntentUseCase(INTENT_ID) } coAnswers { response.await() }
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        model.onClose()
        response.complete(intent.right())
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { router.pop(any()) }
        assertThat(model.sheet.value).isNull()
        model.onDestroy()
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Analytics {

        @Test
        fun `GIVEN open intent WHEN offer is shown THEN screen opened names the agent and the token`() = runTest {
            // Act
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Assert
            assertThat(sentEvents()).containsExactly(
                "[MCP Intent] Intent Screen Opened" to mapOf(
                    "Intent Type" to "send",
                    "Agent Name" to "mcp.claude.com",
                    "Blockchain" to usdt.network.name,
                    "Token" to usdt.symbol,
                    "Intent Id" to INTENT_ID,
                ),
            )
            model.onDestroy()
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN intent that is not offered WHEN its sheet is shown THEN load failed carries the reason`(
            testModel: LoadFailedModel,
        ) = runTest {
            // Arrange
            testModel.arrange()

            // Act
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Assert
            assertThat(sentEvents()).containsExactly(loadFailed(testModel.expectedReason, testModel.expectedErrorCode))
            model.onDestroy()
        }

        private fun provideTestModels() = listOf(
            LoadFailedModel("intent not found", "Not Found", "INTENT_NOT_FOUND") {
                coEvery { getSendIntentUseCase(INTENT_ID) } returns
                    SendIntentError.NotFound(INTENT_ID, code = "INTENT_NOT_FOUND").left()
            },
            LoadFailedModel("completed by the service", "Already Processed", "INTENT_ALREADY_COMPLETED") {
                coEvery { getSendIntentUseCase(INTENT_ID) } returns
                    SendIntentError.AlreadyCompleted(INTENT_ID, code = "INTENT_ALREADY_COMPLETED").left()
            },
            LoadFailedModel("no connection", "Unreachable") {
                coEvery { getSendIntentUseCase(INTENT_ID) } returns SendIntentError.Unreachable(INTENT_ID).left()
            },
            LoadFailedModel("malformed amount from the service", "Invalid Amount") {
                coEvery { getSendIntentUseCase(INTENT_ID) } returns
                    SendIntentError.MalformedAmount(INTENT_ID, "many").left()
            },
            LoadFailedModel("server error", "Unknown", "502") {
                coEvery { getSendIntentUseCase(INTENT_ID) } returns ApiResponseError.HttpException(
                    code = ApiResponseError.HttpException.Code.BAD_GATEWAY,
                    message = null,
                    errorBody = null,
                ).left()
            },
            LoadFailedModel("unknown read error", "Unknown") {
                coEvery { getSendIntentUseCase(INTENT_ID) } returns ApiResponseError.NetworkException().left()
            },
            LoadFailedModel("already carried out", "Already Processed") {
                coEvery { getSendIntentUseCase(INTENT_ID) } returns intent.copy(isHandled = true).right()
            },
            LoadFailedModel("token not in the wallet", "Token Missing") {
                coEvery { sourceResolver.resolve(walletId, any()) } returns SendIntentSource.TokenMissing
            },
            LoadFailedModel("token held at other addresses", "Wrong Wallet") {
                coEvery { sourceResolver.resolve(walletId, any()) } returns SendIntentSource.OtherSender
            },
            LoadFailedModel("sender not resolved yet", "Unknown") {
                coEvery { sourceResolver.resolve(walletId, any()) } returns SendIntentSource.Unresolved
            },
            LoadFailedModel("accounts unreadable", "Unknown") {
                coEvery { sourceResolver.resolve(walletId, any()) } returns null
            },
            LoadFailedModel("amount does not fit the decimals", "Invalid Amount") {
                coEvery { getSendIntentUseCase(INTENT_ID) } returns intent.copy(amount = BigDecimal("0.1234565")).right()
            },
        )

        @Test
        fun `GIVEN offer WHEN proceed twice and send opens THEN continue is sent once`() = runTest {
            // Arrange
            val model = createModel(testScope = this)
            advanceUntilIdle()
            val proceed = model.shownOffer().primaryButton.onClick

            // Act
            proceed()
            proceed()

            // Assert
            assertThat(sentEvents().filter { it.first == "[MCP Intent] Button - Continue" }).containsExactly(
                "[MCP Intent] Button - Continue" to mapOf("Intent Type" to "send", "Intent Id" to INTENT_ID),
            )
            model.onDestroy()
        }

        @Test
        fun `GIVEN offer WHEN send cannot be opened THEN load failed is sent instead of continue`() = runTest {
            // Arrange
            every { router.navigate(any(), any()) } answers { secondArg<(Boolean) -> Unit>().invoke(false) }
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.shownOffer().primaryButton.onClick()

            // Assert
            assertThat(sentEvents().last()).isEqualTo(loadFailed(reason = "Send Not Opened"))
            assertThat(sentEvents().map { it.first }).doesNotContain("[MCP Intent] Button - Continue")
            model.onDestroy()
        }

        @Test
        fun `GIVEN equal send covered by another screen WHEN proceed THEN load failed is sent instead of continue`() =
            runTest {
                // Arrange
                rootStack = listOf(expectedSendRoute(), SendFeatureEntry.Send(userWalletId = walletId, currency = usdt))
                val model = createModel(testScope = this)
                advanceUntilIdle()

                // Act
                model.shownOffer().primaryButton.onClick()

                // Assert
                assertThat(sentEvents().last()).isEqualTo(loadFailed(reason = "Send Not Opened"))
                assertThat(sentEvents().map { it.first }).doesNotContain("[MCP Intent] Button - Continue")
                model.onDestroy()
            }

        @Test
        fun `GIVEN equal send on top WHEN proceed THEN continue is sent once`() = runTest {
            // Arrange
            rootStack = listOf(expectedSendRoute())
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.shownOffer().primaryButton.onClick()

            // Assert
            assertThat(sentEvents().filter { it.first == "[MCP Intent] Button - Continue" }).containsExactly(
                "[MCP Intent] Button - Continue" to mapOf("Intent Type" to "send", "Intent Id" to INTENT_ID),
            )
            model.onDestroy()
        }

        @Test
        fun `GIVEN offer WHEN sheet is dismissed THEN continue is not sent`() = runTest {
            // Arrange
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.onClose()

            // Assert
            assertThat(sentEvents().map { it.first }).doesNotContain("[MCP Intent] Button - Continue")
            model.onDestroy()
        }

        @Test
        fun `GIVEN no wallet is selected WHEN model created THEN no analytics is sent`() = runTest {
            // Arrange
            coEvery { userWalletsListRepository.selectedUserWalletSync() } returns null

            // Act
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Assert
            assertThat(sentEvents()).isEmpty()
            model.onDestroy()
        }

        private fun loadFailed(reason: String, errorCode: String? = null) =
            "[MCP Intent] Intent Load Failed" to buildMap {
                put("Intent Type", "send")
                put("Reason", reason)
                errorCode?.let { put("Error Code", it) }
                put("Intent Id", INTENT_ID)
            }
    }

    data class LoadFailedModel(
        val description: String,
        val expectedReason: String,
        val expectedErrorCode: String? = null,
        val arrange: () -> Unit,
    ) {
        override fun toString() = description
    }

    private fun sentEvents(): List<Pair<String, Map<String, String>>> {
        val events = mutableListOf<AnalyticsEvent>()
        verify(atLeast = 0) { analyticsEventHandler.send(capture(events)) }
        return events.map { it.id to it.params }
    }

    private fun SendIntentModel.shownOffer(): SendIntentUM.Offer = sheet.value as SendIntentUM.Offer

    private fun SendIntentModel.shownStatus(): SendIntentUM.Status = sheet.value as SendIntentUM.Status

    private fun expectedSendRoute() = sendRouteConverter.convert(
        SendIntentSendRouteConverter.Input(intent = intent, userWalletId = walletId, currency = usdt),
    ).getOrNull() ?: error("Expected a valid send route")

    private fun createModel(
        testScope: TestScope,
        requestedWalletId: UserWalletId? = null,
        isFromHistory: Boolean = false,
    ): SendIntentModel = SendIntentModel(
        dispatchers = testScope.createTestingCoroutineDispatcherProvider(),
        router = router,
        getSendIntentUseCase = getSendIntentUseCase,
        userWalletsListRepository = userWalletsListRepository,
        sourceResolver = sourceResolver,
        mcpRepository = mcpRepository,
        offerConverter = offerConverter,
        processedConverter = processedConverter,
        cantReachConverter = cantReachConverter,
        sendRouteConverter = sendRouteConverter,
        analyticsEventHandler = analyticsEventHandler,
        paramsContainer = MutableParamsContainer(
            value = SendIntentComponent.Params(
                intentId = INTENT_ID,
                walletId = requestedWalletId,
                isFromHistory = isFromHistory,
            ),
        ),
    )

    private companion object {
        const val INTENT_ID = "my_intent_id123"
        const val AGENT_LOOKUP_TIMEOUT_MILLIS = 3_000L
    }

    private data object UnderlyingScreen : Route
}