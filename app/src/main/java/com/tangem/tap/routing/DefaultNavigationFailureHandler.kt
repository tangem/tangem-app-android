package com.tangem.tap.routing

import com.tangem.core.analytics.api.AnalyticsExceptionHandler
import com.tangem.core.analytics.models.ExceptionAnalyticsEvent
import com.tangem.core.decompose.di.GlobalUiMessageSender
import com.tangem.core.navigation.impl.router.NavigationFailureHandler
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.SnackbarMessage
import com.tangem.utils.logging.TangemLogger
import javax.inject.Inject

internal class DefaultNavigationFailureHandler @Inject constructor(
    @GlobalUiMessageSender private val uiMessageSender: UiMessageSender,
    private val analyticsExceptionHandler: AnalyticsExceptionHandler,
) : NavigationFailureHandler {

    private val logger = TangemLogger.withTag("Router")

    override fun onNavigationFailed(errorMessage: String) {
        analyticsExceptionHandler.sendException(ExceptionAnalyticsEvent(RuntimeException(errorMessage)))
        logger.e(errorMessage)

        uiMessageSender.send(
            SnackbarMessage(
                message = resourceReference(R.string.common_unknown_error),
                duration = SnackbarMessage.Duration.Indefinite,
                actionLabel = resourceReference(R.string.common_ok),
                action = {},
            ),
        )
    }
}