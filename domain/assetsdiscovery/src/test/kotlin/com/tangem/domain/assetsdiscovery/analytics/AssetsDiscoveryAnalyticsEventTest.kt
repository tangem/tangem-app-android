package com.tangem.domain.assetsdiscovery.analytics

import com.google.common.truth.Truth.assertThat
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class AssetsDiscoveryAnalyticsEventTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN an assets discovery event WHEN built THEN id and params match the spec`(model: EventModel) {
        // Act
        val actual = EventSpec(id = model.event.id, params = model.event.params)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    private fun provideTestModels() = listOf(
        EventModel(
            event = AssetsDiscoveryAnalyticsEvent.SyncStarted(),
            expected = EventSpec(id = "[Token Sync] Sync Started"),
        ),
        EventModel(
            event = AssetsDiscoveryAnalyticsEvent.SyncCompleted(),
            expected = EventSpec(id = "[Token Sync] Sync Completed"),
        ),
        EventModel(
            event = AssetsDiscoveryAnalyticsEvent.ButtonManageTokens(),
            expected = EventSpec(id = "[Token Sync] Button - Manage Tokens"),
        ),
        EventModel(
            event = AssetsDiscoveryAnalyticsEvent.ButtonCloseBanner(),
            expected = EventSpec(id = "[Token Sync] Button - Close Banner"),
        ),
    )

    internal data class EventModel(val event: AssetsDiscoveryAnalyticsEvent, val expected: EventSpec)

    internal data class EventSpec(val id: String, val params: Map<String, String> = emptyMap())
}