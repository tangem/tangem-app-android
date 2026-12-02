package com.tangem.feature.tokendetails.presentation.tokendetails.state.components

import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import com.tangem.common.ui.components.currency.icon.converter.CryptoCurrencyToIconStateConverter
import androidx.compose.ui.unit.dp
import com.tangem.common.ui.notifications.MessageBannerUM
import com.tangem.core.ui.components.notifications.CurrencyNotificationConfig
import com.tangem.core.ui.components.notifications.NotificationConfig
import com.tangem.core.ui.ds2.image.TangemIconUM
import com.tangem.core.ui.ds2.messagebanner.TangemMessageBanner
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.res.generated.icons.*
import com.tangem.core.ui.extensions.stringResourceSafe
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.res.TangemTheme
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.features.tokendetails.impl.R

@Immutable
internal sealed interface ExchangeStatusNotification {

    sealed class CommonNotification(val messageUM: MessageBannerUM) : ExchangeStatusNotification

    @Deprecated("Use one in ExpressNotificationsUM")
    data class NeedVerification(val onGoToProviderClick: () -> Unit) : CommonNotification(
        messageUM = MessageBannerUM(
            id = "express_need_verification",
            title = resourceReference(R.string.express_exchange_notification_verification_title),
            description = resourceReference(R.string.express_exchange_notification_verification_text),
            variant = TangemMessageBanner.Variant.Light,
            icon = TangemIconUM.Icon(
                imageVector = Icons.ic_warning_20_filled,
                tintReference = { TangemTheme.colors3.icon.status.warning },
            ),
            iconSize = 20.dp,
            secondaryButton = TangemMessageBanner.Button(
                text = resourceReference(R.string.common_go_to_provider),
                onClick = onGoToProviderClick,
            ),
        ),
    )

    @Deprecated("Use one in ExpressNotificationsUM")
    data class Failed(val onGoToProviderClick: () -> Unit) : CommonNotification(
        messageUM = MessageBannerUM(
            id = "express_failed",
            title = resourceReference(R.string.express_exchange_notification_failed_title),
            description = resourceReference(R.string.express_exchange_notification_failed_text),
            variant = TangemMessageBanner.Variant.Error,
            icon = TangemIconUM.Icon(
                imageVector = Icons.ic_error_20_filled,
                tintReference = { TangemTheme.colors3.icon.status.error },
            ),
            iconSize = 20.dp,
            secondaryButton = TangemMessageBanner.Button(
                text = resourceReference(R.string.common_go_to_provider),
                onClick = onGoToProviderClick,
            ),
        ),
    )

    data class LongTimeExchange(
        private val onGoToProviderClick: () -> Unit,
        private val providerName: String,
    ) : CommonNotification(
        messageUM = MessageBannerUM(
            id = "express_long_time_exchange",
            title = resourceReference(R.string.express_exchange_notification_long_transaction_time_title),
            description = resourceReference(R.string.express_exchange_notification_long_transaction_time_text),
            variant = TangemMessageBanner.Variant.Light,
            icon = TangemIconUM.Icon(
                imageVector = Icons.ic_warning_20_filled,
                tintReference = { TangemTheme.colors3.icon.status.warning },
            ),
            iconSize = 20.dp,
            secondaryButton = TangemMessageBanner.Button(
                text = resourceReference(R.string.provider_name_support, wrappedList(providerName)),
                onClick = onGoToProviderClick,
            ),
        ),
    )

    data class TokenRefunded(
        val cryptoCurrency: CryptoCurrency,
        val onReadMoreClick: () -> Unit,
        val onGoToTokenClick: () -> Unit,
    ) : ExchangeStatusNotification {

        val config = CurrencyNotificationConfig(
            title = resourceReference(
                id = R.string.express_exchange_notification_refund_title,
                formatArgs = wrappedList(cryptoCurrency.symbol, cryptoCurrency.network.name),
            ),
            subtitle = CurrencyNotificationConfig.AnnotatedSubtitle(
                valueProvider = {
                    val linkText = stringResourceSafe(R.string.common_read_more)
                    val fullString = stringResourceSafe(
                        R.string.express_exchange_notification_refund_text,
                        cryptoCurrency.symbol,
                        linkText,
                    )

                    val linkTextPosition = fullString.length - linkText.length

                    buildAnnotatedString {
                        withStyle(SpanStyle(TangemTheme.colors3.text.secondary)) {
                            append(fullString.substring(0, linkTextPosition))
                        }

                        withStyle(SpanStyle(TangemTheme.colors3.text.accent.blue)) {
                            append(fullString.substring(linkTextPosition, fullString.length))
                        }
                    }
                },
                onClick = { value, position ->
                    val readMoreStyle = requireNotNull(value.spanStyles.getOrNull(1))
                    if (position in readMoreStyle.start..readMoreStyle.end) {
                        onReadMoreClick()
                    }
                },
            ),
            tokenIconState = CryptoCurrencyToIconStateConverter().convert(cryptoCurrency),
            buttonsState = NotificationConfig.ButtonsState.SecondaryButtonConfig(
                text = resourceReference(R.string.common_go_to_token),
                onClick = onGoToTokenClick,
            ),
        )
    }
}