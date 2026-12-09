package com.tangem.features.yield.supply.impl.common.joint

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.arkivanov.decompose.router.slot.SlotNavigation
import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.transaction.TransactionFee
import com.tangem.core.ui.extensions.pluralReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.domain.jointaccount.blockaid.JointOperationBlockaidGate.Verdict
import com.tangem.domain.jointaccount.model.JointAccount
import com.tangem.domain.jointaccount.model.JointOperationCreateError
import com.tangem.domain.jointaccount.model.JointOperationCreateError.YieldStateMoved.Reason
import com.tangem.domain.jointaccount.model.PreparedJointOperation
import com.tangem.domain.jointaccount.usecase.CreateJointOperationUseCase.SubmitResult
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.transaction.error.GetFeeError
import com.tangem.domain.transaction.models.TransactionFeeExtended
import com.tangem.domain.wallets.usecase.EnsureWalletLinkedUseCase
import com.tangem.features.jointaccount.blockaid.JointBlockaidSheetKind
import com.tangem.features.yield.supply.impl.R
import com.tangem.features.yield.supply.impl.common.YieldSupplyAlertFactory
import com.tangem.features.yield.supply.impl.common.joint.YieldSupplyJointOperations.Owner
import com.tangem.features.yield.supply.impl.subcomponents.notifications.YieldSupplyNotificationsUpdateTrigger
import com.tangem.features.yield.supply.impl.subcomponents.notifications.entity.YieldSupplyNotificationData
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal
import java.math.BigInteger

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class YieldSupplyJointRequestDelegateTest {

    private val operations: YieldSupplyJointOperations = mockk()
    private val ensureWalletLinkedUseCase: EnsureWalletLinkedUseCase = mockk()
    private val notificationsUpdateTrigger: YieldSupplyNotificationsUpdateTrigger = mockk()
    private val alertFactory: YieldSupplyAlertFactory = mockk(relaxed = true)

    private val request = YieldSupplyJointRequestDelegate(
        operations = operations,
        ensureWalletLinkedUseCase = ensureWalletLinkedUseCase,
        notificationsUpdateTrigger = notificationsUpdateTrigger,
        alertFactory = alertFactory,
    )

    private val userWalletId = UserWalletId("0011223344556677")
    private val userWallet: UserWallet.Cold = mockk { every { walletId } returns userWalletId }
    private val token: CryptoCurrency.Token = mockk()
    private val coin: CryptoCurrency.Coin = mockk()
    private val tokenStatus: CryptoCurrencyStatus = mockk { every { currency } returns token }
    private val coinStatus: CryptoCurrencyStatus = mockk { every { currency } returns coin }
    private val owner = Owner(account = mockk(), jointAccount = jointAccount())

    private var createdCount = 0
    private var notCreatedCount = 0
    private var stateMovedCount = 0

    @BeforeEach
    fun resetMocks() {
        clearMocks(operations, ensureWalletLinkedUseCase, notificationsUpdateTrigger, alertFactory)
        createdCount = 0
        notCreatedCount = 0
        stateMovedCount = 0
        coEvery { ensureWalletLinkedUseCase(userWallet) } returns true
        coEvery { operations.findOwner(userWalletId = userWalletId, token = token) } returns owner
        coEvery { notificationsUpdateTrigger.triggerUpdate(any()) } returns Unit
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Banner {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a token of a joint account WHEN banner THEN it names the signatures the switch takes`(
            model: BannerModel,
        ) = runTest {
            // Act
            val actual = request.banner(userWalletId = userWalletId, token = token, switch = model.switch).first()!!

            // Assert
            assertThat(actual.title).isEqualTo(
                pluralReference(
                    id = R.plurals.joint_account_send_signatures_required_banner,
                    count = 2,
                    formatArgs = wrappedList(2),
                ),
            )
            assertThat(actual.subtitle).isEqualTo(resourceReference(model.descriptionRes, wrappedList("2", "3")))
        }

        private fun provideTestModels() = listOf(
            BannerModel(
                switch = YieldSupplyJointSwitch.Enable,
                descriptionRes = R.string.yield_module_joint_signatures_description,
            ),
            BannerModel(
                switch = YieldSupplyJointSwitch.Disable,
                descriptionRes = R.string.yield_module_joint_signatures_disable_description,
            ),
        )

        @Test
        fun `GIVEN the account is not found WHEN banner THEN there is none`() = runTest {
            // Arrange
            coEvery { operations.findOwner(userWalletId = userWalletId, token = token) } returns null

            // Act
            val actual = request.banner(userWalletId, token, YieldSupplyJointSwitch.Enable).first()

            // Assert
            assertThat(actual).isNull()
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class LoadFee {

        @Test
        fun `GIVEN the fee is estimated WHEN loadFee THEN it is returned and the notifications are not told yet`() =
            runTest {
                // Arrange
                stubFee(picked = null, result = fee(feeCurrencyStatus = coinStatus).right())

                // Act
                val actual = loadFee(picked = null).getOrNull()!!

                // Assert
                assertThat(actual.feeValue).isEqualTo(FEE_VALUE)
                assertThat(actual.maxNetworkFee).isEqualTo(MAX_NETWORK_FEE)
                assertThat(actual.feeCurrencyStatus).isEqualTo(coinStatus)
                assertThat(actual.tokenFee).isNull()
                coVerify(exactly = 0) { notificationsUpdateTrigger.triggerUpdate(any()) }
            }

        @Test
        fun `GIVEN a token pays WHEN loadFee THEN the fee is kept as the fee of that token`() = runTest {
            // Arrange
            val fee = fee(feeCurrencyStatus = tokenStatus)
            stubFee(picked = tokenStatus, result = fee.right())

            // Act
            val actual = loadFee(picked = tokenStatus).getOrNull()!!

            // Assert
            assertThat(actual.tokenFee).isEqualTo(fee.fee)
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN the estimate fails WHEN loadFee THEN the error the sheet shows is returned`(
            model: FeeErrorModel,
        ) = runTest {
            // Arrange
            val picked = tokenStatus.takeIf { model.isCurrencyPicked }
            stubFee(picked = picked, result = model.error.left())

            // Act
            val actual = loadFee(picked = picked)

            // Assert
            assertThat(actual).isEqualTo(model.shown.left())
        }

        private fun provideTestModels(): List<FeeErrorModel> {
            val dataError = GetFeeError.DataError(IllegalStateException("node is down"))
            return listOf(
                FeeErrorModel(name = "nothing picked", isCurrencyPicked = false, error = dataError, shown = dataError),
                FeeErrorModel(
                    name = "the picked token cannot pay",
                    isCurrencyPicked = true,
                    error = GetFeeError.GaslessError.NotEnoughFunds,
                    shown = GetFeeError.GaslessError.NotEnoughFunds,
                ),
                FeeErrorModel(
                    name = "the picked token is not priced",
                    isCurrencyPicked = true,
                    error = dataError,
                    shown = GetFeeError.UnknownError,
                ),
            )
        }

        @Test
        fun `GIVEN the account is not found WHEN loadFee THEN an error and nothing is estimated`() = runTest {
            // Arrange
            coEvery { operations.findOwner(userWalletId = userWalletId, token = token) } returns null

            // Act
            val actual = loadFee(picked = null)

            // Assert
            assertThat(actual.isLeft()).isTrue()
            coVerify(exactly = 0) { operations.loadFee(any(), any(), any(), any(), any()) }
        }

        private suspend fun loadFee(picked: CryptoCurrencyStatus?) = request.loadFee(
            userWalletId = userWalletId,
            switch = YieldSupplyJointSwitch.Disable,
            tokenStatus = tokenStatus,
            maxNetworkFee = MAX_NETWORK_FEE,
            pickedFeeCurrencyStatus = picked,
        )

        private fun stubFee(
            picked: CryptoCurrencyStatus?,
            result: Either<GetFeeError, YieldSupplyJointOperations.Fee>,
        ) {
            coEvery {
                operations.loadFee(
                    switch = YieldSupplyJointSwitch.Disable,
                    owner = owner,
                    tokenStatus = tokenStatus,
                    maxNetworkFee = MAX_NETWORK_FEE,
                    pickedFeeCurrencyStatus = picked,
                )
            } returns result
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class NotifyAboutFee {

        @Test
        fun `GIVEN a fee WHEN notifyAboutFee THEN the notifications get its value`() = runTest {
            // Arrange
            val fee = YieldSupplyJointFee(fee = fee(feeCurrencyStatus = coinStatus), maxNetworkFee = MAX_NETWORK_FEE)

            // Act
            request.notifyAboutFee(fee = fee.right(), isProcessorFeeHigh = true)

            // Assert
            coVerify(exactly = 1) {
                notificationsUpdateTrigger.triggerUpdate(
                    YieldSupplyNotificationData(
                        feeValue = FEE_VALUE,
                        feeError = null,
                        shouldShowHighFeeNotification = true,
                    ),
                )
            }
        }

        @Test
        fun `GIVEN a fee its token cannot cover WHEN notifyAboutFee THEN the notifications get both`() = runTest {
            // Arrange
            val fee = YieldSupplyJointFee(
                fee = fee(feeCurrencyStatus = tokenStatus, isCovered = false),
                maxNetworkFee = MAX_NETWORK_FEE,
            )

            // Act
            request.notifyAboutFee(fee = fee.right())

            // Assert
            coVerify(exactly = 1) {
                notificationsUpdateTrigger.triggerUpdate(
                    YieldSupplyNotificationData(
                        feeValue = FEE_VALUE,
                        feeError = GetFeeError.GaslessError.NotEnoughFunds,
                    ),
                )
            }
        }

        @Test
        fun `GIVEN no fee WHEN notifyAboutFee THEN the notifications get the error and no high fee`() = runTest {
            // Arrange
            val error = GetFeeError.UnknownError

            // Act
            request.notifyAboutFee(fee = error.left(), isProcessorFeeHigh = true)

            // Assert
            coVerify(exactly = 1) {
                notificationsUpdateTrigger.triggerUpdate(
                    YieldSupplyNotificationData(feeValue = null, feeError = error),
                )
            }
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Create {

        @Test
        fun `GIVEN a safe request WHEN create THEN it is submitted and reported as created`() = runTest {
            // Arrange
            val prepared = prepared(verdict = Verdict.Safe)
            stubPrepare(result = prepared.right())
            coEvery { operations.submit(prepared = prepared) } returns SubmitResult.Created.right()

            // Act
            create()
            advanceUntilIdle()

            // Assert
            assertThat(createdCount).isEqualTo(1)
            assertThat(notCreatedCount).isEqualTo(0)
        }

        @Test
        fun `GIVEN the request is already created WHEN create THEN it is reported as created without a submit`() =
            runTest {
                // Arrange
                stubPrepare(result = JointOperationCreateError.AlreadyCreated.left())

                // Act
                create()
                advanceUntilIdle()

                // Assert
                assertThat(createdCount).isEqualTo(1)
                coVerify(exactly = 0) { operations.submit(any()) }
            }

        @Test
        fun `GIVEN another operation holds the slot WHEN create THEN a notice and the sheet may try again`() =
            runTest {
                // Arrange
                stubPrepare(result = JointOperationCreateError.SlotBusy.left())

                // Act
                create()
                advanceUntilIdle()

                // Assert
                verify(exactly = 1) {
                    alertFactory.getJointRequestNoticeState(
                        titleRes = R.string.joint_account_send_operation_in_progress_title,
                        messageRes = R.string.joint_account_send_operation_in_progress_subtitle,
                    )
                }
                assertThat(notCreatedCount).isEqualTo(1)
                assertThat(createdCount).isEqualTo(0)
            }

        @Test
        fun `GIVEN the backend read another Yield Mode state WHEN create THEN the fee is asked again with no alert`() =
            runTest {
                // Arrange
                val prepared = prepared(verdict = Verdict.Safe)
                stubPrepare(result = prepared.right())
                coEvery { operations.submit(prepared = prepared) } returns
                    JointOperationCreateError.YieldStateMoved(reason = Reason.TOKEN_NOT_ACTIVE).left()

                // Act
                create()
                advanceUntilIdle()

                // Assert
                verify(exactly = 0) { alertFactory.getJointRequestNoticeState(titleRes = any(), messageRes = any()) }
                assertThat(notCreatedCount).isEqualTo(1)
                assertThat(stateMovedCount).isEqualTo(1)
                assertThat(createdCount).isEqualTo(0)
            }

        @Test
        fun `GIVEN a risky request WHEN create THEN it waits for the user and is submitted on create anyway`() =
            runTest {
                // Arrange
                val prepared = prepared(verdict = Verdict.Warning)
                val sheets = request.blockaidNavigation.shownSheets()
                stubPrepare(result = prepared.right())
                coEvery { operations.submit(prepared = prepared) } returns SubmitResult.Created.right()

                // Act
                create()
                advanceUntilIdle()
                val createdBeforeConfirm = createdCount
                val sheet = sheets.first()!!
                request.blockaidSheetUM(sheet).primaryButton.onClick()
                advanceUntilIdle()

                // Assert
                assertThat(sheet.kind).isEqualTo(JointBlockaidSheetKind.RISKY)
                assertThat(createdBeforeConfirm).isEqualTo(0)
                assertThat(createdCount).isEqualTo(1)
                coVerify(exactly = 1) { operations.submit(prepared = prepared) }
            }

        @Test
        fun `GIVEN a malicious request WHEN its sheet is closed THEN nothing is submitted`() =
            runTest {
                // Arrange
                val sheets = request.blockaidNavigation.shownSheets()
                stubPrepare(result = prepared(verdict = Verdict.Malicious).right())

                // Act
                create()
                advanceUntilIdle()
                val notCreatedBeforeClose = notCreatedCount
                val sheet = sheets.first()!!
                request.blockaidSheetUM(sheet).primaryButton.onClick()

                // Assert
                assertThat(sheet.kind).isEqualTo(JointBlockaidSheetKind.MALICIOUS)
                assertThat(notCreatedBeforeClose).isEqualTo(0)
                assertThat(notCreatedCount).isEqualTo(1)
                coVerify(exactly = 0) { operations.submit(any()) }
            }

        @Test
        fun `GIVEN the wallet is not linked WHEN create THEN nothing is prepared and the sheet may try again`() =
            runTest {
                // Arrange
                coEvery { ensureWalletLinkedUseCase(userWallet) } returns false

                // Act
                create()
                advanceUntilIdle()

                // Assert
                coVerify(exactly = 0) { operations.prepare(any(), any(), any(), any(), any()) }
                assertThat(notCreatedCount).isEqualTo(1)
            }

        @Test
        fun `GIVEN the request was rebuilt already WHEN the Yield Mode state is refused again THEN an alert`() =
            runTest {
                // Arrange
                val prepared = prepared(verdict = Verdict.Safe)
                stubPrepare(result = prepared.right())
                coEvery { operations.submit(prepared = prepared) } returns
                    JointOperationCreateError.YieldStateMoved(reason = Reason.TOKEN_NOT_ACTIVE).left()

                // Act
                create(isRebuilt = true)
                advanceUntilIdle()

                // Assert
                verify(exactly = 1) { alertFactory.getGenericErrorState(onFailedTxEmailClick = any(), popBack = any()) }
                assertThat(notCreatedCount).isEqualTo(1)
                assertThat(stateMovedCount).isEqualTo(0)
                assertThat(createdCount).isEqualTo(0)
            }

        private fun TestScope.create(isRebuilt: Boolean = false) {
            request.create(
                scope = this,
                userWallet = userWallet,
                switch = YieldSupplyJointSwitch.Disable,
                tokenStatus = tokenStatus,
                fee = YieldSupplyJointFee(
                    fee = fee(feeCurrencyStatus = coinStatus),
                    maxNetworkFee = MAX_NETWORK_FEE,
                    isRebuilt = isRebuilt,
                ),
                onCreated = { createdCount++ },
                onNotCreated = { notCreatedCount++ },
                onStateMoved = { stateMovedCount++ },
            )
        }

        private fun stubPrepare(result: Either<JointOperationCreateError, PreparedJointOperation.Creation>) {
            coEvery {
                operations.prepare(
                    switch = YieldSupplyJointSwitch.Disable,
                    owner = owner,
                    tokenStatus = tokenStatus,
                    maxNetworkFee = MAX_NETWORK_FEE,
                    feeCurrencyStatus = coinStatus,
                )
            } returns result
        }

        private fun prepared(verdict: Verdict): PreparedJointOperation.Creation = mockk {
            every { this@mockk.verdict } returns verdict
        }
    }

    private fun fee(
        feeCurrencyStatus: CryptoCurrencyStatus,
        isCovered: Boolean = true,
    ): YieldSupplyJointOperations.Fee {
        val transactionFee: TransactionFee = mockk {
            every { normal } returns mockk { every { amount } returns mockk { every { value } returns FEE_VALUE } }
        }
        return YieldSupplyJointOperations.Fee(
            fee = TransactionFeeExtended(
                transactionFee = transactionFee,
                feeTokenId = mockk(),
                nativeFee = transactionFee,
            ),
            feeCurrencyStatus = feeCurrencyStatus,
            feeCoinStatus = coinStatus,
            isCovered = isCovered,
        )
    }

    private fun jointAccount() = JointAccount(
        cryptoAccountId = "abcdef",
        membersCount = 3,
        threshold = 2,
        safeAddress = "0x5afe000000000000000000000000000000000001",
        status = JointAccount.Status.ACTIVE,
        members = emptyList(),
        source = StatusSource.ACTUAL,
    )

    private fun SlotNavigation<YieldSupplyJointRequestDelegate.BlockaidSheet>.shownSheets():
        List<YieldSupplyJointRequestDelegate.BlockaidSheet?> {
        val shown = mutableListOf<YieldSupplyJointRequestDelegate.BlockaidSheet?>()
        subscribe { event -> shown += event.transformer(null) }

        return shown
    }

    class BannerModel(val switch: YieldSupplyJointSwitch, val descriptionRes: Int) {
        override fun toString(): String = switch.name
    }

    class FeeErrorModel(
        private val name: String,
        val isCurrencyPicked: Boolean,
        val error: GetFeeError,
        val shown: GetFeeError,
    ) {
        override fun toString(): String = name
    }

    private companion object {
        val FEE_VALUE: BigDecimal = BigDecimal("0.005")
        val MAX_NETWORK_FEE: BigInteger = BigInteger.valueOf(1_500_000)
    }
}