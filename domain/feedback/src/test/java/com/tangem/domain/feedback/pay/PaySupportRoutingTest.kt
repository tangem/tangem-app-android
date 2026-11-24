package com.tangem.domain.feedback.pay

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.feedback.FeedbackFeatureToggles
import com.tangem.domain.models.account.CardDisplayName
import com.tangem.domain.models.account.PaymentAccountStatusValue
import com.tangem.domain.models.account.TangemPayTariffPlanState
import com.tangem.domain.models.tangempay.TangemPayCard
import com.tangem.domain.models.tangempay.TangemPayCardFrozenState
import com.tangem.domain.models.tangempay.TangemPayCardState
import com.tangem.domain.models.tangempay.TangemPayCardType
import com.tangem.domain.models.tangempay.TangemPayCustomerResidency
import com.tangem.test.core.ProvideTestModels
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class PaySupportRoutingTest {

    private val featureToggles: FeedbackFeatureToggles = mockk()

    private val routing = PaySupportRouting(featureToggles = featureToggles)

    @BeforeEach
    fun setUp() {
        every { featureToggles.isPaySupportRoutingEnabled } returns true
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN a Source ID WHEN context built THEN address subject and analytics follow the table`(model: SourceModel) {
        // Act
        val context = routing.context(source = model.source, customerId = CUSTOMER_ID)

        // Assert
        assertThat(context?.address).isEqualTo(model.address)
        assertThat(context?.subject).isEqualTo(model.subject)
        assertThat(context?.toRequestSupportEvent()?.params).isEqualTo(
            mapOf("Source" to model.sourceId, "Destination" to model.destination),
        )
    }

    @Test
    fun `GIVEN routing toggle off WHEN context built THEN no context`() {
        // Arrange
        every { featureToggles.isPaySupportRoutingEnabled } returns false

        // Act
        val byFields = routing.context(source = PaySupportSource.PAY_MAIN_MENU, customerId = CUSTOMER_ID)
        val byStatus = routing.context(
            source = PaySupportSource.PAY_MAIN_MENU,
            status = PaymentAccountStatusValue.Loading,
        )

        // Assert
        assertThat(byFields).isNull()
        assertThat(byStatus).isNull()
    }

    @Test
    fun `GIVEN a frozen card and a plan WHEN card screen context built THEN block names the card and the plan`() {
        // Arrange
        val card = createCard(name = "Travel", frozenState = TangemPayCardFrozenState.Frozen)

        // Act
        val context = routing.context(
            source = PaySupportSource.CARD_SCREEN_MENU,
            customerId = CUSTOMER_ID,
            card = card,
            plan = "Plus",
        )

        // Assert
        assertThat(context?.block).isEqualTo(
            """
            --------
            Support context
            Customer ID: customer-1
            Source ID: card_screen_menu
            Opened from: Card screen (⋯ menu)
            Card: Travel ••1234 (physical, status ACTIVE, frozen)
            Plan: Plus
            """.trimIndent(),
        )
    }

    @Test
    fun `GIVEN a loaded account with two cards WHEN Pay main context built THEN every card gets its own line`() {
        // Arrange
        val status = mockk<PaymentAccountStatusValue.Loaded> {
            every { customerId } returns CUSTOMER_ID
            every { cards } returns listOf(
                createCard(name = "Travel"),
                createCard(name = null, lastDigits = "5678", cardType = TangemPayCardType.VIRTUAL),
            )
            every { tariffPlan } returns mockk<TangemPayTariffPlanState> {
                every { tariff.plan.name } returns "Plus"
            }
        }

        // Act
        val context = routing.context(source = PaySupportSource.PAY_MAIN_MENU, status = status)

        // Assert
        assertThat(context?.block).isEqualTo(
            """
            --------
            Support context
            Customer ID: customer-1
            Source ID: pay_main_menu
            Opened from: Pay main (⋯ menu)
            Cards (2):
            Travel ••1234 (physical, status ACTIVE)
            Card ••5678 (virtual, status ACTIVE)
            Plan: Plus
            """.trimIndent(),
        )
    }

    @Test
    fun `GIVEN a deactivated account WHEN context built THEN block says the account is deactivated`() {
        // Arrange
        val status = mockk<PaymentAccountStatusValue.Deactivated> {
            every { customerId } returns CUSTOMER_ID
        }

        // Act
        val context = routing.context(source = PaySupportSource.PAY_MAIN_MENU, status = status)

        // Assert
        assertThat(context?.details).containsExactly("Account: deactivated")
    }

    @Test
    fun `GIVEN no customer ID and a residency WHEN region context built THEN customer is none and country follows`() {
        // Act
        val context = routing.context(
            source = PaySupportSource.REGION_UNAVAILABLE_POPUP,
            customerId = null,
            residency = TangemPayCustomerResidency(countryCode = "US", regionCode = "CA"),
        )

        // Assert
        assertThat(context?.block).isEqualTo(
            """
            --------
            Support context
            Customer ID: none
            Source ID: region_unavailable_popup
            Opened from: Region unavailable (popup)
            Country: US
            State: CA
            """.trimIndent(),
        )
    }

    @Test
    fun `GIVEN a residency without a region WHEN region context built THEN no State line`() {
        // Act
        val context = routing.context(
            source = PaySupportSource.REGION_UNAVAILABLE_POPUP,
            customerId = CUSTOMER_ID,
            residency = TangemPayCustomerResidency(countryCode = "DE", regionCode = null),
        )

        // Assert
        assertThat(context?.details).containsExactly("Country: DE")
    }

    @Test
    fun `GIVEN a plastic order placeholder WHEN context built THEN card line carries the order id and status`() {
        // Arrange
        val card = createCard(
            id = "order-1",
            name = null,
            lastDigits = "",
            state = TangemPayCardState.Delivering,
            isPlaceholder = true,
        )

        // Act
        val context = routing.context(
            source = PaySupportSource.CARD_SCREEN_FOOTER,
            customerId = CUSTOMER_ID,
            card = card,
        )

        // Assert
        assertThat(context?.details).containsExactly(
            "Card: plastic card in delivery, order order-1, order status Delivering",
        )
    }

    @Test
    fun `GIVEN a delivered card reported frozen WHEN context built THEN not frozen and no card id`() {
        // Arrange
        val card = createCard(
            id = "rain-card-id",
            state = TangemPayCardState.Delivering,
            cardStatus = TangemPayCard.Status.INACTIVE,
            frozenState = TangemPayCardFrozenState.Frozen,
        )

        // Act
        val context = routing.context(
            source = PaySupportSource.CARD_SCREEN_FOOTER,
            customerId = CUSTOMER_ID,
            card = card,
        )

        // Assert
        assertThat(context?.details).containsExactly("Card: Travel ••1234 (physical, status INACTIVE, delivering)")
        assertThat(context?.block).doesNotContain("rain-card-id")
    }

    data class SourceModel(
        val source: PaySupportSource,
        val sourceId: String,
        val address: String,
        val destination: String,
        val subject: String,
    )

    private fun provideTestModels() = listOf(
        desk(PaySupportSource.CARD_SCREEN_MENU, "card_screen_menu", "Card"),
        desk(PaySupportSource.CARD_SCREEN_FOOTER, "card_screen_footer", "Card delivery"),
        desk(PaySupportSource.PAY_MAIN_FAILED_TO_ISSUE_BANNER, "pay_main_failed_to_issue_banner", "Card issuing"),
        desk(PaySupportSource.VIRTUAL_ACCOUNT_ERROR, "virtual_account_error", "Banking details"),
        desk(PaySupportSource.KYC_REJECTED_POPUP, "kyc_rejected_popup", "Verification"),
        desk(PaySupportSource.CLOSE_CARD_ERROR, "close_card_error", "Card closing"),
        desk(PaySupportSource.MONEY_ACCOUNT_FAILED, "money_account_failed", "Money account"),
        desk(PaySupportSource.WITHDRAWAL_ERROR, "withdrawal_error", "Withdrawal"),
        l1(PaySupportSource.PAY_MAIN_MENU, "pay_main_menu", "General question"),
        l1(PaySupportSource.MONEY_ACCOUNT_MENU, "money_account_menu", "Money account"),
        l1(PaySupportSource.TRANSACTION_DETAILS, "transaction_details", "Transaction"),
        l1(PaySupportSource.REGION_UNAVAILABLE_POPUP, "region_unavailable_popup", "Region"),
    )

    private fun desk(source: PaySupportSource, sourceId: String, topic: String) = SourceModel(
        source = source,
        sourceId = sourceId,
        address = "support@tangempay.com",
        destination = "desk",
        subject = "[Tangem Pay] $topic",
    )

    private fun l1(source: PaySupportSource, sourceId: String, topic: String) = SourceModel(
        source = source,
        sourceId = sourceId,
        address = "support@tangem.com",
        destination = "l1",
        subject = "[Tangem Pay] $topic",
    )

    @Suppress("LongParameterList")
    private fun createCard(
        id: String = "card-1",
        name: String? = "Travel",
        lastDigits: String = "1234",
        cardType: TangemPayCardType = TangemPayCardType.PHYSICAL,
        cardStatus: TangemPayCard.Status = TangemPayCard.Status.ACTIVE,
        state: TangemPayCardState = TangemPayCardState.Active,
        frozenState: TangemPayCardFrozenState = TangemPayCardFrozenState.Unfrozen,
        isPlaceholder: Boolean = false,
    ) = TangemPayCard(
        id = id,
        productInstanceId = "product-1",
        cardStatus = cardStatus,
        hasPinCode = true,
        displayName = name?.let { CardDisplayName(it).getOrNull() },
        limit = null,
        frozenState = frozenState,
        lastDigits = lastDigits,
        images = emptyList(),
        state = state,
        embossName = null,
        cardType = cardType,
        isPlaceholder = isPlaceholder,
    )

    private companion object {
        const val CUSTOMER_ID = "customer-1"
    }
}