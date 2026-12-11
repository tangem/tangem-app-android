package com.tangem.core.analytics.handlers.appsflyer

import com.appsflyer.deeplink.DeepLink
import com.appsflyer.deeplink.DeepLinkResult
import com.tangem.core.analytics.api.AppsFlyerDeepLink
import com.tangem.core.analytics.api.AppsFlyerDeepLinkHandler
import com.tangem.core.analytics.api.AppsFlyerLinkParamsHandler
import com.tangem.core.analytics.api.AppsFlyerResponseHandler
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class TangemAFDeepLinkListenerTest {

    private val deepLinkHandler: AppsFlyerDeepLinkHandler = mockk(relaxUnitFun = true)
    private val firstLinkParamsHandler: AppsFlyerLinkParamsHandler = mockk(relaxUnitFun = true)
    private val secondLinkParamsHandler: AppsFlyerLinkParamsHandler = mockk(relaxUnitFun = true)
    private val responseHandler: AppsFlyerResponseHandler = mockk(relaxUnitFun = true)

    private val listener = TangemAFDeepLinkListener(
        deepLinkHandler = deepLinkHandler,
        linkParamsHandlers = setOf(firstLinkParamsHandler, secondLinkParamsHandler),
        responseHandlers = setOf(responseHandler),
    )

    @BeforeEach
    fun resetMocks() {
        clearMocks(deepLinkHandler, firstLinkParamsHandler, secondLinkParamsHandler, responseHandler)
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN deep link result WHEN onDeepLinking THEN only a found link is handled`(model: OnDeepLinkingModel) {
        // Act
        listener.onDeepLinking(p0 = model.deepLinkResult)

        // Assert
        if (model.expected != null) {
            verify(exactly = 1) { deepLinkHandler.handle(deepLink = model.expected) }
            verify(exactly = 1) { firstLinkParamsHandler.handle(deepLink = model.expected) }
            verify(exactly = 1) { secondLinkParamsHandler.handle(deepLink = model.expected) }
        } else {
            verify(inverse = true) { deepLinkHandler.handle(deepLink = any()) }
            verify(inverse = true) { firstLinkParamsHandler.handle(deepLink = any()) }
            verify(inverse = true) { secondLinkParamsHandler.handle(deepLink = any()) }
        }
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN deep link result WHEN onDeepLinking THEN the response is reported after the link is handled`(
        model: OnDeepLinkingModel,
    ) {
        // Act
        listener.onDeepLinking(p0 = model.deepLinkResult)

        // Assert
        verify(exactly = 1) { responseHandler.onResponded() }
        if (model.expected != null) {
            verifyOrder {
                deepLinkHandler.handle(deepLink = model.expected)
                responseHandler.onResponded()
            }
        }
    }

    @Test
    fun `GIVEN a link params handler throws WHEN onDeepLinking THEN later handlers still run`() {
        // Arrange
        every { firstLinkParamsHandler.handle(deepLink = any()) } throws IllegalStateException("broken")
        val deepLinkResult = createFoundResult(
            deepLinkValue = null,
            afDp = null,
            refcode = null,
            campaign = null,
            uid = null,
            extraPromoCode = "SEEDLESS",
            deliveryPromoCode = null,
            isDeferred = false,
        )

        // Act
        listener.onDeepLinking(p0 = deepLinkResult)

        // Assert
        verify(exactly = 1) { secondLinkParamsHandler.handle(deepLink = any()) }
        verify(exactly = 1) { responseHandler.onResponded() }
    }

    private fun provideTestModels() = listOf(
        OnDeepLinkingModel(
            deepLinkResult = DeepLinkResult(null, null),
            expected = null,
        ),
        OnDeepLinkingModel(
            deepLinkResult = DeepLinkResult(null, DeepLinkResult.Error.NETWORK),
            expected = null,
        ),
        OnDeepLinkingModel(
            deepLinkResult = createFoundResult(
                deepLinkValue = "deep_link_value",
                afDp = "tangem://onboard-visa",
                refcode = "refcode",
                campaign = "campaign",
                uid = "uid",
                extraPromoCode = "SEEDLESS",
                deliveryPromoCode = "FREESHIP",
                isDeferred = true,
            ),
            expected = AppsFlyerDeepLink(
                deepLinkValue = "deep_link_value",
                afDp = "tangem://onboard-visa",
                deepLinkSub1 = "refcode",
                deepLinkSub2 = "campaign",
                deepLinkSub3 = "uid",
                deepLinkSub4 = "SEEDLESS",
                deepLinkSub5 = "FREESHIP",
                isDeferred = true,
            ),
        ),
        OnDeepLinkingModel(
            deepLinkResult = createFoundResult(
                deepLinkValue = null,
                afDp = null,
                refcode = null,
                campaign = null,
                uid = null,
                extraPromoCode = null,
                deliveryPromoCode = null,
                isDeferred = null,
            ),
            expected = AppsFlyerDeepLink(
                deepLinkValue = null,
                afDp = null,
                deepLinkSub1 = null,
                deepLinkSub2 = null,
                deepLinkSub3 = null,
                deepLinkSub4 = null,
                deepLinkSub5 = null,
                isDeferred = null,
            ),
        ),
    )

    data class OnDeepLinkingModel(
        val deepLinkResult: DeepLinkResult,
        val expected: AppsFlyerDeepLink?,
    )

    private fun createFoundResult(
        deepLinkValue: String?,
        afDp: String?,
        refcode: String?,
        campaign: String?,
        uid: String?,
        extraPromoCode: String?,
        deliveryPromoCode: String?,
        isDeferred: Boolean?,
    ): DeepLinkResult {
        val deepLink = mockk<DeepLink> {
            every { this@mockk.deepLinkValue } returns deepLinkValue
            every { getStringValue("af_dp") } returns afDp
            every { getStringValue("deep_link_sub1") } returns refcode
            every { getStringValue("deep_link_sub2") } returns campaign
            every { getStringValue("deep_link_sub3") } returns uid
            every { getStringValue("deep_link_sub4") } returns extraPromoCode
            every { getStringValue("deep_link_sub5") } returns deliveryPromoCode
            every { this@mockk.isDeferred } returns isDeferred
            every { clickEvent } returns null
        }

        return mockk {
            every { status } returns DeepLinkResult.Status.FOUND
            every { this@mockk.deepLink } returns deepLink
        }
    }
}