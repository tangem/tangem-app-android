package com.tangem.domain.tangempay.usecase

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.tangempay.TangemPayCard
import com.tangem.domain.models.tangempay.TangemPayCardFrozenState
import com.tangem.domain.models.tangempay.TangemPayCardState
import com.tangem.domain.models.tangempay.TangemPayCardType
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.domain.tangempay.model.OrderDetails
import com.tangem.domain.tangempay.model.OrderStep
import com.tangem.domain.tangempay.model.TangemPayOrder
import com.tangem.domain.tangempay.order.TangemPayOrderRepository
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.joda.time.DateTime
import org.joda.time.DateTimeZone
import org.joda.time.LocalDate
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

internal class GetPlasticCardDeliveryDatesUseCaseTest {

    private val orderRepository: TangemPayOrderRepository = mockk()

    private val useCase = GetPlasticCardDeliveryDatesUseCase(orderRepository = orderRepository)

    @BeforeEach
    fun resetMocks() {
        clearMocks(orderRepository)
    }

    @Test
    fun `GIVEN order of the card and a newer order WHEN invoke THEN date comes from the order of the card`() = runTest {
        // Arrange
        givenOrders(
            issueOrder(productInstanceId = PRODUCT_INSTANCE_ID, createdAt = "2026-11-03T12:00:00Z"),
            issueOrder(productInstanceId = "other_product_instance", createdAt = "2026-11-06T12:00:00Z"),
        )

        // Act
        val actual = useCase(userWalletId = USER_WALLET_ID, cards = listOf(card()), zone = DateTimeZone.UTC)

        // Assert
        assertThat(actual).isEqualTo(mapOf(CARD_ID to LocalDate(2026, 11, 24)).right())
    }

    @Test
    fun `GIVEN no order of the card WHEN invoke THEN date comes from the latest order`() = runTest {
        // Arrange
        givenOrders(
            reissueOrder(productInstanceId = null, createdAt = "2026-11-01T12:00:00Z"),
            reissueOrder(productInstanceId = null, createdAt = "2026-11-06T12:00:00Z"),
            issueOrder(productInstanceId = null, createdAt = "2026-11-03T12:00:00Z"),
        )

        // Act
        val actual = useCase(userWalletId = USER_WALLET_ID, cards = listOf(card()), zone = DateTimeZone.UTC)

        // Assert
        assertThat(actual).isEqualTo(mapOf(CARD_ID to LocalDate(2026, 11, 27)).right())
    }

    @Test
    fun `GIVEN order of the card without creation time WHEN invoke THEN date is null`() = runTest {
        // Arrange
        givenOrders(
            issueOrder(productInstanceId = PRODUCT_INSTANCE_ID, createdAt = null),
            issueOrder(productInstanceId = "other_product_instance", createdAt = "2026-11-06T12:00:00Z"),
        )

        // Act
        val actual = useCase(userWalletId = USER_WALLET_ID, cards = listOf(card()), zone = DateTimeZone.UTC)

        // Assert
        assertThat(actual).isEqualTo(mapOf(CARD_ID to null).right())
    }

    @Test
    fun `GIVEN no plastic orders WHEN invoke THEN date is null`() = runTest {
        // Arrange
        givenOrders(
            order(
                details = OrderDetails.CardFreeze(productInstanceId = PRODUCT_INSTANCE_ID),
                createdAt = "2026-11-03T12:00:00Z",
            ),
        )

        // Act
        val actual = useCase(userWalletId = USER_WALLET_ID, cards = listOf(card()), zone = DateTimeZone.UTC)

        // Assert
        assertThat(actual).isEqualTo(mapOf(CARD_ID to null).right())
    }

    @Test
    fun `GIVEN several cards WHEN invoke THEN each card takes the date of its own order`() = runTest {
        // Arrange
        givenOrders(
            issueOrder(productInstanceId = PRODUCT_INSTANCE_ID, createdAt = "2026-11-03T12:00:00Z"),
            reissueOrder(productInstanceId = "second_product_instance", createdAt = "2026-11-01T12:00:00Z"),
        )
        val secondCard = card(id = "second_card", productInstanceId = "second_product_instance")

        // Act
        val actual = useCase(
            userWalletId = USER_WALLET_ID,
            cards = listOf(card(), secondCard),
            zone = DateTimeZone.UTC,
        )

        // Assert
        val expected = mapOf(CARD_ID to LocalDate(2026, 11, 24), "second_card" to LocalDate(2026, 11, 20))
        assertThat(actual).isEqualTo(expected.right())
    }

    @Test
    fun `GIVEN repository error WHEN invoke THEN returns the error`() = runTest {
        // Arrange
        coEvery { orderRepository.findOrders(any(), any(), any()) } returns TangemPayApiError.ServerUnavailable.left()

        // Act
        val actual = useCase(userWalletId = USER_WALLET_ID, cards = listOf(card()), zone = DateTimeZone.UTC)

        // Assert
        assertThat(actual).isEqualTo(TangemPayApiError.ServerUnavailable.left())
    }

    @Test
    fun `GIVEN cards WHEN invoke THEN requests not canceled plastic issue and reissue orders`() = runTest {
        // Arrange
        givenOrders()

        // Act
        useCase(userWalletId = USER_WALLET_ID, cards = listOf(card()), zone = DateTimeZone.UTC)

        // Assert
        coVerify(exactly = 1) {
            orderRepository.findOrders(
                userWalletId = USER_WALLET_ID,
                types = setOf(TangemPayOrder.Type.CARD_ISSUE_PLASTIC, TangemPayOrder.Type.CARD_REISSUE_PLASTIC),
                statuses = setOf(
                    TangemPayOrder.Status.NEW,
                    TangemPayOrder.Status.PROCESSING,
                    TangemPayOrder.Status.COMPLETED,
                ),
            )
        }
    }

    @Test
    fun `GIVEN dates loaded WHEN same cards requested again THEN orders are not requested again`() = runTest {
        // Arrange
        givenOrders(issueOrder(productInstanceId = PRODUCT_INSTANCE_ID, createdAt = "2026-11-03T12:00:00Z"))
        useCase(userWalletId = USER_WALLET_ID, cards = listOf(card()), zone = DateTimeZone.UTC)

        // Act
        val actual = useCase(userWalletId = USER_WALLET_ID, cards = listOf(card()), zone = DateTimeZone.UTC)

        // Assert
        assertThat(actual).isEqualTo(mapOf(CARD_ID to LocalDate(2026, 11, 24)).right())
        coVerify(exactly = 1) { orderRepository.findOrders(any(), any(), any()) }
    }

    @Test
    fun `GIVEN dates loaded WHEN card set changes THEN orders are requested again`() = runTest {
        // Arrange
        givenOrders()
        useCase(userWalletId = USER_WALLET_ID, cards = listOf(card()), zone = DateTimeZone.UTC)

        // Act
        useCase(
            userWalletId = USER_WALLET_ID,
            cards = listOf(card(), card(id = "other_card", productInstanceId = "other_product_instance")),
            zone = DateTimeZone.UTC,
        )

        // Assert
        coVerify(exactly = 2) { orderRepository.findOrders(any(), any(), any()) }
    }

    @Test
    fun `GIVEN dates loaded WHEN time zone changes THEN orders are requested again`() = runTest {
        // Arrange
        givenOrders()
        useCase(userWalletId = USER_WALLET_ID, cards = listOf(card()), zone = DateTimeZone.UTC)

        // Act
        useCase(userWalletId = USER_WALLET_ID, cards = listOf(card()), zone = DateTimeZone.forOffsetHours(5))

        // Assert
        coVerify(exactly = 2) { orderRepository.findOrders(any(), any(), any()) }
    }

    @Test
    fun `GIVEN repository error WHEN same cards requested again THEN orders are requested again`() = runTest {
        // Arrange
        coEvery { orderRepository.findOrders(any(), any(), any()) } returnsMany listOf(
            TangemPayApiError.ServerUnavailable.left(),
            emptyList<TangemPayOrder>().right(),
        )
        useCase(userWalletId = USER_WALLET_ID, cards = listOf(card()), zone = DateTimeZone.UTC)

        // Act
        val actual = useCase(userWalletId = USER_WALLET_ID, cards = listOf(card()), zone = DateTimeZone.UTC)

        // Assert
        assertThat(actual).isEqualTo(mapOf(CARD_ID to null).right())
        coVerify(exactly = 2) { orderRepository.findOrders(any(), any(), any()) }
    }

    @Test
    fun `GIVEN orders request in flight WHEN same cards requested THEN orders are requested once`() = runTest {
        // Arrange
        val ordersResponse = CompletableDeferred<Unit>()
        coEvery { orderRepository.findOrders(any(), any(), any()) } coAnswers {
            ordersResponse.await()
            emptyList<TangemPayOrder>().right()
        }

        // Act
        val first = async { useCase(userWalletId = USER_WALLET_ID, cards = listOf(card()), zone = DateTimeZone.UTC) }
        val second = async { useCase(userWalletId = USER_WALLET_ID, cards = listOf(card()), zone = DateTimeZone.UTC) }
        runCurrent()
        ordersResponse.complete(Unit)

        // Assert
        val expected = mapOf(CARD_ID to null).right()
        assertThat(listOf(first.await(), second.await())).containsExactly(expected, expected)
        coVerify(exactly = 1) { orderRepository.findOrders(any(), any(), any()) }
    }

    @Test
    fun `GIVEN dates loaded for one wallet WHEN another wallet requested THEN orders are requested for it`() =
        runTest {
            // Arrange
            val otherWalletId = UserWalletId("ddeeff")
            givenOrders()
            useCase(userWalletId = USER_WALLET_ID, cards = listOf(card()), zone = DateTimeZone.UTC)

            // Act
            useCase(userWalletId = otherWalletId, cards = listOf(card()), zone = DateTimeZone.UTC)

            // Assert
            coVerify(exactly = 1) { orderRepository.findOrders(USER_WALLET_ID, any(), any()) }
            coVerify(exactly = 1) { orderRepository.findOrders(otherWalletId, any(), any()) }
        }

    private fun givenOrders(vararg orders: TangemPayOrder) {
        coEvery { orderRepository.findOrders(any(), any(), any()) } returns orders.toList().right()
    }

    private fun issueOrder(productInstanceId: String?, createdAt: String?) = order(
        details = OrderDetails.CardIssuePlastic(
            specificationName = "plastic",
            customerWalletAddress = "0x1",
            embossName = null,
            productInstanceId = productInstanceId,
            paymentAccountId = null,
        ),
        createdAt = createdAt,
    )

    private fun reissueOrder(productInstanceId: String?, createdAt: String?) = order(
        details = OrderDetails.CardReissuePlastic(
            sourceProductInstanceId = "source_product_instance",
            productInstanceId = productInstanceId,
            embossName = null,
        ),
        createdAt = createdAt,
    )

    private fun order(details: OrderDetails, createdAt: String?) = TangemPayOrder(
        id = "order_$createdAt",
        status = TangemPayOrder.Status.COMPLETED,
        step = OrderStep.UNKNOWN,
        details = details,
        createdAt = createdAt?.let(DateTime::parse),
    )

    private fun card(id: String = CARD_ID, productInstanceId: String = PRODUCT_INSTANCE_ID) = TangemPayCard(
        id = id,
        productInstanceId = productInstanceId,
        cardStatus = TangemPayCard.Status.INACTIVE,
        hasPinCode = false,
        displayName = null,
        limit = null,
        frozenState = TangemPayCardFrozenState.Unfrozen,
        lastDigits = "",
        images = emptyList(),
        state = TangemPayCardState.Delivering,
        embossName = null,
        cardType = TangemPayCardType.PHYSICAL,
    )

    private companion object {
        val USER_WALLET_ID = UserWalletId("aabbcc")
        const val CARD_ID = "card"
        const val PRODUCT_INSTANCE_ID = "product_instance"
    }
}