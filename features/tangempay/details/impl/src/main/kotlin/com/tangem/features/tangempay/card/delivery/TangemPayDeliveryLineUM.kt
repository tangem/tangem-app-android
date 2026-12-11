package com.tangem.features.tangempay.card.delivery

import androidx.compose.runtime.Immutable
import com.tangem.core.ui.extensions.TextReference

@Immutable
internal sealed interface TangemPayDeliveryLineUM {

    data object Loading : TangemPayDeliveryLineUM

    data class Text(val text: TextReference) : TangemPayDeliveryLineUM
}

internal fun Map<String, TextReference>.deliveryLineOf(cardId: String): TangemPayDeliveryLineUM =
    get(cardId)?.let(TangemPayDeliveryLineUM::Text) ?: TangemPayDeliveryLineUM.Loading