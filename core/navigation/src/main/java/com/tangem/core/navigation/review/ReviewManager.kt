package com.tangem.core.navigation.review

/**
 * Interface to manage in-app review requests.
 */
interface ReviewManager {

    /**
     * Requests an in-app review flow.
     *
     * The store may silently skip showing the review dialog (quota, app not installed from the store), so a
     * completed request does not mean the user saw anything. [onUnavailable] is invoked only when the flow
     * can't be started at all, e.g. the store review API is missing or failed.
     */
    fun request(onUnavailable: () -> Unit)
}