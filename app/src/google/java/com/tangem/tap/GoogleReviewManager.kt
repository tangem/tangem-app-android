package com.tangem.tap

import com.google.android.play.core.review.ReviewManagerFactory
import com.tangem.core.decompose.utils.ForegroundActivityProvider
import com.tangem.core.navigation.review.ReviewManager
import com.tangem.utils.logging.TangemLogger

/**
 * Implementation of [ReviewManager] for Google Play Store.
 */
internal class GoogleReviewManager(
    private val foregroundActivityProvider: ForegroundActivityProvider,
) : ReviewManager {

    override fun request(onUnavailable: () -> Unit) {
        val activity = foregroundActivityProvider.foregroundActivity ?: return onUnavailable()
        val reviewManager = ReviewManagerFactory.create(activity)

        reviewManager.requestReviewFlow().addOnCompleteListener { requestTask ->
            if (!requestTask.isSuccessful) {
                TangemLogger.e("Unable to request review flow", requestTask.exception)
                onUnavailable()
                return@addOnCompleteListener
            }

            reviewManager.launchReviewFlow(activity, requestTask.result).addOnCompleteListener { launchTask ->
                if (!launchTask.isSuccessful) {
                    TangemLogger.e("Unable to launch review flow", launchTask.exception)
                    onUnavailable()
                }
            }
        }
    }
}