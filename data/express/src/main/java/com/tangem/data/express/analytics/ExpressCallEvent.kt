package com.tangem.data.express.analytics

import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.data.express.analytics.ExpressCallAnalyticsTracker.ExpressCall

class ExpressCallEvent(
    call: ExpressCall,
    result: String,
    durationMillis: Long,
) : AnalyticsEvent(
    category = "Swap",
    event = "Express Call",
    params = mapOf(
        "Flow" to call.flow.value,
        "Endpoint" to call.endpoint.value,
        "Provider" to call.providerId,
        "From Network" to call.fromNetwork,
        "To Network" to call.toNetwork,
        "Result" to result,
        "Duration" to durationMillis.toString(),
    ),
)