package com.tangem.features.onramp.deeplink

import com.tangem.features.onramp.OnrampFeatureEntry
import com.tangem.features.onramp.entry.OnrampInnerRoute
import com.tangem.common.routing.deeplink.OnrampDeeplinkTarget
import com.tangem.common.routing.deeplink.resolveOnrampDeeplinkTarget
import com.tangem.core.navigation.deeplink.DeepLinkHandler
import com.tangem.core.navigation.deeplink.DeepLinkRequest
import com.tangem.features.onramp.success.OnrampSuccessScreenTrigger
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.launch
import javax.inject.Inject

internal class DefaultOnrampDeepLinkHandler @Inject constructor(
    private val onrampSuccessScreenTrigger: OnrampSuccessScreenTrigger,
    private val conciergeWaitlistTrigger: ConciergeWaitlistTrigger,
) : DeepLinkHandler, OnrampDeepLinkHandler {

    override fun handle(request: DeepLinkRequest) {
        when (val target = resolveOnrampDeeplinkTarget(request.queryParams)) {
            is OnrampDeeplinkTarget.Transaction -> {
                // finish current onramp flow and show onramp success screen
                request.router.navigate(
                    transformer = { stack ->
                        stack.filterNot { it is OnrampFeatureEntry.Onramp || it is OnrampInnerRoute.Success } +
                            OnrampInnerRoute.Success(target.txId)
                    },
                )
            }
            is OnrampDeeplinkTarget.Redirect -> {
                request.scope.launch { onrampSuccessScreenTrigger.triggerOnrampSuccess(target.isSuccess) }
            }
            OnrampDeeplinkTarget.ConciergeWaitlist -> {
                request.scope.launch { conciergeWaitlistTrigger.triggerOpenWaitlist() }
            }
            OnrampDeeplinkTarget.Invalid -> {
                TangemLogger.e(
                    """
                       Invalid parameters for ONRAMP deeplink
                       |- Params: ${request.queryParams}
                    """.trimIndent(),
                )
            }
        }
    }
}