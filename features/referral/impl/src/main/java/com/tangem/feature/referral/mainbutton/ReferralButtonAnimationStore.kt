package com.tangem.feature.referral.mainbutton

import androidx.datastore.preferences.core.longPreferencesKey
import com.tangem.datasource.local.preferences.AppPreferencesStore
import com.tangem.datasource.local.preferences.utils.getSyncOrNull
import com.tangem.datasource.local.preferences.utils.store
import com.tangem.utils.time.CurrentTimeProvider
import javax.inject.Inject
import kotlin.time.Duration.Companion.days

internal class ReferralButtonAnimationStore @Inject constructor(
    private val appPreferencesStore: AppPreferencesStore,
    private val currentTimeProvider: CurrentTimeProvider,
) {

    suspend fun isAnimationDue(): Boolean {
        val shownAt = appPreferencesStore.getSyncOrNull(ANIMATION_SHOWN_AT_KEY) ?: return true
        return currentTimeProvider.nowMillis() - shownAt >= ANIMATION_INTERVAL.inWholeMilliseconds
    }

    suspend fun markAnimationShown() {
        appPreferencesStore.store(ANIMATION_SHOWN_AT_KEY, currentTimeProvider.nowMillis())
    }

    private companion object {
        val ANIMATION_SHOWN_AT_KEY = longPreferencesKey(name = "referralMainButtonAnimationShownAt")
        val ANIMATION_INTERVAL = 7.days
    }
}