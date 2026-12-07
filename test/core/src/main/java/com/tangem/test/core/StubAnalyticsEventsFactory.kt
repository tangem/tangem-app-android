package com.tangem.test.core

import com.tangem.core.analytics.models.AnalyticsEvent
import java.lang.reflect.Proxy
import java.util.Objects

/**
 * Stands in for an `External*AnalyticsEvents` factory whose events are internal to their owner feature.
 *
 * Every call returns a plain [AnalyticsEvent] named after the method, with the arguments as params, so a
 * consumer test builds the expected events with the same stub and compares them by value:
 * `assertThat(sent).containsExactly(events.onboardingStarted(source))`. The real ids and params are
 * covered by the owner's event tests.
 */
inline fun <reified T : Any> stubAnalyticsEventsFactory(): T {
    val type = T::class.java
    val proxy = Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { self, method, args ->
        when (method.name) {
            "equals" -> self === args?.firstOrNull()
            "hashCode" -> System.identityHashCode(self)
            "toString" -> "Stub ${type.simpleName}"
            else -> AnalyticsEvent(
                category = type.simpleName,
                event = method.name,
                params = args.orEmpty().withIndex().associate { (index, arg) -> "arg$index" to Objects.toString(arg) },
            )
        }
    }
    return type.cast(proxy)
}