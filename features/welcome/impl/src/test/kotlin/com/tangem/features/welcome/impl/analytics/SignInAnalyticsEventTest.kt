package com.tangem.features.welcome.impl.analytics

import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.analytics.models.CardContextExcluded
import com.tangem.core.analytics.models.MobileContextExcluded
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class SignInAnalyticsEventTest {

    private val externalEvents = DefaultExternalSignInAnalyticsEvents()

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN a sign in event WHEN built THEN id, params and wallet context exclusion match the spec`(
        model: EventModel,
    ) {
        // Act
        val actual = EventSpec(
            id = model.event.id,
            params = model.event.params,
            isCardContextExcluded = model.event.let { it is CardContextExcluded && it.isTrackingContextExcluded },
            isMobileContextExcluded = model.event.let { it is MobileContextExcluded && it.isTrackingContextExcluded },
        )

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    private fun provideTestModels() = listOf(
        EventModel(
            name = "screen opened",
            event = SignInAnalyticsEvent.ScreenOpened(walletsCount = 2),
            expected = EventSpec(
                id = "[Sign In] Sign In Screen Opened",
                params = mapOf("Wallets Count" to "2"),
                isCardContextExcluded = true,
                isMobileContextExcluded = true,
            ),
        ),
        EventModel(
            name = "biometric sign in",
            event = externalEvents.buttonBiometricSignIn(),
            expected = EventSpec(id = "[Sign In] Button - Biometric Sign In"),
        ),
        EventModel(
            name = "unlock all with biometric",
            event = SignInAnalyticsEvent.ButtonUnlockAllWithBiometric(),
            expected = EventSpec(
                id = "[Sign In] Button - Unlock All With Biometric",
                isMobileContextExcluded = true,
            ),
        ),
        EventModel(
            name = "biometric updated from unlock all",
            event = SignInAnalyticsEvent.ErrorBiometricUpdated(isFromUnlockAll = true),
            expected = EventSpec(
                id = "[Sign In] Error - Biometric Updated",
                isCardContextExcluded = true,
                isMobileContextExcluded = true,
            ),
        ),
        EventModel(
            name = "biometric updated from one wallet",
            event = SignInAnalyticsEvent.ErrorBiometricUpdated(isFromUnlockAll = false),
            expected = EventSpec(id = "[Sign In] Error - Biometric Updated"),
        ),
        EventModel(
            name = "wallet",
            event = SignInAnalyticsEvent.ButtonWallet(
                signInType = AnalyticsParam.SignInType.Biometric,
                walletsCount = 3,
            ),
            expected = EventSpec(
                id = "[Sign In] Button - Wallet",
                params = mapOf("Wallets Count" to "3", "Sign in type" to "Biometric"),
            ),
        ),
        EventModel(
            name = "add wallet",
            event = externalEvents.buttonAddWallet(AnalyticsParam.ScreensSources.Settings),
            expected = EventSpec(
                id = "[Sign In] Button - Add Wallet",
                params = mapOf("Source" to "Settings"),
                isCardContextExcluded = true,
                isMobileContextExcluded = true,
            ),
        ),
    )

    internal data class EventModel(val name: String, val event: AnalyticsEvent, val expected: EventSpec) {
        override fun toString(): String = name
    }

    internal data class EventSpec(
        val id: String,
        val params: Map<String, String> = emptyMap(),
        val isCardContextExcluded: Boolean = false,
        val isMobileContextExcluded: Boolean = false,
    )
}