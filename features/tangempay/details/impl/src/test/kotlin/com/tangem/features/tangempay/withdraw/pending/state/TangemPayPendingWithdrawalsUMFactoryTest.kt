package com.tangem.features.tangempay.withdraw.pending.state

import com.google.common.truth.Truth.assertThat
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.domain.moneyaccount.analytics.MoneyAccountAnalyticsEvents.PendingWithdrawalStatus
import com.tangem.domain.tangempay.model.bankofframp.MoonpayWithdrawDraft
import com.tangem.features.tangempay.details.impl.R
import com.tangem.features.tangempay.withdraw.pending.model.PendingWithdrawal
import com.tangem.features.tangempay.withdraw.pending.state.PendingWithdrawalBannerUM.Tone
import com.tangem.test.core.ProvideTestModels
import kotlinx.collections.immutable.persistentListOf
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal
import java.util.Locale

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class TangemPayPendingWithdrawalsUMFactoryTest {

    private val defaultLocale = Locale.getDefault()
    private val onDetailsClick: (String) -> Unit = {}
    private val factory = TangemPayPendingWithdrawalsUMFactory(onDetailsClick = onDetailsClick)

    @BeforeEach
    fun setUp() {
        Locale.setDefault(Locale.US)
    }

    @AfterEach
    fun tearDown() {
        Locale.setDefault(defaultLocale)
    }

    @Test
    fun `GIVEN recipient check with draft WHEN banners created THEN charged amount rounded down to cents`() {
        // Arrange
        val withdrawal = withdrawal(status = PendingWithdrawalStatus.CHECKING, draft = draft())

        // Act
        val actual = factory.create(
            withdrawals = listOf(withdrawal),
            recipientNames = emptyMap(),
            isBalanceHidden = false,
        )

        // Assert
        assertThat(actual).isEqualTo(
            TangemPayPendingWithdrawalsUM(
                banners = persistentListOf(
                    PendingWithdrawalBannerUM(
                        orderId = ORDER_ID,
                        tone = Tone.Info,
                        title = resourceReference(R.string.tangempay_withdraw_bank_order_checking_title),
                        recipient = recipient("Anna Schmidt"),
                        amount = stringReference("-€501.01"),
                        isRecipientCheck = true,
                    ),
                ),
                onDetailsClick = onDetailsClick,
            ),
        )
    }

    @Test
    fun `GIVEN hidden balances WHEN banners created THEN the amount is masked`() {
        // Arrange
        val withdrawal = withdrawal(status = PendingWithdrawalStatus.CHECKING, draft = draft())

        // Act
        val actual = factory.create(
            withdrawals = listOf(withdrawal),
            recipientNames = emptyMap(),
            isBalanceHidden = true,
        )

        // Assert
        assertThat(actual.banners.single().amount).isEqualTo(stringReference("***"))
    }

    @Test
    fun `GIVEN recipient check without draft WHEN banners created THEN no amount and the saved recipient is named`() {
        // Arrange
        val withdrawal = withdrawal(status = PendingWithdrawalStatus.CHECKING, draft = null)

        // Act
        val actual = factory.create(
            withdrawals = listOf(withdrawal),
            recipientNames = mapOf(BANK_ACCOUNT_ID to "Max Weber"),
            isBalanceHidden = false,
        )

        // Assert
        assertThat(actual.banners.single()).isEqualTo(
            PendingWithdrawalBannerUM(
                orderId = ORDER_ID,
                tone = Tone.Info,
                title = resourceReference(R.string.tangempay_withdraw_bank_order_checking_title),
                recipient = recipient("Max Weber"),
                amount = null,
                isRecipientCheck = true,
            ),
        )
    }

    @Test
    fun `GIVEN withdrawal of an unknown recipient WHEN banners created THEN no recipient line`() {
        // Arrange
        val withdrawal = withdrawal(status = PendingWithdrawalStatus.IN_PROGRESS, draft = null)

        // Act
        val actual = factory.create(
            withdrawals = listOf(withdrawal),
            recipientNames = emptyMap(),
            isBalanceHidden = false,
        )

        // Assert
        assertThat(actual.banners.single().recipient).isNull()
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN banner status WHEN banners created THEN tone and title follow it and only a check has an amount`(
        model: StatusModel,
    ) {
        // Arrange
        val withdrawal = withdrawal(status = model.status, draft = draft())

        // Act
        val actual = factory.create(
            withdrawals = listOf(withdrawal),
            recipientNames = emptyMap(),
            isBalanceHidden = false,
        )

        // Assert
        assertThat(actual.banners.single()).isEqualTo(
            PendingWithdrawalBannerUM(
                orderId = ORDER_ID,
                tone = model.expectedTone,
                title = resourceReference(model.expectedTitle),
                recipient = recipient("Anna Schmidt"),
                amount = null,
                isRecipientCheck = false,
            ),
        )
    }

    private fun provideTestModels() = listOf(
        StatusModel(
            status = PendingWithdrawalStatus.READY,
            expectedTone = Tone.Success,
            expectedTitle = R.string.tangempay_withdraw_bank_confirm_title,
        ),
        StatusModel(
            status = PendingWithdrawalStatus.IN_PROGRESS,
            expectedTone = Tone.Info,
            expectedTitle = R.string.tangempay_card_details_withdraw_in_progress_title,
        ),
        StatusModel(
            status = PendingWithdrawalStatus.REJECTED,
            expectedTone = Tone.Warning,
            expectedTitle = R.string.tangempay_withdraw_bank_order_rejected_title,
        ),
    )

    data class StatusModel(val status: PendingWithdrawalStatus, val expectedTone: Tone, val expectedTitle: Int)

    private fun recipient(name: String) =
        resourceReference(R.string.tangempay_withdraw_bank_order_recipient, wrappedList(name))

    private fun withdrawal(status: PendingWithdrawalStatus, draft: MoonpayWithdrawDraft?) = PendingWithdrawal(
        orderId = ORDER_ID,
        status = status,
        draft = draft,
        bankAccountId = BANK_ACCOUNT_ID,
        createdAtMillis = 0L,
    )

    private fun draft() = MoonpayWithdrawDraft(
        orderId = ORDER_ID,
        productInstanceId = "instance-eur",
        amount = BigDecimal("500.00"),
        railFee = BigDecimal("1.00"),
        networkFee = BigDecimal("0.019"),
        currency = "EUR",
        recipientName = "Anna Schmidt",
        accountNumberTail = "3000",
        createdAtMillis = 0L,
        transferReportKey = "report-key",
    )

    private companion object {
        const val ORDER_ID = "order-1"
        const val BANK_ACCOUNT_ID = "bank-account-1"
    }
}