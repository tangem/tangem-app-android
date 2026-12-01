package com.tangem.features.earn.vault.impl.session

import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Amount
import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchain.common.transaction.Fee
import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.tangem.core.res.R
import com.tangem.core.ui.ds2.statusscreen.TangemStatusIcon
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.format.bigdecimal.crypto
import com.tangem.core.ui.format.bigdecimal.fee
import com.tangem.core.ui.format.bigdecimal.format
import com.tangem.core.ui.utils.DateTimeFormatters
import com.tangem.core.ui.utils.toTimeFormat
import com.tangem.domain.earn.vault.models.EarnVaultMode
import com.tangem.domain.earn.vault.models.EarnVaultTransaction
import com.tangem.domain.earn.vault.models.EarnVaultTransactionErrorCode
import com.tangem.domain.earn.vault.models.EarnVaultTransactionStatus
import com.tangem.domain.earn.vault.models.EarnVaultTransactionType
import com.tangem.domain.models.network.TxInfo
import com.tangem.features.earn.product.api.product.EarnRow
import com.tangem.features.earn.product.api.product.EarnValue
import com.tangem.features.earn.product.api.session.EarnFlowExit
import com.tangem.features.earn.product.api.session.EarnResult
import com.tangem.features.earn.product.api.session.EarnResultAsset
import com.tangem.features.earn.product.api.session.EarnResultButton
import com.tangem.features.earn.product.api.session.EarnStatusDetail
import com.tangem.features.earn.product.api.session.EarnTxStatus
import com.tangem.test.core.ProvideTestModels
import kotlinx.datetime.Instant
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class VaultResultsTest {

    private val currency = MockCryptoCurrencyFactory().createCoin(Blockchain.Ethereum)
    private val planned = BigDecimal("1.5")
    private val formattedPlanned = planned.format { crypto(currency) }
    private val expectedBy = Instant.fromEpochSeconds(1_800_000_000)

    @ParameterizedTest
    @ProvideTestModels
    fun toTxStatus(model: ToTxStatusModel) {
        // Arrange
        val transaction = transaction(model.type, model.status, model.receivedAmount, model.errorCode)

        // Act
        val actual = transaction.toTxStatus(currency)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    @Test
    fun `GIVEN deposit WHEN vaultDepositingResult THEN in-progress copy with logos`() {
        // Act
        val actual = vaultDepositingResult(planned, currency)

        // Assert
        assertThat(actual).isEqualTo(
            EarnResult(
                title = stringReference("Depositing $formattedPlanned"),
                subtitle = stringReference(
                    "Your deposit is on its way to the vault. It starts earning once the network confirms it",
                ),
                chip = null,
                rows = emptyList(),
                primary = EarnResultButton(resourceReference(R.string.common_got_it), EarnFlowExit.Done),
                secondary = EarnResultButton(resourceReference(R.string.common_go_to_token), EarnFlowExit.ToToken),
            ),
        )
    }

    @Test
    fun `GIVEN wrapped payout WHEN vaultUnwrapPendingResult THEN unwrap hint with checkmark`() {
        // Act
        val actual = vaultUnwrapPendingResult(BigDecimal("2"), currency, "WETH", fee)

        // Assert
        assertThat(actual.subtitle)
            .isEqualTo(stringReference("You received WETH. Unwrap it to ETH on the Ethereum page."))
        assertThat(actual.asset).isEqualTo(EarnResultAsset.Status(TangemStatusIcon.Kind.Checkmark))
        assertThat(actual.isExplorerShown).isTrue()
        assertThat(actual.rows.map { it.label }).containsExactly(
            resourceReference(R.string.earn_withdrawal_result_period),
            resourceReference(R.string.common_network_fee_title),
        ).inOrder()
    }

    private val fee = Fee.Common(Amount(currencySymbol = "ETH", value = BigDecimal("0.001"), decimals = 18))
    private val formattedFee = fee.amount.value.format { crypto("ETH", 18).fee() }

    private fun transaction(
        type: EarnVaultTransactionType,
        status: EarnVaultTransactionStatus,
        receivedAmount: BigDecimal?,
        errorCode: EarnVaultTransactionErrorCode,
    ) = EarnVaultTransaction(
        id = "id",
        type = type,
        amount = planned,
        receivedAmount = receivedAmount,
        status = status,
        txHash = null,
        expectedBy = expectedBy,
        errorCode = errorCode,
    )

    private fun depositError() = EarnResult(
        title = resourceReference(R.string.common_something_went_wrong),
        subtitle = resourceReference(R.string.lending_deposit_failed_message),
        chip = null,
        rows = emptyList(),
        primary = EarnResultButton(resourceReference(R.string.common_support), EarnFlowExit.Support),
        secondary = EarnResultButton(resourceReference(R.string.common_close), EarnFlowExit.Done),
        asset = EarnResultAsset.Status(TangemStatusIcon.Kind.HeartBroken),
    )

    private fun withdrawError(subtitle: String) = EarnResult(
        title = stringReference("Withdrawal failed"),
        subtitle = stringReference(subtitle),
        chip = null,
        rows = emptyList(),
        primary = EarnResultButton(resourceReference(R.string.common_support), EarnFlowExit.Support),
        secondary = EarnResultButton(resourceReference(R.string.common_close), EarnFlowExit.Done),
        asset = EarnResultAsset.Status(TangemStatusIcon.Kind.HeartBroken),
    )

    private fun withdrawDone(amount: BigDecimal) = EarnResult(
        title = resourceReference(
            R.string.earn_withdrawal_result_withdrawn,
            wrappedList(amount.format { crypto(currency) }),
        ),
        subtitle = null,
        chip = null,
        rows = emptyList(),
        primary = EarnResultButton(resourceReference(R.string.common_done), EarnFlowExit.Done),
        secondary = null,
        asset = EarnResultAsset.Status(TangemStatusIcon.Kind.Checkmark),
        isExplorerShown = true,
    )

    private fun unwrapDone() = EarnResult(
        title = stringReference(
            "Unwrapped ${planned.format { crypto("WETH", currency.decimals, ignoreSymbolPosition = true) }}",
        ),
        subtitle = null,
        chip = null,
        rows = emptyList(),
        primary = EarnResultButton(resourceReference(R.string.common_done), EarnFlowExit.Done),
        secondary = null,
        asset = EarnResultAsset.Status(TangemStatusIcon.Kind.Checkmark),
        isExplorerShown = true,
    )

    private fun unwrapError() = EarnResult(
        title = stringReference("Unwrap failed"),
        subtitle = stringReference("Your WETH is still in your wallet. Please try again later."),
        chip = null,
        rows = emptyList(),
        primary = EarnResultButton(resourceReference(R.string.common_support), EarnFlowExit.Support),
        secondary = EarnResultButton(resourceReference(R.string.common_close), EarnFlowExit.Done),
        asset = EarnResultAsset.Status(TangemStatusIcon.Kind.HeartBroken),
    )

    private fun depositDone() = EarnResult(
        title = resourceReference(R.string.lending_deposited_title, wrappedList(formattedPlanned)),
        subtitle = stringReference("Your deposit is in the vault and earning"),
        chip = null,
        rows = emptyList(),
        primary = EarnResultButton(resourceReference(R.string.common_got_it), EarnFlowExit.Done),
        secondary = EarnResultButton(resourceReference(R.string.common_go_to_token), EarnFlowExit.ToToken),
    )

    private fun provideTestModels(): List<ToTxStatusModel> {
        val unconfirmed = EarnTxStatus(TxInfo.TransactionStatus.Unconfirmed)
        val awaiting = EarnTxStatus(
            status = TxInfo.TransactionStatus.Unconfirmed,
            detail = EarnStatusDetail.AwaitingSettlement(expectedBy),
        )
        val received = BigDecimal("0.25")
        val dep = EarnVaultTransactionType.DEPOSIT
        val wd = EarnVaultTransactionType.WITHDRAW
        val unwrap = EarnVaultTransactionType.UNWRAP
        val unknown = EarnVaultTransactionType.UNKNOWN
        return listOf(
            ToTxStatusModel(type = dep, status = EarnVaultTransactionStatus.SUBMITTED, expected = unconfirmed),
            ToTxStatusModel(type = wd, status = EarnVaultTransactionStatus.SUBMITTED, expected = unconfirmed),
            ToTxStatusModel(type = dep, status = EarnVaultTransactionStatus.REPLACED, expected = unconfirmed),
            ToTxStatusModel(type = wd, status = EarnVaultTransactionStatus.REPLACED, expected = unconfirmed),
            ToTxStatusModel(type = dep, status = EarnVaultTransactionStatus.UNKNOWN, expected = unconfirmed),
            ToTxStatusModel(type = wd, status = EarnVaultTransactionStatus.UNKNOWN, expected = unconfirmed),
            ToTxStatusModel(
                type = dep,
                status = EarnVaultTransactionStatus.WITHDRAWAL_IN_PROGRESS,
                expected = awaiting,
            ),
            ToTxStatusModel(
                type = wd,
                status = EarnVaultTransactionStatus.WITHDRAWAL_IN_PROGRESS,
                expected = awaiting,
            ),
            ToTxStatusModel(
                type = dep,
                status = EarnVaultTransactionStatus.COMPLETED,
                expected = EarnTxStatus(TxInfo.TransactionStatus.Confirmed, result = depositDone()),
            ),
            ToTxStatusModel(
                type = wd,
                status = EarnVaultTransactionStatus.COMPLETED,
                receivedAmount = received,
                expected = EarnTxStatus(
                    status = TxInfo.TransactionStatus.Confirmed,
                    detail = EarnStatusDetail.Received(received),
                    result = withdrawDone(received),
                ),
            ),
            ToTxStatusModel(
                type = wd,
                status = EarnVaultTransactionStatus.COMPLETED,
                expected = EarnTxStatus(
                    status = TxInfo.TransactionStatus.Confirmed,
                    detail = EarnStatusDetail.Received(planned),
                    result = withdrawDone(planned),
                ),
            ),
            ToTxStatusModel(
                type = dep,
                status = EarnVaultTransactionStatus.RETURNED,
                expected = EarnTxStatus(
                    status = TxInfo.TransactionStatus.Failed,
                    detail = EarnStatusDetail.Returned,
                    result = depositError(),
                ),
            ),
            ToTxStatusModel(
                type = wd,
                status = EarnVaultTransactionStatus.RETURNED,
                expected = EarnTxStatus(
                    status = TxInfo.TransactionStatus.Failed,
                    detail = EarnStatusDetail.Returned,
                    result = withdrawError(
                        "Your funds are safe and still earning in the vault. Please try again later.",
                    ),
                ),
            ),
            ToTxStatusModel(
                type = dep,
                status = EarnVaultTransactionStatus.FAILED,
                errorCode = EarnVaultTransactionErrorCode.DROPPED,
                expected = EarnTxStatus(
                    status = TxInfo.TransactionStatus.Failed,
                    detail = EarnStatusDetail.ErrorCode("DROPPED"),
                    result = depositError(),
                ),
            ),
            ToTxStatusModel(
                type = wd,
                status = EarnVaultTransactionStatus.FAILED,
                expected = EarnTxStatus(
                    status = TxInfo.TransactionStatus.Failed,
                    detail = EarnStatusDetail.ErrorCode("UNKNOWN"),
                    result = withdrawError(
                        "Your funds are safe and still earning in the vault. Please try again later.",
                    ),
                ),
            ),
            ToTxStatusModel(type = unwrap, status = EarnVaultTransactionStatus.SUBMITTED, expected = unconfirmed),
            ToTxStatusModel(
                type = unwrap,
                status = EarnVaultTransactionStatus.COMPLETED,
                expected = EarnTxStatus(status = TxInfo.TransactionStatus.Confirmed, result = unwrapDone()),
            ),
            ToTxStatusModel(
                type = unknown,
                status = EarnVaultTransactionStatus.COMPLETED,
                expected = EarnTxStatus(TxInfo.TransactionStatus.Confirmed),
            ),
            ToTxStatusModel(
                type = unwrap,
                status = EarnVaultTransactionStatus.RETURNED,
                expected = EarnTxStatus(
                    status = TxInfo.TransactionStatus.Failed,
                    detail = EarnStatusDetail.Returned,
                    result = unwrapError(),
                ),
            ),
            ToTxStatusModel(
                type = unwrap,
                status = EarnVaultTransactionStatus.FAILED,
                expected = EarnTxStatus(
                    status = TxInfo.TransactionStatus.Failed,
                    detail = EarnStatusDetail.ErrorCode("UNKNOWN"),
                    result = unwrapError(),
                ),
            ),
            ToTxStatusModel(
                type = unknown,
                status = EarnVaultTransactionStatus.FAILED,
                errorCode = EarnVaultTransactionErrorCode.NOT_SENT,
                expected = EarnTxStatus(
                    status = TxInfo.TransactionStatus.Failed,
                    detail = EarnStatusDetail.ErrorCode("NOT_SENT"),
                ),
            ),
        )
    }

    data class ToTxStatusModel(
        val type: EarnVaultTransactionType,
        val status: EarnVaultTransactionStatus,
        val receivedAmount: BigDecimal? = null,
        val errorCode: EarnVaultTransactionErrorCode = EarnVaultTransactionErrorCode.UNKNOWN,
        val expected: EarnTxStatus,
    )

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class VaultStepFailedResult {

        @ParameterizedTest
        @ProvideTestModels
        fun vaultStepFailedResult(model: StepFailedModel) {
            // Act
            val actual = vaultStepFailedResult(model.operation)

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            StepFailedModel(operation = VaultOperation.Deposit, expected = depositError()),
            StepFailedModel(
                operation = VaultOperation.Withdraw,
                expected = withdrawError(
                    "We couldn't complete your withdrawal. " +
                        "Your funds are safe and still earning in the vault. Please try again later.",
                ),
            ),
            StepFailedModel(operation = VaultOperation.Unwrap, expected = unwrapError()),
        )
    }

    internal data class StepFailedModel(val operation: VaultOperation, val expected: EarnResult)

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class VaultWithdrawingResult {

        @ParameterizedTest
        @ProvideTestModels
        fun vaultWithdrawingResult(model: WithdrawingModel) {
            // Act
            val actual = vaultWithdrawingResult(planned, currency, model.mode, model.expectedBy, fee)

            // Assert
            assertThat(actual).isEqualTo(
                EarnResult(
                    title = resourceReference(
                        R.string.earn_withdrawal_result_in_progress,
                        wrappedList(formattedPlanned),
                    ),
                    subtitle = null,
                    chip = null,
                    rows = listOf(
                        EarnRow(
                            label = resourceReference(R.string.earn_withdrawal_result_period),
                            value = EarnValue.Text(model.period),
                        ),
                        EarnRow(
                            label = resourceReference(R.string.common_network_fee_title),
                            value = EarnValue.Text(stringReference(formattedFee)),
                        ),
                    ),
                    primary = EarnResultButton(resourceReference(R.string.common_done), EarnFlowExit.Done),
                    secondary = null,
                    isExplorerShown = true,
                ),
            )
        }

        private fun provideTestModels() = listOf(
            WithdrawingModel(
                mode = EarnVaultMode.INSTANT,
                expectedBy = null,
                period = resourceReference(R.string.earn_product_details_usually_instant),
            ),
            WithdrawingModel(
                mode = EarnVaultMode.QUEUED,
                expectedBy = null,
                period = stringReference("Up to 72 hours"),
            ),
            WithdrawingModel(
                mode = EarnVaultMode.QUEUED,
                expectedBy = expectedBy,
                period = stringReference(
                    expectedBy.toEpochMilliseconds().toTimeFormat(DateTimeFormatters.dateFormatter),
                ),
            ),
        )
    }

    data class WithdrawingModel(
        val mode: EarnVaultMode,
        val expectedBy: Instant?,
        val period: TextReference,
    )
}