package com.tangem.store.features.cardsettings.impl.common

import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.store.features.cardsettings.api.analytics.ExternalCardSettingsAnalyticsEvents
import javax.inject.Inject

internal class DefaultExternalCardSettingsAnalyticsEvents @Inject constructor() : ExternalCardSettingsAnalyticsEvents {

    override fun newAccessCodeScreenOpened(): AnalyticsEvent = CardSettingsAnalyticsEvent.NewAccessCodeScreenOpened()
}