package com.tangem.core.navigation.review

class DummyReviewManager : ReviewManager {
    override fun request(onUnavailable: () -> Unit) = onUnavailable()
}