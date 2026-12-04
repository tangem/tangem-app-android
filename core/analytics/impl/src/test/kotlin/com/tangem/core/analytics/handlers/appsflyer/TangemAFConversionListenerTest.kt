package com.tangem.core.analytics.handlers.appsflyer

import com.tangem.core.analytics.api.AppsFlyerConversionDataHandler
import com.tangem.core.analytics.api.AppsFlyerDeepLink
import com.tangem.core.analytics.api.AppsFlyerLinkParamsHandler
import com.tangem.core.analytics.api.AppsFlyerResponseHandler
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

/**
[REDACTED_AUTHOR]
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class TangemAFConversionListenerTest {

    private val firstHandler: AppsFlyerConversionDataHandler = mockk(relaxUnitFun = true)
    private val secondHandler: AppsFlyerConversionDataHandler = mockk(relaxUnitFun = true)
    private val googleAdsConversionDataReporter: GoogleAdsConversionDataReporter = mockk(relaxUnitFun = true)
    private val firstLinkParamsHandler: AppsFlyerLinkParamsHandler = mockk(relaxUnitFun = true)
    private val secondLinkParamsHandler: AppsFlyerLinkParamsHandler = mockk(relaxUnitFun = true)
    private val responseHandler: AppsFlyerResponseHandler = mockk(relaxUnitFun = true)
    private val listener = TangemAFConversionListener(
        googleAdsConversionDataReporter = googleAdsConversionDataReporter,
        conversionDataHandlers = setOf(firstHandler, secondHandler),
        linkParamsHandlers = setOf(firstLinkParamsHandler, secondLinkParamsHandler),
        responseHandlers = setOf(responseHandler),
    )

    @AfterEach
    fun tearDown() {
        clearMocks(
            googleAdsConversionDataReporter,
            firstHandler,
            secondHandler,
            firstLinkParamsHandler,
            secondLinkParamsHandler,
            responseHandler,
        )
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN conversion data WHEN onConversionDataSuccess THEN the response is reported after the handlers`(
        model: OnConversionDataSuccessModel,
    ) {
        // Act
        listener.onConversionDataSuccess(p0 = model.params)

        // Assert
        verify(exactly = 1) { responseHandler.onResponded() }
        if (model.shouldHandle) {
            verifyOrder {
                firstHandler.handle(conversionData = model.params!!)
                responseHandler.onResponded()
            }
        }
    }

    @Test
    fun `GIVEN conversion failure WHEN onConversionDataFail THEN the response is reported`() {
        // Act
        listener.onConversionDataFail(p0 = "Launch status code: 404")

        // Assert
        verify(exactly = 1) { responseHandler.onResponded() }
    }

    @ParameterizedTest
    @ProvideTestModels
    fun onConversionDataSuccess(model: OnConversionDataSuccessModel) {
        listener.onConversionDataSuccess(p0 = model.params)

        if (model.shouldHandle) {
            verify { googleAdsConversionDataReporter.handle(conversionData = model.params!!) }
            verify { firstHandler.handle(conversionData = model.params!!) }
            verify { secondHandler.handle(conversionData = model.params!!) }
        } else {
            verify(inverse = true) { googleAdsConversionDataReporter.handle(conversionData = any()) }
            verify(inverse = true) { firstHandler.handle(conversionData = any()) }
            verify(inverse = true) { secondHandler.handle(conversionData = any()) }
        }
    }

    private fun provideTestModels(): List<OnConversionDataSuccessModel> {
        return listOf(
            OnConversionDataSuccessModel(
                params = null,
                shouldHandle = false,
            ),
            OnConversionDataSuccessModel(
                params = emptyMap(),
                shouldHandle = true,
            ),
            OnConversionDataSuccessModel(
                params = mapOf(
                    "deep_link_value" to "referral",
                ),
                shouldHandle = true,
            ),
        )
    }

    data class OnConversionDataSuccessModel(
        val params: Map<String?, Any?>?,
        val shouldHandle: Boolean,
    )

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class TangemPayGoogleAdsCampaign {

        @ParameterizedTest
        @ProvideTestModels
        fun onConversionDataSuccess(model: TangemPayCampaignModel) {
            // Arrange
            val expectedHandledData = if (model.isTangemPayCampaign) {
                model.params + ("deep_link_value" to "tpay_mobileonboard")
            } else {
                model.params
            }
            val expectedDeepLink = AppsFlyerDeepLink(
                deepLinkValue = expectedHandledData["deep_link_value"] as? String,
                afDp = expectedHandledData["af_dp"] as? String,
                deepLinkSub1 = null,
                deepLinkSub2 = null,
                deepLinkSub3 = null,
                deepLinkSub4 = null,
                deepLinkSub5 = null,
                isDeferred = true,
            )

            // Act
            listener.onConversionDataSuccess(p0 = model.params)

            // Assert
            verify(exactly = 1) { googleAdsConversionDataReporter.handle(conversionData = model.params) }
            verify(exactly = 1) { firstHandler.handle(conversionData = expectedHandledData) }
            verify(exactly = 1) { secondHandler.handle(conversionData = expectedHandledData) }
            verify(exactly = 1) { firstLinkParamsHandler.handle(deepLink = expectedDeepLink) }
        }

        private fun provideTestModels(): List<TangemPayCampaignModel> = listOf(
            TangemPayCampaignModel(params = googleAdsConversionData(), isTangemPayCampaign = true),
            TangemPayCampaignModel(
                params = googleAdsConversionData(campaign = "US – Tangem Pay [MO] – KYC Started"),
                isTangemPayCampaign = true,
            ),
            TangemPayCampaignModel(
                params = googleAdsConversionData(campaign = "AR – tangem pay [mo] – Freelance"),
                isTangemPayCampaign = true,
            ),
            TangemPayCampaignModel(
                params = googleAdsConversionData(campaign = "US – Tangem Pay – Installs"),
                isTangemPayCampaign = false,
            ),
            TangemPayCampaignModel(
                params = googleAdsConversionData(campaign = "US – Tangem Pay MO – Installs"),
                isTangemPayCampaign = false,
            ),
            TangemPayCampaignModel(params = googleAdsConversionData(campaign = null), isTangemPayCampaign = false),
            TangemPayCampaignModel(
                params = googleAdsConversionData(mediaSource = "Facebook Ads"),
                isTangemPayCampaign = false,
            ),
            TangemPayCampaignModel(params = googleAdsConversionData(mediaSource = null), isTangemPayCampaign = false),
            TangemPayCampaignModel(
                params = googleAdsConversionData(afDp = "tangem://onboard-visa"),
                isTangemPayCampaign = false,
            ),
            TangemPayCampaignModel(
                params = googleAdsConversionData(deepLinkValue = "referral"),
                isTangemPayCampaign = false,
            ),
            TangemPayCampaignModel(params = googleAdsConversionData(deepLinkValue = ""), isTangemPayCampaign = true),
            TangemPayCampaignModel(params = googleAdsConversionData(afDp = "null"), isTangemPayCampaign = true),
        )
    }

    data class TangemPayCampaignModel(
        val params: Map<String?, Any?>,
        val isTangemPayCampaign: Boolean,
    )

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class LinkParams {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN conversion data WHEN onConversionDataSuccess THEN only the first launch reaches link handlers`(
            model: LinkParamsModel,
        ) {
            // Arrange
            val params = mapOf<String?, Any?>(
                "is_first_launch" to model.isFirstLaunch,
                "deep_link_value" to "referral",
                "af_dp" to "tangem://onboard-visa",
                "deep_link_sub1" to "GG10",
                "deep_link_sub2" to "campaign",
                "deep_link_sub3" to "uid",
                "deep_link_sub4" to "SEEDLESS",
                "deep_link_sub5" to "FREESHIP",
            )
            val expected = AppsFlyerDeepLink(
                deepLinkValue = "referral",
                afDp = "tangem://onboard-visa",
                deepLinkSub1 = "GG10",
                deepLinkSub2 = "campaign",
                deepLinkSub3 = "uid",
                deepLinkSub4 = "SEEDLESS",
                deepLinkSub5 = "FREESHIP",
                isDeferred = true,
            )

            // Act
            listener.onConversionDataSuccess(p0 = params)

            // Assert
            if (model.isHandled) {
                verify(exactly = 1) { firstLinkParamsHandler.handle(deepLink = expected) }
                verify(exactly = 1) { secondLinkParamsHandler.handle(deepLink = expected) }
            } else {
                verify(inverse = true) { firstLinkParamsHandler.handle(deepLink = any()) }
                verify(inverse = true) { secondLinkParamsHandler.handle(deepLink = any()) }
            }
        }

        @Test
        fun `GIVEN a link params handler throws WHEN onConversionDataSuccess THEN later handlers still run`() {
            // Arrange
            every { firstLinkParamsHandler.handle(deepLink = any()) } throws IllegalStateException("broken")
            val params = mapOf<String?, Any?>("is_first_launch" to true, "deep_link_sub4" to "SEEDLESS")

            // Act
            listener.onConversionDataSuccess(p0 = params)

            // Assert
            verify(exactly = 1) { secondLinkParamsHandler.handle(deepLink = any()) }
            verify(exactly = 1) { responseHandler.onResponded() }
        }

        private fun provideTestModels() = listOf(
            LinkParamsModel(isFirstLaunch = true, isHandled = true),
            LinkParamsModel(isFirstLaunch = "true", isHandled = true),
            LinkParamsModel(isFirstLaunch = false, isHandled = false),
            LinkParamsModel(isFirstLaunch = null, isHandled = false),
        )
    }

    data class LinkParamsModel(val isFirstLaunch: Any?, val isHandled: Boolean)

    private fun googleAdsConversionData(
        mediaSource: String? = "googleadwords_int",
        campaign: String? = "US – Tangem Pay [MO] – Installs",
        deepLinkValue: String? = null,
        afDp: String? = null,
    ): Map<String?, Any?> = buildMap {
        put("is_first_launch", true)
        mediaSource?.let { put("media_source", it) }
        campaign?.let { put("campaign", it) }
        deepLinkValue?.let { put("deep_link_value", it) }
        afDp?.let { put("af_dp", it) }
    }
}