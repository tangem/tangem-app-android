package com.tangem.features.polymarket.impl.model

import arrow.core.left
import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.SnackbarMessage
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.model.PolymarketSessionKeyError
import com.tangem.domain.polymarket.model.PolymarketSessionKeyLifecycleError
import com.tangem.domain.polymarket.model.PolymarketSigningError
import com.tangem.domain.polymarket.sessionkey.operation.PolymarketSessionKeyOperation
import com.tangem.domain.polymarket.sessionkey.operation.PolymarketSessionKeyOperationFailure
import com.tangem.domain.polymarket.sessionkey.operation.PolymarketSessionKeyOperationOutcome
import com.tangem.domain.polymarket.sessionkey.operation.PolymarketSessionKeyOperationRequest
import com.tangem.domain.polymarket.sessionkey.operation.PolymarketSessionKeyOperationStage
import com.tangem.domain.polymarket.usecase.AcknowledgePolymarketSessionKeyOutcomeUseCase
import com.tangem.domain.polymarket.usecase.ObservePolymarketSessionKeyOperationUseCase
import com.tangem.domain.polymarket.usecase.ObservePolymarketSessionKeyOutcomeUseCase
import com.tangem.features.polymarket.api.PolymarketFeatureToggles
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.api.Test
import arrow.core.right
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessage
import com.tangem.core.ui.ds2.modal.TangemModalActionScope
import com.tangem.core.ui.ds2.modal.TangemModalContentUM
import com.tangem.core.ui.ds2.modalstatus.TangemModalStatus
import com.tangem.core.ui.message.ModalMessage
import com.tangem.core.ui.message.modal.MessageModalUM
import com.tangem.domain.polymarket.interactor.PolymarketSessionKeyOverview
import com.tangem.domain.polymarket.model.PolymarketFastTradingState
import com.tangem.domain.polymarket.model.PolymarketOnboardingFastTrading
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeyDeviceState
import com.tangem.domain.polymarket.usecase.ObservePolymarketFastTradingUseCase
import com.tangem.domain.polymarket.usecase.StartPolymarketSessionKeyOperationUseCase
import com.tangem.features.polymarket.api.PolymarketComponent
import com.tangem.features.polymarket.api.PolymarketEntrySource
import com.tangem.features.polymarket.impl.common.analytics.PredictionsAnalytics
import com.tangem.features.polymarket.impl.common.analytics.PredictionsAnalyticsWalletContext
import com.tangem.features.polymarket.impl.fasttrading.PolymarketFastTradingActivationComponent
import com.tangem.features.polymarket.impl.fasttrading.PolymarketOnboardingFastTradingHandover
import com.tangem.features.polymarket.impl.fasttrading.PolymarketPresence
import com.tangem.features.polymarket.impl.fasttrading.PolymarketPresentedWallets
import com.tangem.features.polymarket.impl.navigation.PolymarketRoute
import com.tangem.test.core.ProvideTestModels
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import org.junit.jupiter.params.ParameterizedTest

@OptIn(ExperimentalCoroutinesApi::class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class PolymarketModelTest {

    private val featureToggles: PolymarketFeatureToggles = mockk()
    private val observeOutcome: ObservePolymarketSessionKeyOutcomeUseCase = mockk()
    private val acknowledgeOutcome: AcknowledgePolymarketSessionKeyOutcomeUseCase = mockk()
    private val observeOperation: ObservePolymarketSessionKeyOperationUseCase = mockk()
    private val observeFastTrading: ObservePolymarketFastTradingUseCase = mockk()
    private val startSessionKeyOperation: StartPolymarketSessionKeyOperationUseCase = mockk()
    private val analyticsWalletContext: PredictionsAnalyticsWalletContext = mockk(relaxed = true)
    private val router: Router = mockk(relaxed = true)
    private val messageSender: UiMessageSender = mockk(relaxed = true)
    private val fastTrading = MutableStateFlow(fastTradingState(deviceState = PolymarketSessionKeyDeviceState.OfferEnable))
    private var onboardingFastTrading = PolymarketOnboardingFastTradingHandover(startSessionKeyOperation)
    private var presentedWallets = PolymarketPresentedWallets()
    private val outcomes = mapOf(
        USER_WALLET_ID to MutableStateFlow<PolymarketSessionKeyOperationOutcome?>(null),
        OTHER_WALLET_ID to MutableStateFlow<PolymarketSessionKeyOperationOutcome?>(null),
    )
    private val operations = mapOf(
        USER_WALLET_ID to MutableStateFlow<PolymarketSessionKeyOperation?>(null),
        OTHER_WALLET_ID to MutableStateFlow<PolymarketSessionKeyOperation?>(null),
    )
    private var model: PolymarketModel? = null

    @BeforeEach
    fun setup() {
        clearMocks(
            featureToggles,
            observeOutcome,
            acknowledgeOutcome,
            observeOperation,
            analyticsWalletContext,
            observeFastTrading,
            startSessionKeyOperation,
            router,
            messageSender,
        )
        every { featureToggles.isPolymarketFastOrdersEnabled } returns true
        fastTrading.value = fastTradingState(deviceState = PolymarketSessionKeyDeviceState.OfferEnable)
        every { observeFastTrading(any()) } returns fastTrading
        onboardingFastTrading = PolymarketOnboardingFastTradingHandover(startSessionKeyOperation)
        presentedWallets = PolymarketPresentedWallets()
        outcomes.forEach { (walletId, finished) ->
            finished.value = null
            every { observeOutcome(walletId) } returns finished
            every { acknowledgeOutcome(walletId, any()) } answers {
                val isAcknowledged = finished.value?.id == secondArg<Long>()
                if (isAcknowledged) finished.value = null
                isAcknowledged
            }
        }
        operations.forEach { (walletId, running) ->
            running.value = null
            every { observeOperation(walletId) } returns running
        }
    }

    @AfterEach
    fun destroyModel() {
        model?.onDestroy()
    }

    @Test
    fun `GIVEN visible host with a settled wallet WHEN created THEN the wallet is presented and shown`() = runTest {
        // Act
        createVisibleModel(USER_WALLET_ID)

        // Assert
        assertThat(presentedWallets.presence.first())
            .isEqualTo(PolymarketPresence(userWalletId = USER_WALLET_ID, isShown = true))
    }

    @Test
    fun `GIVEN visible host WHEN it is stopped THEN the wallet stays presented but not shown`() = runTest {
        // Arrange
        val model = createVisibleModel(USER_WALLET_ID)

        // Act
        model.onVisibilityChanged(isVisible = false)
        advanceUntilIdle()

        // Assert
        assertThat(presentedWallets.presence.first())
            .isEqualTo(PolymarketPresence(userWalletId = USER_WALLET_ID, isShown = false))
    }

    @Test
    fun `GIVEN visible host without a settled wallet WHEN created THEN nothing is presented or shown`() = runTest {
        // Arrange
        val model = createModel()

        // Act
        model.onVisibilityChanged(isVisible = true)
        advanceUntilIdle()

        // Assert
        assertThat(presentedWallets.presence.first())
            .isEqualTo(PolymarketPresence(userWalletId = null, isShown = false))
    }

    @Test
    fun `GIVEN presented host WHEN it is destroyed THEN the wallet is no longer presented`() = runTest {
        // Arrange
        val model = createVisibleModel(USER_WALLET_ID)

        // Act
        model.onDestroy()
        this@PolymarketModelTest.model = null

        // Assert
        assertThat(presentedWallets.presence.first())
            .isEqualTo(PolymarketPresence(userWalletId = null, isShown = false))
    }

    @Test
    fun `GIVEN visible host WHEN failed outcome arrives THEN toast is sent and outcome acknowledged`() =
        runTest {
            // Arrange
            createVisibleModel(USER_WALLET_ID)
            val message = slot<SnackbarMessage>()
            every { messageSender.send(capture(message)) } returns Unit

            // Act
            finish(USER_WALLET_ID, REVOKE_FAILED)

            // Assert
            verify(exactly = 1) { messageSender.send(any()) }
            assertThat(message.captured.message)
                .isEqualTo(resourceReference(R.string.prediction_session_key_toast_revocation_failed))
            verify(exactly = 1) { acknowledgeOutcome(USER_WALLET_ID, REVOKE_FAILED.id) }
        }

    @Test
    fun `GIVEN outcome acknowledged elsewhere first WHEN host sees it THEN nothing is sent`() = runTest {
        // Arrange
        createVisibleModel(USER_WALLET_ID)
        every { acknowledgeOutcome(USER_WALLET_ID, REVOKE_FAILED.id) } returns false

        // Act
        finish(USER_WALLET_ID, REVOKE_FAILED)

        // Assert
        verify(exactly = 0) { messageSender.send(any()) }
    }

    @Test
    fun `GIVEN outcome without toast WHEN it arrives THEN nothing is sent and outcome acknowledged`() = runTest {
        // Arrange
        createVisibleModel(USER_WALLET_ID)

        // Act
        finish(USER_WALLET_ID, ACTIVATE_CANCELLED)

        // Assert
        verify(exactly = 0) { messageSender.send(any()) }
        verify(exactly = 1) { acknowledgeOutcome(USER_WALLET_ID, ACTIVATE_CANCELLED.id) }
    }

    @Test
    fun `GIVEN outcome finished before wallet is settled WHEN wallet becomes settled THEN toast is sent once`() =
        runTest {
            // Arrange
            finish(USER_WALLET_ID, REVOKE_FAILED)
            val model = createModel()
            model.onVisibilityChanged(isVisible = true)
            advanceUntilIdle()

            // Act
            model.onSettledWalletChanged(USER_WALLET_ID)
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { messageSender.send(any()) }
            verify(exactly = 1) { acknowledgeOutcome(USER_WALLET_ID, REVOKE_FAILED.id) }
        }

    @Test
    fun `GIVEN host not visible WHEN outcome arrives THEN nothing is sent or acknowledged`() = runTest {
        // Arrange
        val model = createModel()
        model.onSettledWalletChanged(USER_WALLET_ID)
        advanceUntilIdle()

        // Act
        finish(USER_WALLET_ID, REVOKE_FAILED)

        // Assert
        verify(exactly = 0) { messageSender.send(any()) }
        verify(exactly = 0) { acknowledgeOutcome(any(), any()) }
    }

    @Test
    fun `GIVEN outcome waiting while host not visible WHEN host becomes visible THEN toast is sent once`() =
        runTest {
            // Arrange
            val model = createModel()
            model.onSettledWalletChanged(USER_WALLET_ID)
            finish(USER_WALLET_ID, REVOKE_FAILED)

            // Act
            model.onVisibilityChanged(isVisible = true)
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { messageSender.send(any()) }
            verify(exactly = 1) { acknowledgeOutcome(USER_WALLET_ID, REVOKE_FAILED.id) }
        }

    @Test
    fun `GIVEN visible host WHEN it is stopped and outcome arrives THEN nothing is sent or acknowledged`() =
        runTest {
            // Arrange
            val model = createVisibleModel(USER_WALLET_ID)

            // Act
            model.onVisibilityChanged(isVisible = false)
            advanceUntilIdle()
            finish(USER_WALLET_ID, REVOKE_FAILED)

            // Assert
            verify(exactly = 0) { messageSender.send(any()) }
            verify(exactly = 0) { acknowledgeOutcome(any(), any()) }
        }

    @Test
    fun `GIVEN settled wallet WHEN the wallet is no longer settled THEN later outcomes are not toasted`() =
        runTest {
            // Arrange
            val model = createVisibleModel(USER_WALLET_ID)

            // Act
            model.onSettledWalletChanged(null)
            advanceUntilIdle()
            finish(USER_WALLET_ID, REVOKE_FAILED)

            // Assert
            verify(exactly = 0) { messageSender.send(any()) }
            verify(exactly = 0) { acknowledgeOutcome(any(), any()) }
        }

    @Test
    fun `GIVEN settled wallet WHEN another wallet becomes settled THEN only the new wallet outcomes are toasted`() =
        runTest {
            // Arrange
            val model = createVisibleModel(USER_WALLET_ID)

            // Act
            model.onSettledWalletChanged(OTHER_WALLET_ID)
            advanceUntilIdle()
            finish(USER_WALLET_ID, REVOKE_FAILED)
            finish(OTHER_WALLET_ID, OTHER_REVOKE_FAILED)

            // Assert
            verify(exactly = 1) { messageSender.send(any()) }
            verify(exactly = 0) { acknowledgeOutcome(USER_WALLET_ID, any()) }
            verify(exactly = 1) { acknowledgeOutcome(OTHER_WALLET_ID, OTHER_REVOKE_FAILED.id) }
        }

    @Test
    fun `GIVEN toggle off WHEN outcome arrives THEN nothing is observed sent or acknowledged`() = runTest {
        // Arrange
        every { featureToggles.isPolymarketFastOrdersEnabled } returns false
        createVisibleModel(USER_WALLET_ID)

        // Act
        finish(USER_WALLET_ID, REVOKE_FAILED)

        // Assert
        verify(exactly = 0) { observeOutcome(any()) }
        verify(exactly = 0) { observeOperation(any()) }
        verify(exactly = 0) { messageSender.send(any()) }
        verify(exactly = 0) { acknowledgeOutcome(any(), any()) }
    }

    @Test
    fun `GIVEN no settled wallet WHEN host becomes visible THEN outcomes are not observed`() = runTest {
        // Arrange
        val model = createModel()

        // Act
        model.onVisibilityChanged(isVisible = true)
        advanceUntilIdle()

        // Assert
        verify(exactly = 0) { observeOutcome(any()) }
    }

    @Test
    fun `GIVEN visible host WHEN revocation leaves signing THEN revoking toast is sent`() = runTest {
        // Arrange
        createVisibleModel(USER_WALLET_ID)
        val message = slot<SnackbarMessage>()
        every { messageSender.send(capture(message)) } returns Unit

        // Act
        run(USER_WALLET_ID, revocation(PolymarketSessionKeyOperationStage.SIGNING))
        run(USER_WALLET_ID, revocation(PolymarketSessionKeyOperationStage.REVOKING))

        // Assert
        verify(exactly = 1) { messageSender.send(any()) }
        assertThat(message.captured.message)
            .isEqualTo(resourceReference(R.string.prediction_session_key_toast_revoking))
    }

    @Test
    fun `GIVEN visible host WHEN revocation ends at signing THEN nothing is sent`() = runTest {
        // Arrange
        createVisibleModel(USER_WALLET_ID)

        // Act
        run(USER_WALLET_ID, revocation(PolymarketSessionKeyOperationStage.SIGNING))
        run(USER_WALLET_ID, null)

        // Assert
        verify(exactly = 0) { messageSender.send(any()) }
    }

    @Test
    fun `GIVEN visible host WHEN revocation passes several stages after signing THEN revoking toast is sent once`() =
        runTest {
            // Arrange
            createVisibleModel(USER_WALLET_ID)

            // Act
            run(USER_WALLET_ID, revocation(PolymarketSessionKeyOperationStage.SIGNING))
            run(USER_WALLET_ID, revocation(PolymarketSessionKeyOperationStage.REVOKING))
            run(USER_WALLET_ID, revocation(PolymarketSessionKeyOperationStage.REVOKED))

            // Assert
            verify(exactly = 1) { messageSender.send(any()) }
        }

    @Test
    fun `GIVEN revocation already revoked WHEN host first sees it THEN nothing is sent`() = runTest {
        // Arrange
        createVisibleModel(USER_WALLET_ID)

        // Act
        run(USER_WALLET_ID, revocation(PolymarketSessionKeyOperationStage.REVOKED))

        // Assert
        verify(exactly = 0) { messageSender.send(any()) }
    }

    @Test
    fun `GIVEN visible host WHEN extension leaves signing THEN extension in progress toast is sent once`() = runTest {
        // Arrange
        createVisibleModel(USER_WALLET_ID)
        val message = slot<SnackbarMessage>()
        every { messageSender.send(capture(message)) } returns Unit

        // Act
        run(USER_WALLET_ID, EXTEND.copy(stage = PolymarketSessionKeyOperationStage.SIGNING))
        run(USER_WALLET_ID, EXTEND.copy(stage = PolymarketSessionKeyOperationStage.REVOKING))
        run(USER_WALLET_ID, EXTEND.copy(stage = PolymarketSessionKeyOperationStage.AUTHORIZING))

        // Assert
        verify(exactly = 1) { messageSender.send(any()) }
        assertThat(message.captured.message)
            .isEqualTo(resourceReference(R.string.prediction_session_key_toast_extension_in_progress))
    }

    @Test
    fun `GIVEN two revocations WHEN each leaves signing THEN each is toasted`() = runTest {
        // Arrange
        createVisibleModel(USER_WALLET_ID)

        // Act
        run(USER_WALLET_ID, revocation(PolymarketSessionKeyOperationStage.REVOKING))
        run(USER_WALLET_ID, null)
        run(USER_WALLET_ID, revocation(PolymarketSessionKeyOperationStage.REVOKING).copy(id = 9L))

        // Assert
        verify(exactly = 2) { messageSender.send(any()) }
    }

    @Test
    fun `GIVEN visible host WHEN activation leaves signing THEN activation in progress toast is sent once`() = runTest {
        // Arrange
        createVisibleModel(USER_WALLET_ID)
        val message = slot<SnackbarMessage>()
        every { messageSender.send(capture(message)) } returns Unit

        // Act
        run(USER_WALLET_ID, activation(PolymarketSessionKeyOperationStage.SIGNING))
        run(USER_WALLET_ID, activation(PolymarketSessionKeyOperationStage.AUTHORIZING))
        run(USER_WALLET_ID, activation(PolymarketSessionKeyOperationStage.CHECKING_READINESS))

        // Assert
        verify(exactly = 1) { messageSender.send(any()) }
        assertThat(message.captured.message)
            .isEqualTo(resourceReference(R.string.prediction_session_key_toast_activation_in_progress))
    }

    @Test
    fun `GIVEN visible host WHEN activation is cancelled at signing THEN nothing is sent`() = runTest {
        // Arrange
        createVisibleModel(USER_WALLET_ID)

        // Act
        run(USER_WALLET_ID, activation(PolymarketSessionKeyOperationStage.SIGNING))
        run(USER_WALLET_ID, null)
        finish(USER_WALLET_ID, ACTIVATE_CANCELLED)

        // Assert
        verify(exactly = 0) { messageSender.send(any()) }
        verify(exactly = 1) { acknowledgeOutcome(USER_WALLET_ID, ACTIVATE_CANCELLED.id) }
    }

    @Test
    fun `GIVEN visible host WHEN activation fails THEN activation failed toast is sent`() = runTest {
        // Arrange
        createVisibleModel(USER_WALLET_ID)
        val messages = mutableListOf<SnackbarMessage>()
        every { messageSender.send(capture(messages)) } returns Unit

        // Act
        run(USER_WALLET_ID, activation(PolymarketSessionKeyOperationStage.AUTHORIZING))
        run(USER_WALLET_ID, null)
        finish(USER_WALLET_ID, activateFailed(PolymarketSessionKeyLifecycleError.StaleSignature(cause = null)))

        // Assert
        assertThat(messages.map { it.message }).containsExactly(
            resourceReference(R.string.prediction_session_key_toast_activation_in_progress),
            resourceReference(R.string.prediction_session_key_toast_activation_failed),
        ).inOrder()
    }

    @Test
    fun `GIVEN visible host WHEN activation ends unsettled THEN no failure toast is sent`() = runTest {
        // Arrange
        createVisibleModel(USER_WALLET_ID)
        val outcome = activateFailed(PolymarketSessionKeyLifecycleError.Unsettled(sessionKey = mockk()))

        // Act
        finish(USER_WALLET_ID, outcome)

        // Assert
        verify(exactly = 0) { messageSender.send(any()) }
        verify(exactly = 1) { acknowledgeOutcome(USER_WALLET_ID, outcome.id) }
    }

    @Test
    fun `GIVEN visible host WHEN an activation signed at onboarding is being sent THEN nothing is toasted`() =
        runTest {
            // Arrange
            createVisibleModel(USER_WALLET_ID)

            // Act
            run(USER_WALLET_ID, SENDING_SIGNED)

            // Assert
            verify(exactly = 0) { messageSender.send(any()) }
        }

    @Test
    fun `GIVEN visible host WHEN an activation signed at onboarding fails THEN the failure modal offers to activate`() =
        runTest {
            // Arrange
            createVisibleModel(USER_WALLET_ID)
            val outcome = signedActivationFailed(PolymarketSessionKeyLifecycleError.StaleSignature(cause = null))

            // Act
            finish(USER_WALLET_ID, outcome)
            val modal = sentModal()
            modal.buttons.first().onClick(TangemModalActionScope {})

            // Assert
            assertThat(modal.content).isEqualTo(
                TangemModalContentUM.Status(
                    variant = TangemModalStatus.Variant.Warning,
                    title = resourceReference(R.string.prediction_session_key_onboarding_failed_title),
                    description = resourceReference(R.string.prediction_session_key_onboarding_failed_text),
                ),
            )
            assertThat(modal.buttons.map { it.text }).containsExactly(
                resourceReference(R.string.prediction_session_key_activate_session_key),
                resourceReference(R.string.common_close),
            ).inOrder()
            verify(exactly = 1) {
                router.push(
                    PolymarketRoute.FastTradingActivation(
                        userWalletId = USER_WALLET_ID,
                        action = PolymarketFastTradingActivationComponent.Action.Activate,
                    ),
                )
            }
            verify(exactly = 1) { acknowledgeOutcome(USER_WALLET_ID, outcome.id) }
        }

    @Test
    fun `GIVEN visible host WHEN an activation signed at onboarding ends unsettled THEN nothing is reported`() =
        runTest {
            // Arrange
            createVisibleModel(USER_WALLET_ID)

            // Act
            finish(USER_WALLET_ID, signedActivationFailed(PolymarketSessionKeyLifecycleError.Unsettled(mockk())))

            // Assert
            verify(exactly = 0) { messageSender.send(any()) }
        }

    @Test
    fun `GIVEN fast trading failed at onboarding while the host was hidden WHEN it shows THEN the modal is sent once`() =
        runTest {
            // Arrange
            val model = createModel()
            model.onSettledWalletChanged(USER_WALLET_ID)
            model.onMainWalletChanged(USER_WALLET_ID)
            onboardingFastTrading.accept(USER_WALLET_ID, PolymarketOnboardingFastTrading.NotEnabled)
            advanceUntilIdle()

            // Act
            model.onVisibilityChanged(isVisible = true)
            advanceUntilIdle()
            model.onVisibilityChanged(isVisible = false)
            model.onVisibilityChanged(isVisible = true)
            advanceUntilIdle()

            // Assert
            sentModal()
        }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN fast trading failed at onboarding WHEN it works or is on its way THEN no modal is sent`(
        state: PolymarketFastTradingState,
    ) = runTest {
        // Arrange
        fastTrading.value = state
        createVisibleModel(USER_WALLET_ID)

        // Act
        onboardingFastTrading.accept(USER_WALLET_ID, PolymarketOnboardingFastTrading.NotEnabled)
        advanceUntilIdle()

        // Assert
        verify(exactly = 0) { messageSender.send(any()) }
        assertThat(onboardingFastTrading.observeFailure(USER_WALLET_ID).first()).isFalse()
    }

    private fun provideTestModels() = listOf(
        fastTradingState(deviceState = PolymarketSessionKeyDeviceState.Active(sessionKey = mockk(), isRenewDue = false)),
        fastTradingState(deviceState = PolymarketSessionKeyDeviceState.Disabled(sessionKey = mockk(), isRenewDue = false)),
        fastTradingState(deviceState = PolymarketSessionKeyDeviceState.Enabling(sessionKey = mockk())),
    )

    @Test
    fun `GIVEN fast trading failed at onboarding WHEN main is not the screen shown THEN the modal waits for main`() =
        runTest {
            // Arrange
            val model = createModel()
            model.onVisibilityChanged(isVisible = true)
            model.onSettledWalletChanged(USER_WALLET_ID)
            onboardingFastTrading.accept(USER_WALLET_ID, PolymarketOnboardingFastTrading.NotEnabled)
            advanceUntilIdle()
            val isReportedAtTheGate = !onboardingFastTrading.observeFailure(USER_WALLET_ID).first()

            // Act
            model.onMainWalletChanged(USER_WALLET_ID)
            advanceUntilIdle()

            // Assert
            assertThat(isReportedAtTheGate).isFalse()
            sentModal()
        }

    @Test
    fun `GIVEN the host is hidden while fast trading is checked WHEN it shows again THEN the modal is sent once`() =
        runTest {
            // Arrange
            every { observeFastTrading(USER_WALLET_ID) } returns flow { awaitCancellation() }
            val model = createVisibleModel(USER_WALLET_ID)
            onboardingFastTrading.accept(USER_WALLET_ID, PolymarketOnboardingFastTrading.NotEnabled)
            runCurrent()
            model.onVisibilityChanged(isVisible = false)
            advanceUntilIdle()
            val isKeptWhileHidden = onboardingFastTrading.observeFailure(USER_WALLET_ID).first()
            every { observeFastTrading(USER_WALLET_ID) } returns fastTrading

            // Act
            model.onVisibilityChanged(isVisible = true)
            advanceUntilIdle()

            // Assert
            assertThat(isKeptWhileHidden).isTrue()
            sentModal()
        }

    @Test
    fun `GIVEN the host is hidden as the check of fast trading ends WHEN it shows again THEN the modal is sent once`() =
        runTest {
            // Arrange
            val overview = MutableStateFlow<PolymarketFastTradingState?>(null)
            every { observeFastTrading(USER_WALLET_ID) } returns overview.filterNotNull()
            val model = createVisibleModel(USER_WALLET_ID)
            onboardingFastTrading.accept(USER_WALLET_ID, PolymarketOnboardingFastTrading.NotEnabled)
            runCurrent()
            overview.value = fastTradingState(deviceState = PolymarketSessionKeyDeviceState.OfferEnable)
            model.onVisibilityChanged(isVisible = false)
            advanceUntilIdle()
            val isKeptWhileHidden = onboardingFastTrading.observeFailure(USER_WALLET_ID).first()
            val sentWhileHidden = sentMessages()

            // Act
            model.onVisibilityChanged(isVisible = true)
            advanceUntilIdle()

            // Assert
            assertThat(isKeptWhileHidden).isTrue()
            assertThat(sentWhileHidden).isEmpty()
            sentModal()
        }

    @Test
    fun `GIVEN an operation starts while the overview is read WHEN fast trading failed THEN the failure waits`() =
        runTest {
            // Arrange
            every { observeFastTrading(USER_WALLET_ID) } returns flow { awaitCancellation() }
            createVisibleModel(USER_WALLET_ID)
            onboardingFastTrading.accept(USER_WALLET_ID, PolymarketOnboardingFastTrading.NotEnabled)
            runCurrent()

            // Act
            run(USER_WALLET_ID, EXTEND)

            // Assert
            verify(exactly = 0) { messageSender.send(any()) }
            assertThat(onboardingFastTrading.observeFailure(USER_WALLET_ID).first()).isTrue()
        }

    @Test
    fun `GIVEN a revocation is running WHEN it ends without an authorized key THEN main offers activation once`() =
        runTest {
            // Arrange
            createVisibleModel(USER_WALLET_ID)
            run(USER_WALLET_ID, revocation(PolymarketSessionKeyOperationStage.SIGNING))
            onboardingFastTrading.reportFailure(USER_WALLET_ID)
            advanceUntilIdle()
            assertThat(sentMessages()).isEmpty()
            assertThat(onboardingFastTrading.observeFailure(USER_WALLET_ID).first()).isTrue()

            // Act
            run(USER_WALLET_ID, null)

            // Assert
            sentModal()
            assertThat(onboardingFastTrading.observeFailure(USER_WALLET_ID).first()).isFalse()
        }

    @Test
    fun `GIVEN the current key is being revoked remotely WHEN it is revoked THEN main offers activation`() = runTest {
        // Arrange
        fastTrading.value = fastTradingState(PolymarketSessionKeyDeviceState.Revoking(mockk()))
        createVisibleModel(USER_WALLET_ID)
        onboardingFastTrading.reportFailure(USER_WALLET_ID)
        advanceUntilIdle()
        assertThat(sentMessages()).isEmpty()
        assertThat(onboardingFastTrading.observeFailure(USER_WALLET_ID).first()).isTrue()

        // Act
        fastTrading.value = fastTradingState(PolymarketSessionKeyDeviceState.OfferEnable)
        advanceUntilIdle()

        // Assert
        sentModal()
    }

    @Test
    fun `GIVEN a previous key is settling WHEN the current key becomes active THEN main clears the failure silently`() =
        runTest {
            // Arrange
            fastTrading.value = fastTradingState(PolymarketSessionKeyDeviceState.WaitingForPrevious(mockk()))
            createVisibleModel(USER_WALLET_ID)
            onboardingFastTrading.reportFailure(USER_WALLET_ID)
            advanceUntilIdle()
            assertThat(onboardingFastTrading.observeFailure(USER_WALLET_ID).first()).isTrue()

            // Act
            fastTrading.value = fastTradingState(PolymarketSessionKeyDeviceState.Active(mockk(), isRenewDue = false))
            advanceUntilIdle()

            // Assert
            assertThat(sentMessages()).isEmpty()
            assertThat(onboardingFastTrading.observeFailure(USER_WALLET_ID).first()).isFalse()
        }

    @Test
    fun `GIVEN fast trading failed at onboarding WHEN its state cannot be read THEN the modal is sent`() = runTest {
        // Arrange
        every { observeFastTrading(USER_WALLET_ID) } returns flow { awaitCancellation() }
        createVisibleModel(USER_WALLET_ID)

        // Act
        onboardingFastTrading.accept(USER_WALLET_ID, PolymarketOnboardingFastTrading.NotEnabled)
        advanceUntilIdle()

        // Assert
        sentModal()
    }

    @Test
    fun `GIVEN toggle off WHEN fast trading failed at onboarding THEN nothing is sent`() = runTest {
        // Arrange
        every { featureToggles.isPolymarketFastOrdersEnabled } returns false
        createVisibleModel(USER_WALLET_ID)

        // Act
        onboardingFastTrading.accept(USER_WALLET_ID, PolymarketOnboardingFastTrading.NotEnabled)
        advanceUntilIdle()

        // Assert
        verify(exactly = 0) { messageSender.send(any()) }
    }

    private fun sentMessages(): List<UiMessage> {
        val sent = mutableListOf<UiMessage>()
        verify(atLeast = 0) { messageSender.send(capture(sent)) }
        return sent
    }

    private fun sentModal(): MessageModalUM {
        val sent = slot<UiMessage>()
        verify(exactly = 1) { messageSender.send(capture(sent)) }
        return (sent.captured as ModalMessage).messageModalUM
    }

    private fun TestScope.run(walletId: UserWalletId, operation: PolymarketSessionKeyOperation?) {
        operations.getValue(walletId).value = operation
        advanceUntilIdle()
    }

    private fun TestScope.finish(walletId: UserWalletId, outcome: PolymarketSessionKeyOperationOutcome) {
        outcomes.getValue(walletId).value = outcome
        advanceUntilIdle()
    }

    private fun TestScope.createVisibleModel(walletId: UserWalletId): PolymarketModel {
        val model = createModel()
        model.onVisibilityChanged(isVisible = true)
        model.onSettledWalletChanged(walletId)
        model.onMainWalletChanged(walletId)
        advanceUntilIdle()
        return model
    }

    @Test
    fun `GIVEN model WHEN activateWalletContext and onDestroy THEN activates and restores analytics wallet context`() =
        runTest {
            // Arrange
            val model = createModel()

            // Act
            model.activateWalletContext(USER_WALLET_ID)
            model.onDestroy()

            // Assert
            verify(exactly = 1) { analyticsWalletContext.activate(USER_WALLET_ID) }
            verify(exactly = 1) { analyticsWalletContext.restore() }
        }

    @Test
    fun `GIVEN entry source params WHEN consume called twice THEN returns source once and Other afterwards`() =
        runTest {
            // Arrange
            val model = createModel(entrySource = PolymarketEntrySource.DEEPLINK)

            // Act
            val first = model.consume()
            val second = model.consume()

            // Assert
            assertThat(first).isEqualTo(PredictionsAnalytics.EntrySource.Deeplink)
            assertThat(second).isEqualTo(PredictionsAnalytics.EntrySource.Other)
            model.onDestroy()
        }

    @Test
    fun `GIVEN default params WHEN consume called THEN returns Other`() = runTest {
        // Arrange
        val model = createModel()

        // Act
        val actual = model.consume()

        // Assert
        assertThat(actual).isEqualTo(PredictionsAnalytics.EntrySource.Other)
        model.onDestroy()
    }

    @Test
    fun `GIVEN consumed source WHEN setNext Onboarding THEN next consume returns Onboarding once and Other afterwards`() =
        runTest {
            // Arrange
            val model = createModel(entrySource = PolymarketEntrySource.ALL_SERVICES)
            assertThat(model.consume()).isEqualTo(PredictionsAnalytics.EntrySource.AllServices)

            // Act
            model.setNext(PredictionsAnalytics.EntrySource.Onboarding)
            val afterOnboarding = model.consume()
            val afterConsumed = model.consume()

            // Assert
            assertThat(afterOnboarding).isEqualTo(PredictionsAnalytics.EntrySource.Onboarding)
            assertThat(afterConsumed).isEqualTo(PredictionsAnalytics.EntrySource.Other)
            model.onDestroy()
        }

    @Test
    fun `GIVEN no welcome-first source WHEN model created THEN the stack starts at the wallet entry`() = runTest {
        // Act
        val model = createModel()

        // Assert
        assertThat(model.initialRoute).isEqualTo(PolymarketRoute.Entry)
        model.onDestroy()
    }

    @Test
    fun `GIVEN a welcome-first source WHEN model created THEN the stack starts at the wallet-less Welcome`() =
        runTest {
            // Act
            val model = createModel(welcomeFirstSource = AnalyticsParam.ScreensSources.AllServices)

            // Assert
            assertThat(model.initialRoute)
                .isEqualTo(PolymarketRoute.Welcome(source = AnalyticsParam.ScreensSources.AllServices))
            model.onDestroy()
        }

    private fun TestScope.createModel(
        entrySource: PolymarketEntrySource = PolymarketEntrySource.OTHER,
        welcomeFirstSource: AnalyticsParam.ScreensSources? = null,
    ) = PolymarketModel(
        paramsContainer = MutableParamsContainer(
            PolymarketComponent.Params(
                userWalletId = null,
                entrySource = entrySource,
                welcomeFirstSource = welcomeFirstSource,
            ),
        ),
        featureToggles = featureToggles,
        observeSessionKeyOutcome = observeOutcome,
        acknowledgeSessionKeyOutcome = acknowledgeOutcome,
        observeSessionKeyOperation = observeOperation,
        observeFastTrading = observeFastTrading,
        onboardingFastTrading = onboardingFastTrading,
        presentedWallets = presentedWallets,
        analyticsWalletContext = analyticsWalletContext,
        router = router,
        messageSender = messageSender,
        dispatchers = createTestingCoroutineDispatcherProvider(),
    ).also { model = it }

    private companion object {
        val USER_WALLET_ID = UserWalletId("011")
        val OTHER_WALLET_ID = UserWalletId("022")
        val REVOKE_FAILED = revokeFailed(id = 5L)
        val OTHER_REVOKE_FAILED = revokeFailed(id = 7L)
        val ACTIVATE_CANCELLED = PolymarketSessionKeyOperationOutcome(
            id = 6L,
            request = PolymarketSessionKeyOperationRequest.Activate,
            result = PolymarketSessionKeyOperationFailure(
                error = PolymarketSessionKeyLifecycleError.Failed(
                    PolymarketSessionKeyError.SigningFailed(PolymarketSigningError.UserCancelled),
                ),
                isAfterRevocation = false,
            ).left(),
        )

        val EXTEND = PolymarketSessionKeyOperation(
            id = 8L,
            request = PolymarketSessionKeyOperationRequest.Extend,
            targetAddress = "0x1",
            stage = PolymarketSessionKeyOperationStage.SIGNING,
        )

        val SENDING_SIGNED = PolymarketSessionKeyOperation(
            id = 12L,
            request = PolymarketSessionKeyOperationRequest.ActivateSigned(mockk(relaxed = true)),
            targetAddress = "0x1",
            stage = PolymarketSessionKeyOperationStage.AUTHORIZING,
        )

        fun signedActivationFailed(error: PolymarketSessionKeyLifecycleError) = PolymarketSessionKeyOperationOutcome(
            id = 13L,
            request = SENDING_SIGNED.request,
            result = PolymarketSessionKeyOperationFailure(error = error, isAfterRevocation = false).left(),
        )

        fun fastTradingState(deviceState: PolymarketSessionKeyDeviceState) = PolymarketFastTradingState(
            overview = mockk<PolymarketSessionKeyOverview> {
                every { assessment.deviceState } returns deviceState
            }.right(),
            operation = null,
            finished = null,
        )

        fun activation(stage: PolymarketSessionKeyOperationStage) = PolymarketSessionKeyOperation(
            id = 10L,
            request = PolymarketSessionKeyOperationRequest.Activate,
            targetAddress = null,
            stage = stage,
        )

        fun activateFailed(error: PolymarketSessionKeyLifecycleError) = PolymarketSessionKeyOperationOutcome(
            id = 11L,
            request = PolymarketSessionKeyOperationRequest.Activate,
            result = PolymarketSessionKeyOperationFailure(error = error, isAfterRevocation = false).left(),
        )

        fun revocation(stage: PolymarketSessionKeyOperationStage) = PolymarketSessionKeyOperation(
            id = 4L,
            request = PolymarketSessionKeyOperationRequest.Revoke(sessionKeyAddress = "0x1"),
            targetAddress = "0x1",
            stage = stage,
        )

        fun revokeFailed(id: Long) = PolymarketSessionKeyOperationOutcome(
            id = id,
            request = PolymarketSessionKeyOperationRequest.Revoke(sessionKeyAddress = "0x1"),
            result = PolymarketSessionKeyOperationFailure(
                error = PolymarketSessionKeyLifecycleError.RevocationFailed(sessionKey = mockk()),
                isAfterRevocation = false,
            ).left(),
        )
    }
}