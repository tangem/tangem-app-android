package com.tangem.features.polymarket.impl.positionresult.model

import arrow.core.left
import arrow.core.nonEmptyListOf
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.DialogMessage
import com.tangem.domain.balancehiding.GetBalanceHidingSettingsUseCase
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.PolymarketDepositWalletLock
import com.tangem.domain.polymarket.flow.PredictionPositionsUpdateEmitter
import com.tangem.domain.polymarket.interactor.PredictionClaimFailure
import com.tangem.domain.polymarket.interactor.SubmitPredictionClaimInteractor
import com.tangem.domain.polymarket.model.PolymarketAddresses
import com.tangem.domain.polymarket.model.PolymarketApprovalCall
import com.tangem.domain.polymarket.model.PolymarketPositionResult
import com.tangem.domain.polymarket.model.PolymarketRedeemError
import com.tangem.domain.polymarket.model.PolymarketResolutionStatus
import com.tangem.domain.polymarket.model.PolymarketSigningError
import com.tangem.domain.polymarket.model.PredictionClaimBatch
import com.tangem.domain.polymarket.model.PredictionClaimReceipt
import com.tangem.domain.polymarket.model.PredictionClaimState
import com.tangem.domain.polymarket.usecase.DerivePolymarketAddressesUseCase
import com.tangem.domain.wallets.registration.WalletDeviceLinkRepository
import com.tangem.domain.wallets.usecase.EnsureWalletLinkedUseCase
import com.tangem.domain.wallets.usecase.EnsureWalletLinkedUseCase.Result
import com.tangem.domain.wallets.usecase.GetUserWalletUseCase
import com.tangem.features.polymarket.impl.common.walletlink.PolymarketWalletLinkDeclines
import com.tangem.features.polymarket.impl.common.walletlink.PolymarketWalletLinkRetry
import com.tangem.features.polymarket.impl.positionresult.PolymarketPositionResultComponent
import com.tangem.features.polymarket.impl.positionresult.ui.state.PolymarketPositionResultUM
import com.tangem.features.polymarket.impl.positions.model.createPolymarketPosition
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import io.mockk.coEvery
import com.tangem.domain.polymarket.redeem.PredictionRedeemCallValidator
import com.tangem.domain.polymarket.model.PolymarketMarketVersion
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
internal class PolymarketPositionResultModelTest {

    private val claimInteractor: SubmitPredictionClaimInteractor = mockk()
    private val deriveAddresses: DerivePolymarketAddressesUseCase = mockk()
    private val positionsUpdateEmitter: PredictionPositionsUpdateEmitter = mockk(relaxed = true)
    private val messageSender: UiMessageSender = mockk(relaxed = true)
    private val router: Router = mockk(relaxed = true)
    private val isBalanceHidden = MutableStateFlow(false)
    private val getBalanceHidingSettingsUseCase: GetBalanceHidingSettingsUseCase = mockk {
        every { isBalanceHidden() } returns this@PolymarketPositionResultModelTest.isBalanceHidden
    }
    private val userWallet: UserWallet = mockk()
    private val getUserWalletUseCase: GetUserWalletUseCase = mockk {
        every { this@mockk(WALLET) } returns userWallet.right()
    }
    private val walletDeviceLinkRepository: WalletDeviceLinkRepository = mockk {
        coEvery { forgetLink(any()) } returns Unit.right()
    }
    private val ensureWalletLinkedUseCase: EnsureWalletLinkedUseCase = mockk()
    private val addresses: PolymarketAddresses = mockk {
        every { ownerAddress } returns OWNER
        every { depositWalletAddress } returns DEPOSIT_WALLET
    }
    private var model: PolymarketPositionResultModel? = null

    @AfterEach
    fun tearDown() {
        model?.onDestroy()
    }

    @Test
    fun `GIVEN balances shown WHEN the user hides them THEN the result is marked hidden`() = runTest {
        // Arrange
        val model = createModel()
        runCurrent()
        val wasHidden = model.uiState.value.isBalanceHidden

        // Act
        isBalanceHidden.value = true
        runCurrent()

        // Assert
        assertThat(wasHidden).isFalse()
        assertThat(model.uiState.value.isBalanceHidden).isTrue()
    }

    @Test
    fun `GIVEN a claimable position WHEN the claim confirms THEN the positions are invalidated and the screen pops`() =
        runTest {
            // Arrange
            val model = createModel()
            coEvery { claimInteractor.claim(any()) } returns receipt(PredictionClaimState.CONFIRMED).right()

            // Act
            model.onActionClick()
            runCurrent()

            // Assert
            verify(exactly = 1) { positionsUpdateEmitter.triggerUpdate(WALLET) }
            verify(exactly = 1) { router.pop() }
        }

    @Test
    fun `GIVEN a claimable position WHEN claimed THEN the market and the stored addresses are passed on`() = runTest {
        // Arrange
        val model = createModel()
        coEvery { claimInteractor.claim(any()) } returns receipt(PredictionClaimState.CONFIRMED).right()

        // Act
        model.onActionClick()
        runCurrent()

        // Assert
        coVerify(exactly = 1) {
            claimInteractor.claim(
                SubmitPredictionClaimInteractor.Params(
                    userWalletId = WALLET,
                    walletId = WALLET.stringValue,
                    ownerAddress = OWNER,
                    depositWalletAddress = DEPOSIT_WALLET,
                    conditionId = "condition",
                    assetId = "asset",
                    isNegRisk = true,
                    version = PolymarketMarketVersion.V1,
                ),
            )
        }
    }

    @Test
    fun `GIVEN the user cancels the signature WHEN claiming THEN no alert is shown and the button is idle`() =
        runTest {
            // Arrange
            val model = createModel()
            coEvery { claimInteractor.claim(any()) } returns
                PredictionClaimFailure.SigningFailed(PolymarketSigningError.UserCancelled).left()

            // Act
            model.onActionClick()
            runCurrent()

            // Assert
            assertThat(model.uiState.value.action)
                .isEqualTo(
                    PolymarketPositionResultUM.Action.Claim(
                        isInProgress = false,
                        label = resourceReference(R.string.prediction_position_result_claim_action),
                    ),
                )
            verify(exactly = 0) { messageSender.send(any()) }
            verify(exactly = 0) { router.pop() }
        }

    @Test
    fun `GIVEN the claim does not settle in time WHEN it returns THEN the positions are invalidated and an alert is shown`() =
        runTest {
            // Arrange
            val model = createModel()
            coEvery { claimInteractor.claim(any()) } returns
                PredictionClaimFailure.Unconfirmed(receipt(PredictionClaimState.IN_PROGRESS)).left()

            // Act
            model.onActionClick()
            runCurrent()

            // Assert
            verify(exactly = 1) { positionsUpdateEmitter.triggerUpdate(WALLET) }
            verify(exactly = 1) { messageSender.send(any()) }
            verify(exactly = 0) { router.pop() }
        }

    @Test
    fun `GIVEN the claim is unconfirmed without a receipt WHEN it returns THEN the positions are invalidated and the unconfirmed alert is shown`() =
        runTest {
            // Arrange
            val model = createModel()
            coEvery { claimInteractor.claim(any()) } returns PredictionClaimFailure.Unconfirmed(receipt = null).left()

            // Act
            model.onActionClick()
            runCurrent()

            // Assert
            verify(exactly = 1) { positionsUpdateEmitter.triggerUpdate(WALLET) }
            verify(exactly = 1) {
                messageSender.send(DialogMessage(message = resourceReference(R.string.prediction_claim_error_unconfirmed)))
            }
            verify(exactly = 0) { router.pop() }
        }

    @Test
    fun `GIVEN the relayer refuses the claim WHEN it returns THEN the positions are invalidated and an alert is shown`() =
        runTest {
            // Arrange
            val model = createModel()
            coEvery { claimInteractor.claim(any()) } returns
                PredictionClaimFailure.Rejected(PolymarketRedeemError.RelayerRejected(detail = "not claimable")).left()

            // Act
            model.onActionClick()
            runCurrent()

            // Assert
            verify(exactly = 1) { positionsUpdateEmitter.triggerUpdate(WALLET) }
            verify(exactly = 1) { messageSender.send(any()) }
            verify(exactly = 0) { router.pop() }
        }

    @Test
    fun `GIVEN nothing left to redeem WHEN the claim returns THEN the claim is hidden and the positions are invalidated`() =
        runTest {
            // Arrange
            val model = createModel()
            coEvery { claimInteractor.claim(any()) } returns PredictionClaimFailure.NothingToRedeem(detail = null).left()

            // Act
            model.onActionClick()
            runCurrent()

            // Assert
            assertThat(model.uiState.value.action).isEqualTo(PolymarketPositionResultUM.Action.Dismiss)
            verify(exactly = 1) { positionsUpdateEmitter.triggerUpdate(WALLET) }
            verify(exactly = 0) { messageSender.send(any()) }
            verify(exactly = 0) { router.pop() }
        }

    @Test
    fun `GIVEN the served calls are refused before signing WHEN the claim returns THEN only an alert is shown`() =
        runTest {
            // Arrange
            val model = createModel()
            coEvery { claimInteractor.claim(any()) } returns
                PredictionClaimFailure.CallRejected(PredictionRedeemCallValidator.Rejection.Target(0)).left()

            // Act
            model.onActionClick()
            runCurrent()

            // Assert
            verify(exactly = 0) { positionsUpdateEmitter.triggerUpdate(any()) }
            verify(exactly = 1) { messageSender.send(any()) }
            verify(exactly = 0) { router.pop() }
        }

    @Test
    fun `GIVEN a session key operation holds the wallet WHEN the claim returns THEN the wallet busy alert is shown`() =
        runTest {
            // Arrange
            val model = createModel()
            coEvery { claimInteractor.claim(any()) } returns
                PredictionClaimFailure.WalletBusy(PolymarketDepositWalletLock.Busy.FAST_TRADING_CHANGE).left()

            // Act
            model.onActionClick()
            runCurrent()

            // Assert
            verify(exactly = 1) {
                messageSender.send(
                    match { message ->
                        message is DialogMessage &&
                            message.message == resourceReference(R.string.prediction_session_key_wallet_busy)
                    },
                )
            }
            verify(exactly = 0) { positionsUpdateEmitter.triggerUpdate(any()) }
            verify(exactly = 0) { router.pop() }
            assertThat(model.uiState.value.action).isEqualTo(
                PolymarketPositionResultUM.Action.Claim(
                    isInProgress = false,
                    label = resourceReference(R.string.prediction_position_result_claim_action),
                ),
            )
        }

    @Test
    fun `GIVEN another operation holds the wallet WHEN the claim returns THEN the busy alert is shown`() =
        runTest {
            // Arrange
            val model = createModel()
            coEvery { claimInteractor.claim(any()) } returns
                PredictionClaimFailure.WalletBusy(PolymarketDepositWalletLock.Busy.WITHDRAWAL).left()

            // Act
            model.onActionClick()
            runCurrent()

            // Assert
            verify(exactly = 1) {
                messageSender.send(
                    match { message ->
                        message is DialogMessage &&
                            message.message == resourceReference(R.string.prediction_session_key_toast_busy)
                    },
                )
            }
            verify(exactly = 0) { positionsUpdateEmitter.triggerUpdate(any()) }
            verify(exactly = 0) { router.pop() }
            assertThat(model.uiState.value.action).isEqualTo(
                PolymarketPositionResultUM.Action.Claim(
                    isInProgress = false,
                    label = resourceReference(R.string.prediction_position_result_claim_action),
                ),
            )
        }

    @Test
    fun `GIVEN the relayer is unreachable WHEN the claim returns THEN only an alert is shown`() = runTest {
        // Arrange
        val model = createModel()
        coEvery { claimInteractor.claim(any()) } returns
            PredictionClaimFailure.Rejected(PolymarketRedeemError.RelayerUnavailable).left()

        // Act
        model.onActionClick()
        runCurrent()

        // Assert
        verify(exactly = 0) { positionsUpdateEmitter.triggerUpdate(any()) }
        verify(exactly = 1) { messageSender.send(any()) }
        verify(exactly = 0) { router.pop() }
    }

    @Test
    fun `GIVEN the wallet is not authorized WHEN the user links it THEN the claim is retried and the screen pops`() =
        runTest {
            // Arrange
            val model = createModel()
            coEvery { ensureWalletLinkedUseCase.requestIfNeeded(userWallet) } returns Result.Linked
            coEvery { claimInteractor.claim(any()) } returnsMany listOf(
                PredictionClaimFailure.WalletNotAuthorized.left(),
                receipt(PredictionClaimState.CONFIRMED).right(),
            )

            // Act
            model.onActionClick()
            runCurrent()

            // Assert
            coVerify(exactly = 2) { claimInteractor.claim(any()) }
            coVerify(exactly = 1) { walletDeviceLinkRepository.forgetLink(userWallet) }
            verify(exactly = 1) { positionsUpdateEmitter.triggerUpdate(WALLET) }
            verify(exactly = 1) { router.pop() }
            verify(exactly = 0) { messageSender.send(any()) }
        }

    @Test
    fun `GIVEN the wallet is not authorized WHEN the user declines linking THEN a generic alert is shown`() = runTest {
        // Arrange
        val model = createModel()
        coEvery { ensureWalletLinkedUseCase.requestIfNeeded(userWallet) } returns Result.Dismissed
        coEvery { claimInteractor.claim(any()) } returns PredictionClaimFailure.WalletNotAuthorized.left()

        // Act
        model.onActionClick()
        runCurrent()

        // Assert
        coVerify(exactly = 1) { claimInteractor.claim(any()) }
        verify(exactly = 1) {
            messageSender.send(DialogMessage(message = resourceReference(R.string.prediction_claim_error_generic)))
        }
        verify(exactly = 0) { router.pop() }
    }

    @Test
    fun `GIVEN the submit refuses an unlinked wallet WHEN the claim returns THEN it is not retried and the link sheet is not shown`() =
        runTest {
            // Arrange
            val model = createModel()
            coEvery { claimInteractor.claim(any()) } returns
                PredictionClaimFailure.Rejected(PolymarketRedeemError.WalletNotAuthorized).left()

            // Act
            model.onActionClick()
            runCurrent()

            // Assert
            coVerify(exactly = 1) { claimInteractor.claim(any()) }
            coVerify(exactly = 0) { ensureWalletLinkedUseCase.requestIfNeeded(any()) }
            verify(exactly = 1) {
                messageSender.send(DialogMessage(message = resourceReference(R.string.prediction_claim_error_generic)))
            }
        }

    @Test
    fun `GIVEN the signed claim is refused as unlinked WHEN the user links THEN the same batch is resubmitted once and the screen pops`() =
        runTest {
            // Arrange
            val model = createModel()
            coEvery { ensureWalletLinkedUseCase.requestIfNeeded(userWallet) } returns Result.Linked
            coEvery { claimInteractor.claim(any()) } returns PredictionClaimFailure.SignedNotAuthorized(BATCH).left()
            coEvery { claimInteractor.resubmit(any(), any()) } returns receipt(PredictionClaimState.CONFIRMED).right()

            // Act
            model.onActionClick()
            runCurrent()

            // Assert
            coVerify(exactly = 1) { claimInteractor.claim(any()) }
            coVerify(exactly = 1) { claimInteractor.resubmit(any(), BATCH) }
            coVerify(exactly = 1) { walletDeviceLinkRepository.forgetLink(userWallet) }
            verify(exactly = 1) { positionsUpdateEmitter.triggerUpdate(WALLET) }
            verify(exactly = 1) { router.pop() }
            verify(exactly = 0) { messageSender.send(any()) }
        }

    @Test
    fun `GIVEN the signed claim is refused as unlinked WHEN the user declines linking THEN nothing is resubmitted and a generic alert is shown`() =
        runTest {
            // Arrange
            val model = createModel()
            coEvery { ensureWalletLinkedUseCase.requestIfNeeded(userWallet) } returns Result.Dismissed
            coEvery { claimInteractor.claim(any()) } returns PredictionClaimFailure.SignedNotAuthorized(BATCH).left()

            // Act
            model.onActionClick()
            runCurrent()

            // Assert
            coVerify(exactly = 1) { claimInteractor.claim(any()) }
            coVerify(exactly = 0) { claimInteractor.resubmit(any(), any()) }
            verify(exactly = 1) {
                messageSender.send(DialogMessage(message = resourceReference(R.string.prediction_claim_error_generic)))
            }
            verify(exactly = 0) { router.pop() }
        }

    @Test
    fun `GIVEN the resubmit is refused as unlinked again WHEN the user claims twice THEN the link sheet is shown once`() =
        runTest {
            // Arrange
            val model = createModel()
            coEvery { ensureWalletLinkedUseCase.requestIfNeeded(userWallet) } returns Result.Linked
            coEvery { claimInteractor.claim(any()) } returns PredictionClaimFailure.SignedNotAuthorized(BATCH).left()
            coEvery { claimInteractor.resubmit(any(), any()) } returns
                PredictionClaimFailure.SignedNotAuthorized(BATCH).left()

            // Act
            model.onActionClick()
            runCurrent()
            model.onActionClick()
            runCurrent()

            // Assert
            coVerify(exactly = 2) { claimInteractor.claim(any()) }
            coVerify(exactly = 1) { claimInteractor.resubmit(any(), BATCH) }
            coVerify(exactly = 1) { ensureWalletLinkedUseCase.requestIfNeeded(userWallet) }
            verify(exactly = 2) {
                messageSender.send(DialogMessage(message = resourceReference(R.string.prediction_claim_error_generic)))
            }
            verify(exactly = 0) { router.pop() }
        }

    @Test
    fun `GIVEN another claim failure WHEN the claim returns THEN it is not retried and the link sheet is not shown`() =
        runTest {
            // Arrange
            val model = createModel()
            coEvery { claimInteractor.claim(any()) } returns
                PredictionClaimFailure.Rejected(PolymarketRedeemError.RelayerUnavailable).left()

            // Act
            model.onActionClick()
            runCurrent()

            // Assert
            coVerify(exactly = 1) { claimInteractor.claim(any()) }
            coVerify(exactly = 0) { walletDeviceLinkRepository.forgetLink(any()) }
            coVerify(exactly = 0) { ensureWalletLinkedUseCase.requestIfNeeded(any()) }
        }

    @Test
    fun `GIVEN a dismiss action WHEN tapped THEN the screen pops without claiming`() = runTest {
        // Arrange
        val model = createModel(isRedeemable = false)

        // Act
        model.onActionClick()
        runCurrent()

        // Assert
        verify(exactly = 1) { router.pop() }
        coVerify(exactly = 0) { claimInteractor.claim(any()) }
    }

    private fun TestScope.createModel(isRedeemable: Boolean = true): PolymarketPositionResultModel {
        coEvery { deriveAddresses.stored(WALLET) } returns addresses
        val position = createPolymarketPosition(
            result = PolymarketPositionResult.WON,
            resolutionStatus = PolymarketResolutionStatus.RESOLVED,
        ).copy(isRedeemable = isRedeemable)
        val dispatcher = StandardTestDispatcher(testScheduler)
        return PolymarketPositionResultModel(
            paramsContainer = MutableParamsContainer(
                PolymarketPositionResultComponent.Params(userWalletId = WALLET, position = position),
            ),
            dispatchers = TestingCoroutineDispatcherProvider(
                dispatcher,
                dispatcher,
                dispatcher,
                dispatcher,
                dispatcher,
            ),
            claimInteractor = claimInteractor,
            deriveAddresses = deriveAddresses,
            positionsUpdateEmitter = positionsUpdateEmitter,
            messageSender = messageSender,
            router = router,
            walletLinkRetry = PolymarketWalletLinkRetry(
                getUserWalletUseCase = getUserWalletUseCase,
                walletDeviceLinkRepository = walletDeviceLinkRepository,
                ensureWalletLinkedUseCase = ensureWalletLinkedUseCase,
                declines = PolymarketWalletLinkDeclines(),
            ),
            getBalanceHidingSettingsUseCase = getBalanceHidingSettingsUseCase,
        ).also { model = it }
    }

    private fun receipt(state: PredictionClaimState) = PredictionClaimReceipt(
        transactionId = "0x4f2c",
        state = state,
        transactionHash = null,
    )

    private companion object {
        val WALLET = UserWalletId("033")
        const val OWNER = "0xabc0000000000000000000000000000000000001"
        const val DEPOSIT_WALLET = "0xdef0000000000000000000000000000000000002"
        val BATCH = PredictionClaimBatch(
            ownerAddress = OWNER,
            depositWalletAddress = DEPOSIT_WALLET,
            nonce = "9",
            deadline = "1787346800",
            calls = nonEmptyListOf(PolymarketApprovalCall(target = "0xada2", value = "0", data = "0x01b7037c")),
            signature = "0xsignature",
        )
    }
}