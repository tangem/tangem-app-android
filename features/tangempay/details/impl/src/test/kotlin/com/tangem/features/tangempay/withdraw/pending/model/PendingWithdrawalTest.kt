package com.tangem.features.tangempay.withdraw.pending.model

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.tangempay.model.OrderDetails
import com.tangem.domain.tangempay.model.OrderStep
import com.tangem.domain.tangempay.model.TangemPayOrder
import com.tangem.domain.tangempay.model.bankofframp.MoonpayWithdrawDraft
import com.tangem.features.tangempay.withdraw.bank.preview.completion.MoonpayPayout
import com.tangem.test.core.ProvideTestModels
import org.joda.time.DateTime
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal

internal class PendingWithdrawalTest {

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ToPendingWithdrawals {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN payout WHEN pending withdrawals built THEN banner status matches the order and draft`(
            model: StatusModel,
        ) {
            // Act
            val actual = listOf(model.payout).toPendingWithdrawals().map(PendingWithdrawal::status)

            // Assert
            assertThat(actual).isEqualTo(listOfNotNull(model.expected))
        }

        @Test
        fun `GIVEN awaiting order WHEN pending withdrawal built THEN it keeps the order recipient and draft`() {
            // Arrange
            val draft = draft()
            val payout = MoonpayPayout(order = order(createdAt = CREATED_AT), draft = draft)

            // Act
            val actual = listOf(payout).toPendingWithdrawals()

            // Assert
            assertThat(actual).containsExactly(
                PendingWithdrawal(
                    orderId = ORDER_ID,
                    status = PendingWithdrawalStatus.READY,
                    draft = draft,
                    bankAccountId = BANK_ACCOUNT_ID,
                    createdAtMillis = CREATED_AT.millis,
                ),
            )
        }

        @Test
        fun `GIVEN orders of one status and different dates WHEN built THEN newest first and undated last`() {
            // Arrange
            val payouts = listOf(
                MoonpayPayout(order = order(id = "old", createdAt = CREATED_AT), draft = null),
                MoonpayPayout(order = order(id = "undated", createdAt = null), draft = null),
                MoonpayPayout(order = order(id = "new", createdAt = CREATED_AT.plusMinutes(5)), draft = null),
            )

            // Act
            val actual = payouts.toPendingWithdrawals().map(PendingWithdrawal::orderId)

            // Assert
            assertThat(actual).containsExactly("new", "old", "undated").inOrder()
        }

        @Test
        fun `GIVEN order without a date WHEN pending withdrawals built THEN the draft date places it`() {
            // Arrange
            val payouts = listOf(
                MoonpayPayout(order = order(id = "order-dated", createdAt = CREATED_AT), draft = draft("order-dated")),
                MoonpayPayout(
                    order = order(id = "draft-dated", createdAt = null),
                    draft = draft(orderId = "draft-dated", createdAtMillis = CREATED_AT.plusMinutes(1).millis),
                ),
            )

            // Act
            val actual = payouts.toPendingWithdrawals().map(PendingWithdrawal::orderId)

            // Assert
            assertThat(actual).containsExactly("draft-dated", "order-dated").inOrder()
        }

        @Test
        fun `GIVEN mixed statuses WHEN pending withdrawals built THEN ready rejected checking in progress`() {
            // Arrange
            val payouts = listOf(
                MoonpayPayout(order = order(id = "in-progress", createdAt = CREATED_AT.plusMinutes(3)), draft = null),
                MoonpayPayout(
                    order = order(
                        id = "checking",
                        step = OrderStep.INITIALIZATION,
                        createdAt = CREATED_AT.plusMinutes(2),
                    ),
                    draft = draft(orderId = "checking"),
                ),
                MoonpayPayout(
                    order = rejectedOrder(id = "rejected", createdAt = CREATED_AT.plusMinutes(1)),
                    draft = draft(orderId = "rejected"),
                ),
                MoonpayPayout(order = order(id = "ready-old", createdAt = CREATED_AT), draft = draft("ready-old")),
                MoonpayPayout(
                    order = order(id = "ready-new", createdAt = CREATED_AT.plusMinutes(4)),
                    draft = draft("ready-new"),
                ),
            )

            // Act
            val actual = payouts.toPendingWithdrawals().map(PendingWithdrawal::orderId)

            // Assert
            assertThat(actual)
                .containsExactly("ready-new", "ready-old", "rejected", "checking", "in-progress")
                .inOrder()
        }

        private fun provideTestModels() = listOf(
            StatusModel(
                payout = MoonpayPayout(order = order(step = OrderStep.INITIALIZATION), draft = draft()),
                expected = PendingWithdrawalStatus.CHECKING,
            ),
            StatusModel(
                payout = MoonpayPayout(order = order(step = OrderStep.ROUTE_ISSUE), draft = null),
                expected = PendingWithdrawalStatus.CHECKING,
            ),
            StatusModel(
                payout = MoonpayPayout(
                    order = order(status = TangemPayOrder.Status.NEW, step = OrderStep.UNKNOWN),
                    draft = null,
                ),
                expected = PendingWithdrawalStatus.CHECKING,
            ),
            StatusModel(
                payout = MoonpayPayout(order = order(step = OrderStep.UNKNOWN), draft = draft()),
                expected = PendingWithdrawalStatus.CHECKING,
            ),
            StatusModel(
                payout = MoonpayPayout(order = order(step = OrderStep.UNKNOWN), draft = null),
                expected = null,
            ),
            StatusModel(
                payout = MoonpayPayout(order = order(), draft = draft()),
                expected = PendingWithdrawalStatus.READY,
            ),
            StatusModel(
                payout = MoonpayPayout(order = order(), draft = null),
                expected = PendingWithdrawalStatus.IN_PROGRESS,
            ),
            StatusModel(
                payout = MoonpayPayout(order = order(), draft = draft(isTransferSigned = true)),
                expected = null,
            ),
            StatusModel(
                payout = MoonpayPayout(order = order(step = OrderStep.UNKNOWN), draft = draft(isTransferSigned = true)),
                expected = null,
            ),
            StatusModel(
                payout = MoonpayPayout(order = rejectedOrder(), draft = draft()),
                expected = PendingWithdrawalStatus.REJECTED,
            ),
            StatusModel(
                payout = MoonpayPayout(order = rejectedOrder(), draft = null),
                expected = null,
            ),
            StatusModel(
                payout = MoonpayPayout(order = failedAfterAddressOrder(), draft = draft()),
                expected = null,
            ),
            StatusModel(
                payout = MoonpayPayout(order = canceledOrder(), draft = draft()),
                expected = null,
            ),
        )
    }

    @Nested
    inner class AbandonedDraftOrderIds {

        @Test
        fun `GIVEN ended orders with drafts WHEN abandoned drafts picked THEN unsigned ones of unused addresses`() {
            // Arrange
            val payouts = listOf(
                MoonpayPayout(order = canceledOrder(id = "canceled"), draft = draft(orderId = "canceled")),
                MoonpayPayout(
                    order = failedAfterAddressOrder(id = "failed-after-address"),
                    draft = draft(orderId = "failed-after-address"),
                ),
                MoonpayPayout(
                    order = canceledOrder(id = "signed"),
                    draft = draft(orderId = "signed", isTransferSigned = true),
                ),
                MoonpayPayout(order = canceledOrder(id = "no-draft"), draft = null),
                MoonpayPayout(order = rejectedOrder(id = "rejected"), draft = draft(orderId = "rejected")),
                MoonpayPayout(order = order(id = "awaiting"), draft = draft(orderId = "awaiting")),
            )

            // Act
            val actual = payouts.abandonedDraftOrderIds()

            // Assert
            assertThat(actual).containsExactly("canceled", "failed-after-address")
        }
    }

    data class StatusModel(val payout: MoonpayPayout, val expected: PendingWithdrawalStatus?)

    private fun rejectedOrder(id: String = ORDER_ID, createdAt: DateTime? = CREATED_AT) = order(
        id = id,
        status = TangemPayOrder.Status.CANCELED,
        step = OrderStep.BANK_ACCOUNT_REGISTRATION,
        errorCode = "UNKNOWN",
        createdAt = createdAt,
    )

    private fun failedAfterAddressOrder(id: String = ORDER_ID) = order(
        id = id,
        status = TangemPayOrder.Status.CANCELED,
        step = OrderStep.AWAITING_TRANSFER,
        errorCode = "UNKNOWN",
    )

    private fun canceledOrder(id: String = ORDER_ID) = order(id = id, status = TangemPayOrder.Status.CANCELED)

    private fun order(
        id: String = ORDER_ID,
        status: TangemPayOrder.Status = TangemPayOrder.Status.PROCESSING,
        step: OrderStep = OrderStep.AWAITING_TRANSFER,
        errorCode: String? = null,
        createdAt: DateTime? = CREATED_AT,
    ) = TangemPayOrder(
        id = id,
        status = status,
        step = step,
        details = OrderDetails.BankOfframpMoonpay(
            productInstanceId = PRODUCT_INSTANCE_ID,
            bankAccountId = BANK_ACCOUNT_ID,
            depositAddress = DEPOSIT_ADDRESS.takeIf { step == OrderStep.AWAITING_TRANSFER },
        ),
        errorCode = errorCode,
        createdAt = createdAt,
    )

    private fun draft(
        orderId: String = ORDER_ID,
        createdAtMillis: Long = CREATED_AT.millis,
        isTransferSigned: Boolean = false,
    ) = MoonpayWithdrawDraft(
        orderId = orderId,
        productInstanceId = PRODUCT_INSTANCE_ID,
        amount = BigDecimal("500.00"),
        railFee = BigDecimal("1.00"),
        networkFee = BigDecimal("0.01"),
        currency = "EUR",
        recipientName = "Anna Schmidt",
        accountNumberTail = "3000",
        createdAtMillis = createdAtMillis,
        transferReportKey = "report-key",
        isTransferSigned = isTransferSigned,
    )

    private companion object {
        const val ORDER_ID = "order-1"
        const val PRODUCT_INSTANCE_ID = "instance-eur"
        const val BANK_ACCOUNT_ID = "bank-account-1"
        const val DEPOSIT_ADDRESS = "0xdeposit"
        val CREATED_AT: DateTime = DateTime.parse("2026-12-04T10:00:00Z")
    }
}