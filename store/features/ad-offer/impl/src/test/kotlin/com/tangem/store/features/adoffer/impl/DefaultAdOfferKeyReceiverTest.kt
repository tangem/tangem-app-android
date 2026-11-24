package com.tangem.store.features.adoffer.impl

import android.net.Uri
import com.google.common.truth.Truth.assertThat
import com.tangem.store.features.adoffer.api.AdOfferFeatureToggles
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.TestAppCoroutineScope
import io.mockk.clearMocks
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

internal class DefaultAdOfferKeyReceiverTest {

    private val featureToggles: AdOfferFeatureToggles = mockk()
    private val keyStore: AdOfferKeyStore = mockk(relaxUnitFun = true)

    private val receiver = DefaultAdOfferKeyReceiver(
        featureToggles = featureToggles,
        keyStore = keyStore,
        appCoroutineScope = TestAppCoroutineScope(),
    )

    @BeforeEach
    fun setUp() {
        clearMocks(featureToggles, keyStore)
        every { featureToggles.isAdLinkOfferEnabled } returns true
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Receive {

        @Test
        fun `GIVEN offer key WHEN receive THEN key is stored and taken`() = runTest {
            // Act
            val actual = receiver.receive(OFFER_KEY)

            // Assert
            assertThat(actual).isTrue()
            coVerify(exactly = 1) { keyStore.save(adOfferKey(OFFER_KEY)) }
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN value the feature does not take WHEN receive THEN key is neither stored nor taken`(
            model: RejectedValueModel,
        ) = runTest {
            // Arrange
            every { featureToggles.isAdLinkOfferEnabled } returns model.isToggleEnabled

            // Act
            val actual = receiver.receive(model.value)

            // Assert
            assertThat(actual).isFalse()
            coVerify(exactly = 0) { keyStore.save(any()) }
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
        fun `GIVEN marketing link with offer key WHEN receiveMarketingLink THEN key is stored`() = runTest {
            // Act
            receiver.receiveMarketingLink(link())

            // Assert
            coVerify(exactly = 1) { keyStore.save(adOfferKey(OFFER_KEY)) }
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN link the feature does not take WHEN receiveMarketingLink THEN nothing is stored`(
            model: RejectedLinkModel,
        ) = runTest {
            // Arrange
            every { featureToggles.isAdLinkOfferEnabled } returns model.isToggleEnabled
            val link = link(scheme = model.scheme, host = model.host, deepLinkValue = model.deepLinkValue)

            // Act
            receiver.receiveMarketingLink(link)

            // Assert
            coVerify(exactly = 0) { keyStore.save(any()) }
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