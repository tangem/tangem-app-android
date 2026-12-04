package com.tangem.store.features.adoffer.impl

import android.net.Uri
import com.google.common.truth.Truth.assertThat
import com.tangem.store.features.adoffer.api.AdOfferFeatureToggles
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

internal class DefaultAdOfferKeyReceiverTest {

    private val featureToggles: AdOfferFeatureToggles = mockk()
    private val service: DefaultAdOfferService = mockk(relaxUnitFun = true)

    private val receiver = DefaultAdOfferKeyReceiver(featureToggles = featureToggles, service = service)

    @BeforeEach
    fun setUp() {
        clearMocks(featureToggles, service)
        every { featureToggles.isAdLinkOfferEnabled } returns true
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Handle {

        @Test
        fun `GIVEN offer key WHEN handle THEN key is passed to the service and taken`() {
            // Act
            val actual = receiver.handle(OFFER_KEY)

            // Assert
            assertThat(actual).isTrue()
            verify(exactly = 1) { service.receive(adOfferKey(OFFER_KEY)) }
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN value the feature does not take WHEN handle THEN key is neither passed nor taken`(
            model: RejectedValueModel,
        ) {
            // Arrange
            every { featureToggles.isAdLinkOfferEnabled } returns model.isToggleEnabled

            // Act
            val actual = receiver.handle(model.value)

            // Assert
            assertThat(actual).isFalse()
            verify(exactly = 0) { service.receive(any()) }
        }

        private fun provideTestModels() = listOf(
            RejectedValueModel(name = "toggle off", isToggleEnabled = false),
            RejectedValueModel(name = "value out of key format", value = "offer_"),
            RejectedValueModel(name = "key with surrounding spaces", value = " $OFFER_KEY "),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ReceiveMarketingLink {

        @Test
        fun `GIVEN marketing link with offer key WHEN receiveMarketingLink THEN key is passed to the service`() {
            // Act
            receiver.receiveMarketingLink(link())

            // Assert
            verify(exactly = 1) { service.receive(adOfferKey(OFFER_KEY)) }
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN link the feature does not take WHEN receiveMarketingLink THEN nothing is passed`(
            model: RejectedLinkModel,
        ) {
            // Arrange
            every { featureToggles.isAdLinkOfferEnabled } returns model.isToggleEnabled
            val link = link(scheme = model.scheme, host = model.host, deepLinkValue = model.deepLinkValue)

            // Act
            receiver.receiveMarketingLink(link)

            // Assert
            verify(exactly = 0) { service.receive(any()) }
        }

        private fun provideTestModels() = listOf(
            RejectedLinkModel(name = "toggle off", isToggleEnabled = false),
            RejectedLinkModel(name = "another host", host = "promo_page"),
            RejectedLinkModel(name = "web link", scheme = "https"),
            RejectedLinkModel(name = "opaque wc link", scheme = "wc", host = null),
            RejectedLinkModel(name = "no deep_link_value", deepLinkValue = null),
            RejectedLinkModel(name = "not an offer key", deepLinkValue = "tpay_for_oxford"),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class OnResponded {

        @Test
        fun `GIVEN toggle on WHEN onResponded THEN the service learns AppsFlyer has responded`() {
            // Act
            receiver.onResponded()

            // Assert
            verify(exactly = 1) { service.onAppsFlyerResponded() }
        }

        @Test
        fun `GIVEN toggle off WHEN onResponded THEN the service is not told`() {
            // Arrange
            every { featureToggles.isAdLinkOfferEnabled } returns false

            // Act
            receiver.onResponded()

            // Assert
            verify(exactly = 0) { service.onAppsFlyerResponded() }
        }
    }

    private fun link(
        scheme: String = MARKETING_LINK_SCHEME,
        host: String? = MARKETING_LINK_HOST,
        deepLinkValue: String? = OFFER_KEY,
    ): Uri = mockk {
        every { this@mockk.scheme } returns scheme
        every { this@mockk.host } returns host
        if (host == null) {
            every { getQueryParameter(any()) } throws UnsupportedOperationException()
        } else {
            every { getQueryParameter("deep_link_value") } returns deepLinkValue
        }
    }

    private fun adOfferKey(value: String) = requireNotNull(AdOfferKey.from(value))

    data class RejectedValueModel(
        val name: String,
        val value: String = OFFER_KEY,
        val isToggleEnabled: Boolean = true,
    ) {
        override fun toString(): String = name
    }

    data class RejectedLinkModel(
        val name: String,
        val scheme: String = MARKETING_LINK_SCHEME,
        val host: String? = MARKETING_LINK_HOST,
        val deepLinkValue: String? = OFFER_KEY,
        val isToggleEnabled: Boolean = true,
    ) {
        override fun toString(): String = name
    }

    private companion object {
        const val OFFER_KEY = "offer_tron_swap"
        const val MARKETING_LINK_SCHEME = "tangem"
        const val MARKETING_LINK_HOST = "marketing"
    }
}