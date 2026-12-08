package com.tangem.features.earn.vault.impl.session

import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Amount
import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchain.common.transaction.Fee
import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.tangem.core.res.R
import com.tangem.core.ui.ds2.statusscreen.TangemStatusIcon
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.combinedReference
import com.tangem.core.ui.extensions.pluralReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.format.bigdecimal.crypto
import com.tangem.core.ui.format.bigdecimal.fee
import com.tangem.core.ui.format.bigdecimal.format
import com.tangem.core.ui.utils.DateTimeFormatters
import com.tangem.core.ui.utils.toTimeFormat
import com.tangem.domain.earn.vault.models.EarnVaultTransaction
import com.tangem.domain.earn.vault.models.EarnVaultTransactionErrorCode
import com.tangem.domain.earn.vault.models.EarnVaultTransactionStatus
import com.tangem.domain.earn.vault.models.EarnVaultTransactionType
import com.tangem.domain.models.network.TxInfo
import com.tangem.features.earn.product.api.product.EarnRow
import com.tangem.features.earn.product.api.product.EarnValue
import com.tangem.features.earn.product.api.rate.formatEarnPercent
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
    private val expectedBy = EXPECTED_BY
    private val rate = BigDecimal("0.0509")
    private val apyChip = resourceReference(R.string.lending_current_apy_value, wrappedList(rate.formatEarnPercent()))
    private val accountName = stringReference("Main account")
    private val goToYield =
        EarnResultButton(resourceReference(R.string.yield_module_claim_go_to_yield_button), EarnFlowExit.ToYield)
    private val goToToken = EarnResultButton(resourceReference(R.string.common_go_to_token), EarnFlowExit.ToToken)

    @ParameterizedTest
    @ProvideTestModels
    fun toTxStatus(model: ToTxStatusModel) {
        // Arrange
        val transaction = transaction(
            type = model.type,
            status = model.status,
            receivedAmount = model.receivedAmount,
            errorCode = model.errorCode,
            expectedBy = model.expectedBy,
            isQueued = model.isQueued,
        )

        // Act
        val actual = transaction.toTxStatus(currency, VaultTxContext(vaultName = VAULT_NAME, rate = rate))

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    @Test
    fun `GIVEN rate and account WHEN vaultDepositingResult THEN depositing texts, APY chip and Go to yield`() {
        // Arrange
        val info = VaultDepositResultInfo(vaultName = VAULT_NAME, accountName = accountName, rate = rate)

        // Act
        val actual = vaultDepositingResult(planned, currency, info)

        // Assert
        assertThat(actual).isEqualTo(
            EarnResult(
                title = resourceReference(R.string.earn_vault_depositing_title, wrappedList(formattedPlanned)),
                subtitle = resourceReference(
                    R.string.earn_vault_depositing_subtitle,
                    wrappedList("ETH", accountName, VAULT_NAME),
                ),
                chip = apyChip,
                rows = emptyList(),
                primary = goToYield,
                secondary = goToToken,
            ),
        )
    }

    @Test
    fun `GIVEN no rate WHEN vaultDepositingResult THEN no chip`() {
        // Arrange
        val info = VaultDepositResultInfo(vaultName = VAULT_NAME, accountName = accountName, rate = null)

        // Act
        val actual = vaultDepositingResult(planned, currency, info)

        // Assert
        assertThat(actual).isEqualTo(
            EarnResult(
                title = resourceReference(R.string.earn_vault_depositing_title, wrappedList(formattedPlanned)),
                subtitle = resourceReference(
                    R.string.earn_vault_depositing_subtitle,
                    wrappedList("ETH", accountName, VAULT_NAME),
                ),
                chip = null,
                rows = emptyList(),
                primary = goToYield,
                secondary = goToToken,
            ),
        )
    }

    @Test
    fun `GIVEN unwrap sent WHEN vaultUnwrappingResult THEN in progress checkmark and fee row without subtitle`() {
        // Act
        val actual = vaultUnwrappingResult(planned, currency, fee)

        // Assert
        assertThat(actual).isEqualTo(
            EarnResult(
                title = resourceReference(
                    R.string.earn_vault_unwrapping_title,
                    wrappedList(planned.format { crypto("WETH", currency.decimals, ignoreSymbolPosition = true) }),
                ),
                subtitle = null,
                chip = null,
                rows = listOf(
                    EarnRow(
                        label = resourceReference(R.string.common_network_fee_title),
                        value = EarnValue.Text(stringReference(formattedFee)),
                    ),
                ),
                primary = EarnResultButton(resourceReference(R.string.common_done), EarnFlowExit.Done),
                secondary = null,
                asset = EarnResultAsset.Status(TangemStatusIcon.Kind.Checkmark, isInProgress = true),
                isExplorerShown = true,
            ),
        )
    }

    @Test
    fun `GIVEN wrapped payout WHEN vaultUnwrapPendingResult THEN unwrap hint with checkmark`() {
        // Act
        val actual = vaultUnwrapPendingResult(BigDecimal("2"), currency, "WETH", fee)

        // Assert
        assertThat(actual.subtitle)
            .isEqualTo(resourceReference(R.string.earn_vault_unwrap_pending, wrappedList("WETH", "ETH", "Ethereum")))
        assertThat(actual.asset).isEqualTo(EarnResultAsset.Status(TangemStatusIcon.Kind.Checkmark))
        assertThat(actual.isExplorerShown).isTrue()
        assertThat(actual.rows.map { it.label }).containsExactly(
            resourceReference(R.string.earn_withdrawal_result_period),
            resourceReference(R.string.common_network_fee_title),
        ).inOrder()
    }

    private val fee = Fee.Common(Amount(currencySymbol = "ETH", value = BigDecimal("0.001"), decimals = 18))

    private val instantPeriod = resourceReference(R.string.earn_product_details_usually_instant)
    private val queuedPeriod =
        pluralReference(R.plurals.earn_vault_withdrawal_period_up_to, WITHDRAWAL_HOURS, wrappedList(WITHDRAWAL_HOURS))

    private fun withdrawalInfo(period: TextReference, expectedBy: Instant?, isQueued: Boolean = false) =
        VaultWithdrawalInfo(expectedBy = expectedBy, fee = fee, period = period, isQueued = isQueued)
    private val formattedFee = fee.amount.value.format { crypto("ETH", 18).fee() }

    private fun transaction(
        type: EarnVaultTransactionType,
        status: EarnVaultTransactionStatus,
        receivedAmount: BigDecimal?,
        errorCode: EarnVaultTransactionErrorCode,
        expectedBy: Instant? = this.expectedBy,
        isQueued: Boolean = false,
    ) = EarnVaultTransaction(
        id = "id",
        vaultId = "gteth",
        type = type,
        amount = planned,
        receivedAmount = receivedAmount,
        status = status,
        txHash = null,
        settlementTxHash = null,
        expectedBy = expectedBy,
        completedAt = null,
        errorCode = errorCode,
        isQueued = isQueued,
    )

    private fun depositError() = EarnResult(
        title = resourceReference(R.string.common_something_went_wrong),
        subtitle = stringReference("We couldn't deposit your assets. Please try again."),
        chip = null,
        rows = emptyList(),
        primary = EarnResultButton(resourceReference(R.string.common_support), EarnFlowExit.Support),
        secondary = EarnResultButton(resourceReference(R.string.common_close), EarnFlowExit.Done),
        asset = EarnResultAsset.Status(TangemStatusIcon.Kind.HeartBroken),
    )

    private fun withdrawError() = EarnResult(
        title = resourceReference(R.string.earn_vault_withdrawal_failed_title),
        subtitle = resourceReference(R.string.earn_vault_withdrawal_failed_message),
        chip = null,
        rows = emptyList(),
        primary = EarnResultButton(resourceReference(R.string.common_support), EarnFlowExit.Support),
        secondary = EarnResultButton(resourceReference(R.string.common_close), EarnFlowExit.Done),
        asset = EarnResultAsset.Status(TangemStatusIcon.Kind.HeartBroken),
    )

    private fun withdrawReturned() = EarnResult(
        title = resourceReference(R.string.earn_vault_withdrawal_returned_title),
        subtitle = resourceReference(
            R.string.earn_vault_withdrawal_returned_message,
            wrappedList(formattedPlanned, resourceReference(R.string.earn_vault_info_title, wrappedList(VAULT_NAME))),
        ),
        chip = null,
        rows = emptyList(),
        primary = EarnResultButton(resourceReference(R.string.common_support), EarnFlowExit.Support),
        secondary = EarnResultButton(resourceReference(R.string.common_close), EarnFlowExit.Done),
        asset = EarnResultAsset.Status(TangemStatusIcon.Kind.Info),
    )

    private fun withdrawDone(amount: BigDecimal, symbol: String? = null) = EarnResult(
        title = resourceReference(
            R.string.earn_withdrawal_result_withdrawn,
            wrappedList(
                amount.format { if (symbol == null) crypto(currency) else crypto(symbol, currency.decimals) },
            ),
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
        title = resourceReference(
            R.string.transaction_history_unwrapped,
            wrappedList(planned.format { crypto("WETH", currency.decimals, ignoreSymbolPosition = true) }),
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
        title = resourceReference(R.string.earn_vault_unwrap_failed_title),
        subtitle = resourceReference(R.string.earn_vault_unwrap_failed_text, wrappedList("WETH")),
        chip = null,
        rows = emptyList(),
        primary = EarnResultButton(resourceReference(R.string.common_support), EarnFlowExit.Support),
        secondary = EarnResultButton(resourceReference(R.string.common_close), EarnFlowExit.Done),
        asset = EarnResultAsset.Status(TangemStatusIcon.Kind.HeartBroken),
    )

    private fun depositDone() = EarnResult(
        title = resourceReference(R.string.lending_deposited_title, wrappedList(formattedPlanned)),
        subtitle = resourceReference(R.string.earn_vault_deposited_subtitle, wrappedList(VAULT_NAME)),
        chip = apyChip,
        rows = emptyList(),
        primary = goToYield,
        secondary = goToToken,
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
                expectedBy = null,
                expected = EarnTxStatus(
                    status = TxInfo.TransactionStatus.Confirmed,
                    detail = EarnStatusDetail.Received(received),
                    result = withdrawDone(received),
                ),
            ),
            ToTxStatusModel(
                type = wd,
                status = EarnVaultTransactionStatus.COMPLETED,
                receivedAmount = received,
                isQueued = true,
                expected = EarnTxStatus(
                    status = TxInfo.TransactionStatus.Confirmed,
                    detail = EarnStatusDetail.Received(received),
                    result = withdrawDone(received, symbol = "WETH"),
                ),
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
                expectedBy = null,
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
                    result = withdrawReturned(),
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
                    result = withdrawError(),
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
        val expectedBy: Instant? = EXPECTED_BY,
        val isQueued: Boolean = false,
        val expected: EarnTxStatus,
    )

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class VaultWithdrawingResult {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN period WHEN vaultWithdrawingResult THEN checkmark, fiat subtitle and rows`(model: WithdrawingModel) {
            // Arrange
            val info = withdrawalInfo(period = model.period, expectedBy = model.expectedBy)

            // Act
            val actual = vaultWithdrawingResult(planned, currency, info)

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
                            value = EarnValue.Text(model.expectedPeriod),
                        ),
                        EarnRow(
                            label = resourceReference(R.string.common_network_fee_title),
                            value = EarnValue.Text(stringReference(formattedFee)),
                        ),
                    ),
                    primary = EarnResultButton(resourceReference(R.string.common_done), EarnFlowExit.Done),
                    secondary = null,
                    asset = EarnResultAsset.Status(TangemStatusIcon.Kind.Checkmark, isInProgress = true),
                    isExplorerShown = true,
                ),
            )
        }

        @Test
        fun `GIVEN queued coin withdrawal WHEN vaultWithdrawingResult THEN approximate amount in the wrapped token`() {
            // Arrange
            val info = withdrawalInfo(period = queuedPeriod, expectedBy = null, isQueued = true)

            // Act
            val actual = vaultWithdrawingResult(planned, currency, info)

            // Assert
            val amount = planned.format { crypto("WETH", currency.decimals) }
            assertThat(actual.title).isEqualTo(
                resourceReference(R.string.earn_withdrawal_result_in_progress, wrappedList("≈ $amount")),
            )
        }

        @Test
        fun `GIVEN queued token withdrawal WHEN vaultWithdrawingResult THEN approximate amount in the token`() {
            // Arrange
            val token = MockCryptoCurrencyFactory().createToken(Blockchain.Ethereum)
            val info = withdrawalInfo(period = queuedPeriod, expectedBy = null, isQueued = true)

            // Act
            val actual = vaultWithdrawingResult(planned, token, info)

            // Assert
            val amount = planned.format { crypto(token) }
            assertThat(actual.title).isEqualTo(
                resourceReference(R.string.earn_withdrawal_result_in_progress, wrappedList("≈ $amount")),
            )
        }

        @Test
        fun `GIVEN queued withdrawal sent here WHEN completed THEN received amount in the wrapped token`() {
            // Arrange
            val received = BigDecimal("0.25")
            val info = withdrawalInfo(period = queuedPeriod, expectedBy = null, isQueued = true)
            val transaction = transaction(
                type = EarnVaultTransactionType.WITHDRAW,
                status = EarnVaultTransactionStatus.COMPLETED,
                receivedAmount = received,
                errorCode = EarnVaultTransactionErrorCode.UNKNOWN,
                expectedBy = null,
            )

            // Act
            val actual = transaction.toTxStatus(currency, VaultTxContext(withdrawal = info))

            // Assert
            assertThat(actual.result?.title).isEqualTo(withdrawDone(received, symbol = "WETH").title)
        }

        @Test
        fun `GIVEN no withdrawal info WHEN vaultWithdrawingResult THEN no rows`() {
            // Act
            val actual = vaultWithdrawingResult(planned, currency, info = null)

            // Assert
            assertThat(actual.rows).isEmpty()
        }

        @Test
        fun `GIVEN withdrawal sent here WHEN completed THEN result keeps period and fee rows`() {
            // Arrange
            val received = BigDecimal("0.25")
            val info = withdrawalInfo(period = instantPeriod, expectedBy = null)
            val transaction = transaction(
                type = EarnVaultTransactionType.WITHDRAW,
                status = EarnVaultTransactionStatus.COMPLETED,
                receivedAmount = received,
                errorCode = EarnVaultTransactionErrorCode.UNKNOWN,
                expectedBy = null,
            )

            // Act
            val actual = transaction.toTxStatus(currency, VaultTxContext(withdrawal = info))

            // Assert
            assertThat(actual.result).isEqualTo(
                withdrawDone(received).copy(
                    rows = listOf(
                        EarnRow(
                            label = resourceReference(R.string.earn_withdrawal_result_period),
                            value = EarnValue.Text(resourceReference(R.string.earn_product_details_usually_instant)),
                        ),
                        EarnRow(
                            label = resourceReference(R.string.common_network_fee_title),
                            value = EarnValue.Text(stringReference(formattedFee)),
                        ),
                    ),
                ),
            )
        }

        private fun provideTestModels() = listOf(
            WithdrawingModel(period = instantPeriod, expectedBy = null, expectedPeriod = instantPeriod),
            WithdrawingModel(period = queuedPeriod, expectedBy = null, expectedPeriod = queuedPeriod),
            WithdrawingModel(
                period = queuedPeriod,
                expectedBy = expectedBy,
                expectedPeriod = stringReference(
                    expectedBy.toEpochMilliseconds().toTimeFormat(DateTimeFormatters.dateFormatter),
                ),
            ),
        )
    }

    data class WithdrawingModel(
        val period: TextReference,
        val expectedBy: Instant?,
        val expectedPeriod: TextReference,
    )

    private companion object {
        const val VAULT_NAME = "Enhanced Yield"
        const val WITHDRAWAL_HOURS = 48
        val EXPECTED_BY: Instant = Instant.fromEpochSeconds(1_800_000_000)
    }
}