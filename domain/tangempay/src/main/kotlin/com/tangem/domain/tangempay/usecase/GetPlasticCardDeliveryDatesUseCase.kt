package com.tangem.domain.tangempay.usecase

import arrow.core.Either
import arrow.core.right
import com.tangem.domain.models.tangempay.TangemPayCard
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.domain.tangempay.model.OrderDetails
import com.tangem.domain.tangempay.model.TangemPayOrder
import com.tangem.domain.tangempay.order.TangemPayOrderRepository
import com.tangem.domain.tangempay.utils.PlasticCardDeliveryDateCalculator
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.joda.time.DateTime
import org.joda.time.DateTimeZone
import org.joda.time.LocalDate

class GetPlasticCardDeliveryDatesUseCase(
    private val orderRepository: TangemPayOrderRepository,
) {

    private val mutex = Mutex()
    private val loadedDatesByWallet = mutableMapOf<UserWalletId, LoadedDates>()

    suspend operator fun invoke(
        userWalletId: UserWalletId,
        cards: List<TangemPayCard>,
        zone: DateTimeZone = DateTimeZone.getDefault(),
    ): Either<TangemPayApiError, Map<String, LocalDate?>> {
        val key = LoadedDatesKey(cards = cards.mapTo(mutableSetOf()) { it.id to it.productInstanceId }, zone = zone)
        return mutex.withLock {
            val loaded = loadedDatesByWallet[userWalletId]?.takeIf { it.key == key }
            loaded?.dates?.right() ?: loadDates(userWalletId = userWalletId, cards = cards, zone = zone)
                .onRight { dates -> loadedDatesByWallet[userWalletId] = LoadedDates(key = key, dates = dates) }
        }
    }

    private suspend fun loadDates(
        userWalletId: UserWalletId,
        cards: List<TangemPayCard>,
        zone: DateTimeZone,
    ): Either<TangemPayApiError, Map<String, LocalDate?>> {
        return orderRepository.findOrders(
            userWalletId = userWalletId,
            types = PLASTIC_ORDER_TYPES,
            statuses = NOT_CANCELED_STATUSES,
        ).map { orders ->
            val plasticOrders = orders.mapNotNull { it.toPlasticOrderOrNull() }
            cards.associate { card ->
                val createdAt = plasticOrders.findFor(card)?.createdAt
                card.id to createdAt?.let { PlasticCardDeliveryDateCalculator.expectedDate(it, zone) }
            }
        }
    }

    private fun List<PlasticOrder>.findFor(card: TangemPayCard): PlasticOrder? {
        return firstOrNull { it.productInstanceId == card.productInstanceId }
            ?: maxByOrNull { it.createdAt?.millis ?: Long.MIN_VALUE }
    }

    private fun TangemPayOrder.toPlasticOrderOrNull(): PlasticOrder? {
        val productInstanceId = when (val details = details) {
            is OrderDetails.CardIssuePlastic -> details.productInstanceId
            is OrderDetails.CardReissuePlastic -> details.productInstanceId
            else -> return null
        }
        return PlasticOrder(productInstanceId = productInstanceId, createdAt = createdAt)
    }

    private data class PlasticOrder(val productInstanceId: String?, val createdAt: DateTime?)

    private data class LoadedDatesKey(val cards: Set<Pair<String, String>>, val zone: DateTimeZone)

    private data class LoadedDates(val key: LoadedDatesKey, val dates: Map<String, LocalDate?>)

    private companion object {
        val PLASTIC_ORDER_TYPES = setOf(
            TangemPayOrder.Type.CARD_ISSUE_PLASTIC,
            TangemPayOrder.Type.CARD_REISSUE_PLASTIC,
        )

        val NOT_CANCELED_STATUSES = setOf(
            TangemPayOrder.Status.NEW,
            TangemPayOrder.Status.PROCESSING,
            TangemPayOrder.Status.COMPLETED,
        )
    }
}