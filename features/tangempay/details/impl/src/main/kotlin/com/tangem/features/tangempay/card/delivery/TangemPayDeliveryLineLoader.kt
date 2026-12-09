package com.tangem.features.tangempay.card.delivery

import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.account.PaymentAccountStatusValue
import com.tangem.domain.models.tangempay.TangemPayCard
import com.tangem.domain.models.tangempay.TangemPayCardState
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.usecase.GetPlasticCardDeliveryDatesUseCase
import com.tangem.features.tangempay.TangemPayFeatureToggles
import com.tangem.features.tangempay.details.impl.R
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.mapNotNull
import org.joda.time.LocalDate
import java.util.Locale
import javax.inject.Inject

private const val TAG = "TangemPayDeliveryLineLoader"

internal class TangemPayDeliveryLineLoader @Inject constructor(
    private val getPlasticCardDeliveryDatesUseCase: GetPlasticCardDeliveryDatesUseCase,
    private val tangemPayFeatureToggles: TangemPayFeatureToggles,
    private val textLocaleResolver: TangemPayDeliveryTextLocaleResolver,
) {

    private val logger = TangemLogger.withTag(TAG)

    fun observe(statuses: Flow<AccountStatus.Payment>): Flow<Map<String, TextReference>> {
        if (!tangemPayFeatureToggles.isPlasticDeliveryDateEnabled) return flowOf(emptyMap())

        return flow {
            emit(emptyMap())
            var loadedKey: RequestKey? = null
            statuses
                .mapNotNull { it.toDeliveryRequestOrNull() }
                .conflate()
                .collect { request ->
                    if (request.key == loadedKey) return@collect
                    if (request.cards.isEmpty()) {
                        loadedKey = request.key
                        emit(emptyMap())
                        return@collect
                    }
                    getPlasticCardDeliveryDatesUseCase(
                        userWalletId = request.userWalletId,
                        cards = request.cards,
                    ).fold(
                        ifLeft = { error ->
                            logger.e("Plastic card delivery dates are unavailable: $error")
                            emit(request.cards.associate { card -> card.id to usualTimeLine() })
                        },
                        ifRight = { dates ->
                            loadedKey = request.key
                            val today = LocalDate.now()
                            val locale = textLocaleResolver.localeOf(R.string.tangempay_card_delivery_expected_date)
                            emit(request.cards.associate { card -> card.id to dates[card.id].toLine(today, locale) })
                        },
                    )
                }
        }
    }

    private fun AccountStatus.Payment.toDeliveryRequestOrNull(): DeliveryRequest? {
        val loaded = value as? PaymentAccountStatusValue.Loaded ?: return null
        if (loaded.source == StatusSource.CACHE) return null
        return DeliveryRequest(
            userWalletId = account.userWalletId,
            cards = loaded.cards.filter { it.state == TangemPayCardState.Delivering && !it.isPlaceholder },
        )
    }

    private fun LocalDate?.toLine(today: LocalDate, locale: Locale): TextReference {
        if (this == null) return usualTimeLine()
        val formattedDate = TangemPayDeliveryDateFormatter.format(date = this, today = today, locale = locale)
        return resourceReference(
            id = R.string.tangempay_card_delivery_expected_date,
            formatArgs = wrappedList(formattedDate),
        )
    }

    private fun usualTimeLine(): TextReference = resourceReference(R.string.tangempay_card_delivery_usual_time)

    private data class DeliveryRequest(val userWalletId: UserWalletId, val cards: List<TangemPayCard>) {
        val key: RequestKey
            get() = RequestKey(
                userWalletId = userWalletId,
                cards = cards.mapTo(mutableSetOf()) { it.id to it.productInstanceId },
            )
    }

    private data class RequestKey(val userWalletId: UserWalletId, val cards: Set<Pair<String, String>>)
}