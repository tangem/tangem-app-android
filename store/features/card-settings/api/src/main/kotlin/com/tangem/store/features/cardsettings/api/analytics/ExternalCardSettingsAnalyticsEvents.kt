package com.tangem.store.features.cardsettings.api.analytics

import com.tangem.core.analytics.models.AnalyticsEvent

interface ExternalCardSettingsAnalyticsEvents {

    fun newAccessCodeScreenOpened(): AnalyticsEvent
}