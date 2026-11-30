package com.tangem.tap.common.analytics.appsflyer

import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.api.AppsFlyerDeepLink
import com.tangem.core.analytics.api.AppsFlyerDeepLinkValueHandler
import com.tangem.domain.appsflyer.repository.AppsFlyerRepository
import com.tangem.domain.marketing.MarketingUidBindingRepository
import com.tangem.domain.wallets.models.AppsFlyerConversionData
import com.tangem.domain.wallets.models.ShopExtraPromoCodes
import com.tangem.domain.wallets.repository.ShopPromoCodesRepository
import com.tangem.tap.common.shop.ShopPromoCodesFeatureToggles
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.TestAppCoroutineScope
import com.tangem.utils.annotations.RemoveWithToggle
import io.mockk.clearMocks
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class AppsFlyerReferralParamsHandlerTest {

    private val appsFlyerRepository: AppsFlyerRepository = mockk(relaxUnitFun = true)
    private val marketingUidBindingRepository: MarketingUidBindingRepository = mockk(relaxUnitFun = true)
    private val shopPromoCodesRepository: ShopPromoCodesRepository = mockk(relaxUnitFun = true)
    private val shopPromoCodesFeatureToggles: ShopPromoCodesFeatureToggles = mockk()
    private val deepLinkValueHandler: AppsFlyerDeepLinkValueHandler = mockk()

    private val pendingPredictionsDeeplink = PendingPredictionsDeeplink()

    private lateinit var handler: AppsFlyerReferralParamsHandler

    @BeforeEach
    fun setUp() {
        clearMocks(
            appsFlyerRepository,
            marketingUidBindingRepository,
            shopPromoCodesRepository,
            shopPromoCodesFeatureToggles,
            deepLinkValueHandler,
        )
        every { shopPromoCodesFeatureToggles.isShopExtraPromoCodesEnabled } returns true
        every { deepLinkValueHandler.handle(any()) } returns false
        pendingPredictionsDeeplink.consume()
        handler = AppsFlyerReferralParamsHandler(
            appsFlyerRepository = appsFlyerRepository,
            marketingUidBindingRepository = marketingUidBindingRepository,
            shopPromoCodesRepository = shopPromoCodesRepository,
            shopPromoCodesFeatureToggles = shopPromoCodesFeatureToggles,
            coroutineScope = TestAppCoroutineScope(),
            deepLinkValueHandlers = setOf(deepLinkValueHandler),
            pendingPredictionsDeeplink = pendingPredictionsDeeplink,
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class HandleDeepLink {

        @ParameterizedTest
        @ProvideTestModels
        fun handle(model: HandleDeepLinkModel) = runTest {
            handler.handle(deepLink = model.deepLink)

            if (model.shouldStore) {
                val value = AppsFlyerConversionData(refcode = SUCCESS_REFCODE, campaign = SUCCESS_CAMPAIGN)

                coVerify { appsFlyerRepository.storeIfAbsent(value = value) }
            } else {
                coVerify(inverse = true) { appsFlyerRepository.storeIfAbsent(value = any()) }
            }
        }

        private fun provideTestModels(): List<HandleDeepLinkModel> {
            return listOf(
                HandleDeepLinkModel(
                    deepLink = createDeepLink(
                        deepLinkValue = "referral",
                        refcode = SUCCESS_REFCODE,
                        campaign = SUCCESS_CAMPAIGN,
                    ),
                    shouldStore = true,
                ),
                HandleDeepLinkModel(
                    deepLink = createDeepLink(
                        deepLinkValue = "tpay_mobileonboard",
                        refcode = SUCCESS_REFCODE,
                        campaign = SUCCESS_CAMPAIGN,
                    ),
                    shouldStore = true,
                ),
                HandleDeepLinkModel(
                    deepLink = createDeepLink(
                        deepLinkValue = "some_other_deep_link_value",
                        refcode = SUCCESS_REFCODE,
                        campaign = SUCCESS_CAMPAIGN,
                    ),
                    shouldStore = true,
                ),
                HandleDeepLinkModel(
                    deepLink = createDeepLink(
                        deepLinkValue = null,
                        refcode = SUCCESS_REFCODE,
                        campaign = SUCCESS_CAMPAIGN,
                    ),
                    shouldStore = true,
                ),
                HandleDeepLinkModel(
                    deepLink = createDeepLink(
                        deepLinkValue = "",
                        refcode = SUCCESS_REFCODE,
                        campaign = SUCCESS_CAMPAIGN,
                    ),
                    shouldStore = true,
                ),
                HandleDeepLinkModel(
                    deepLink = createDeepLink(
                        deepLinkValue = "some_other_deep_link_value",
                        refcode = "null",
                        campaign = SUCCESS_CAMPAIGN,
                    ),
                    shouldStore = false,
                ),
                HandleDeepLinkModel(
                    deepLink = createDeepLink(deepLinkValue = "some_other_deep_link_value"),
                    shouldStore = false,
                ),
                HandleDeepLinkModel(
                    deepLink = createDeepLink(deepLinkValue = ""),
                    shouldStore = false,
                ),
                HandleDeepLinkModel(
                    deepLink = createDeepLink(
                        deepLinkValue = "referral",
                        refcode = "",
                        campaign = SUCCESS_CAMPAIGN,
                    ),
                    shouldStore = false,
                ),
                HandleDeepLinkModel(
                    deepLink = createDeepLink(
                        deepLinkValue = "referral",
                        refcode = null,
                        campaign = SUCCESS_CAMPAIGN,
                    ),
                    shouldStore = false,
                ),
            )
        }
    }

    data class HandleDeepLinkModel(val deepLink: AppsFlyerDeepLink, val shouldStore: Boolean)

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class HandleParams {

        @ParameterizedTest
        @ProvideTestModels
        fun handle(model: HandleParamsModel) = runTest {
            handler.handle(conversionData = model.params)

            if (model.shouldStore) {
                val value = AppsFlyerConversionData(refcode = SUCCESS_REFCODE, campaign = SUCCESS_CAMPAIGN)
                coVerify { appsFlyerRepository.storeIfAbsent(value = value) }
            } else {
                coVerify(inverse = true) { appsFlyerRepository.storeIfAbsent(value = any()) }
            }
        }

        private fun provideTestModels(): List<HandleParamsModel> {
            return listOf(
                HandleParamsModel(
                    params = conversionData(
                        deepLinkValue = "referral",
                        refcode = SUCCESS_REFCODE,
                        campaign = SUCCESS_CAMPAIGN,
                    ),
                    shouldStore = true,
                ),
                HandleParamsModel(
                    params = conversionData(
                        deepLinkValue = "tpay_mobileonboard",
                        refcode = SUCCESS_REFCODE,
                        campaign = SUCCESS_CAMPAIGN,
                    ),
                    shouldStore = true,
                ),
                HandleParamsModel(
                    params = conversionData(
                        deepLinkValue = "some_other_deep_link_value",
                        refcode = SUCCESS_REFCODE,
                        campaign = SUCCESS_CAMPAIGN,
                    ),
                    shouldStore = true,
                ),
                HandleParamsModel(
                    params = conversionData(refcode = SUCCESS_REFCODE, campaign = SUCCESS_CAMPAIGN),
                    shouldStore = true,
                ),
                HandleParamsModel(
                    params = conversionData(
                        deepLinkValue = "",
                        refcode = SUCCESS_REFCODE,
                        campaign = SUCCESS_CAMPAIGN,
                    ),
                    shouldStore = true,
                ),
                HandleParamsModel(
                    params = conversionData(
                        deepLinkValue = "some_other_deep_link_value",
                        refcode = "null",
                        campaign = SUCCESS_CAMPAIGN,
                    ),
                    shouldStore = false,
                ),
                HandleParamsModel(
                    params = conversionData(deepLinkValue = "referral", refcode = "NULL", campaign = SUCCESS_CAMPAIGN),
                    shouldStore = false,
                ),
                HandleParamsModel(
                    params = conversionData(deepLinkValue = "referral", refcode = " ", campaign = SUCCESS_CAMPAIGN),
                    shouldStore = false,
                ),
                HandleParamsModel(
                    params = conversionData(
                        deepLinkValue = "referral",
                        refcode = " $SUCCESS_REFCODE ",
                        campaign = " $SUCCESS_CAMPAIGN ",
                    ),
                    shouldStore = true,
                ),
                HandleParamsModel(
                    params = conversionData(deepLinkValue = "some_other_deep_link_value"),
                    shouldStore = false,
                ),
                HandleParamsModel(
                    params = conversionData(deepLinkValue = ""),
                    shouldStore = false,
                ),
                HandleParamsModel(
                    params = conversionData(deepLinkValue = "referral", refcode = "", campaign = SUCCESS_CAMPAIGN),
                    shouldStore = false,
                ),
                HandleParamsModel(
                    params = conversionData(deepLinkValue = "referral", campaign = SUCCESS_CAMPAIGN),
                    shouldStore = false,
                ),
                HandleParamsModel(
                    params = conversionData(
                        deepLinkValue = "referral",
                        refcode = SUCCESS_REFCODE,
                        campaign = SUCCESS_CAMPAIGN,
                        isFirstLaunch = false,
                    ),
                    shouldStore = false,
                ),
                HandleParamsModel(
                    params = mapOf(
                        "deep_link_value" to "referral",
                        "deep_link_sub1" to SUCCESS_REFCODE,
                        "deep_link_sub2" to SUCCESS_CAMPAIGN,
                    ),
                    shouldStore = false,
                ),
            )
        }
    }

    data class HandleParamsModel(val params: Map<String?, Any?>, val shouldStore: Boolean)

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class CampaignValidation {

        @ParameterizedTest
        @ProvideTestModels
        fun handle(model: CampaignModel) = runTest {
            val params = conversionData(
                deepLinkValue = "referral",
                refcode = SUCCESS_REFCODE,
                campaign = model.rawCampaign,
            )

            handler.handle(conversionData = params)

            val value = AppsFlyerConversionData(refcode = SUCCESS_REFCODE, campaign = model.expectedCampaign)
            coVerify { appsFlyerRepository.storeIfAbsent(value = value) }
        }

        private fun provideTestModels(): List<CampaignModel> {
            return listOf(
                CampaignModel(rawCampaign = SUCCESS_CAMPAIGN, expectedCampaign = SUCCESS_CAMPAIGN),
                CampaignModel(rawCampaign = null, expectedCampaign = null),
                CampaignModel(rawCampaign = "", expectedCampaign = null),
                CampaignModel(rawCampaign = " ", expectedCampaign = null),
                CampaignModel(rawCampaign = "null", expectedCampaign = null),
                CampaignModel(rawCampaign = "NULL", expectedCampaign = null),
                CampaignModel(rawCampaign = " $SUCCESS_CAMPAIGN ", expectedCampaign = SUCCESS_CAMPAIGN),
            )
        }
    }

    data class CampaignModel(val rawCampaign: String?, val expectedCampaign: String?)

    @Nested
    inner class PredictionsDeeplink {

        @Test
        fun `GIVEN predictions click udl WHEN handle THEN pending and nothing persisted`() = runTest {
            // Act
            handler.handle(createDeepLink(deepLinkValue = "predictions", isDeferred = false))

            // Assert
            assertThat(pendingPredictionsDeeplink.isPending.value).isTrue()
            coVerify(inverse = true) { appsFlyerRepository.storeNavigationDeeplink(any()) }
        }

        @Test
        fun `GIVEN predictions deferred udl WHEN handle THEN pending and nothing persisted`() = runTest {
            // Act
            handler.handle(createDeepLink(deepLinkValue = "predictions", isDeferred = true))

            // Assert
            assertThat(pendingPredictionsDeeplink.isPending.value).isTrue()
            coVerify(inverse = true) { appsFlyerRepository.storeNavigationDeeplink(any()) }
        }

        @Test
        fun `GIVEN predictions in conversion data on first launch WHEN handle THEN pending and nothing persisted`() =
            runTest {
                // Act
                handler.handle(conversionData = conversionData(deepLinkValue = "predictions"))

                // Assert
                assertThat(pendingPredictionsDeeplink.isPending.value).isTrue()
                coVerify(inverse = true) { appsFlyerRepository.storeNavigationDeeplink(any()) }
            }

        @Test
        fun `GIVEN predictions in conversion data on replay WHEN handle THEN nothing pending`() = runTest {
            // Act
            handler.handle(conversionData = conversionData(deepLinkValue = "predictions", isFirstLaunch = false))

            // Assert
            assertThat(pendingPredictionsDeeplink.isPending.value).isFalse()
        }

        @Test
        fun `GIVEN predictions in af_dp WHEN handle THEN pending`() = runTest {
            // Act
            handler.handle(createDeepLink(deepLinkValue = null, afDp = "predictions", isDeferred = false))

            // Assert
            assertThat(pendingPredictionsDeeplink.isPending.value).isTrue()
        }

        @Test
        fun `GIVEN deferred predictions udl handled WHEN conversion data follows THEN not pending again`() =
            runTest {
                // Arrange
                handler.handle(createDeepLink(deepLinkValue = "predictions", isDeferred = true))
                pendingPredictionsDeeplink.consume()

                // Act
                handler.handle(conversionData = conversionData(deepLinkValue = "predictions"))

                // Assert
                assertThat(pendingPredictionsDeeplink.isPending.value).isFalse()
            }

        @Test
        fun `GIVEN predictions conversion data consumed WHEN deferred udl follows THEN not pending again`() =
            runTest {
                // Arrange
                handler.handle(conversionData = conversionData(deepLinkValue = "predictions"))
                pendingPredictionsDeeplink.consume()

                // Act
                handler.handle(createDeepLink(deepLinkValue = "predictions", isDeferred = true))

                // Assert
                assertThat(pendingPredictionsDeeplink.isPending.value).isFalse()
            }

        @Test
        fun `GIVEN deferred predictions consumed WHEN predictions click follows THEN pending again`() = runTest {
            // Arrange
            handler.handle(createDeepLink(deepLinkValue = "predictions", isDeferred = true))
            pendingPredictionsDeeplink.consume()

            // Act
            handler.handle(createDeepLink(deepLinkValue = "predictions", isDeferred = false))

            // Assert
            assertThat(pendingPredictionsDeeplink.isPending.value).isTrue()
        }

        @Test
        fun `GIVEN predictions with refcode WHEN handle THEN referral params still stored`() = runTest {
            // Act
            handler.handle(createDeepLink(deepLinkValue = "predictions", refcode = SUCCESS_REFCODE))

            // Assert
            coVerify { appsFlyerRepository.storeIfAbsent(AppsFlyerConversionData(SUCCESS_REFCODE, null)) }
        }

        @Test
        fun `GIVEN referral and tpay values WHEN handle THEN persisted and nothing pending`() = runTest {
            // Act
            handler.handle(createDeepLink(deepLinkValue = "referral"))
            handler.handle(createDeepLink(deepLinkValue = "tpay_mobileonboard"))
            handler.handle(createDeepLink(deepLinkValue = CAMPAIGN_VALUE))

            // Assert
            coVerify { appsFlyerRepository.storeNavigationDeeplink("referral") }
            coVerify { appsFlyerRepository.storeNavigationDeeplink("tpay_mobileonboard") }
            coVerify { appsFlyerRepository.storeNavigationDeeplink(CAMPAIGN_VALUE) }
            assertThat(pendingPredictionsDeeplink.isPending.value).isFalse()
        }
    }

    @Nested
    inner class NavigationDeeplink {

        @Test
        fun `GIVEN tpay_mobileonboard params WHEN handle THEN navigation deeplink stored`() = runTest {
            handler.handle(conversionData = conversionData(deepLinkValue = "tpay_mobileonboard"))

            coVerify { appsFlyerRepository.storeNavigationDeeplink("tpay_mobileonboard") }
        }

        @Test
        fun `GIVEN tpay_mobileonboard deeplink WHEN handleDeeplink THEN navigation deeplink stored`() = runTest {
            handler.handle(createDeepLink(deepLinkValue = "tpay_mobileonboard"))

            coVerify { appsFlyerRepository.storeNavigationDeeplink("tpay_mobileonboard") }
        }

        @Test
        fun `GIVEN referral params WHEN handle THEN navigation deeplink stored`() = runTest {
            handler.handle(conversionData = conversionData(deepLinkValue = "referral"))

            coVerify { appsFlyerRepository.storeNavigationDeeplink("referral") }
        }

        @Test
        fun `GIVEN referral deeplink WHEN handleDeeplink THEN navigation deeplink stored`() = runTest {
            handler.handle(createDeepLink(deepLinkValue = "referral"))

            coVerify { appsFlyerRepository.storeNavigationDeeplink("referral") }
        }

        @Test
        fun `GIVEN referral with valid refcode WHEN handle THEN navigation and conversion stored`() = runTest {
            handler.handle(
                conversionData = conversionData(
                    deepLinkValue = "referral",
                    refcode = SUCCESS_REFCODE,
                    campaign = SUCCESS_CAMPAIGN,
                ),
            )

            coVerify { appsFlyerRepository.storeNavigationDeeplink("referral") }
            coVerify {
                appsFlyerRepository.storeIfAbsent(
                    value = AppsFlyerConversionData(refcode = SUCCESS_REFCODE, campaign = SUCCESS_CAMPAIGN),
                )
            }
        }

        @Test
        fun `GIVEN empty value with valid refcode WHEN handle THEN navigation deeplink not stored`() = runTest {
            handler.handle(conversionData = conversionData(deepLinkValue = "", refcode = SUCCESS_REFCODE))

            coVerify(inverse = true) { appsFlyerRepository.storeNavigationDeeplink(any()) }
        }

        @Test
        fun `GIVEN tpay_mobileonboard with valid refcode WHEN handle THEN navigation deeplink stored`() = runTest {
            handler.handle(
                conversionData = conversionData(deepLinkValue = "tpay_mobileonboard", refcode = SUCCESS_REFCODE),
            )

            coVerify { appsFlyerRepository.storeNavigationDeeplink("tpay_mobileonboard") }
        }

        @Test
        fun `GIVEN unknown value with valid refcode WHEN handle THEN navigation deeplink not stored`() = runTest {
            handler.handle(
                conversionData = conversionData(deepLinkValue = "some_other_deep_link_value", refcode = SUCCESS_REFCODE),
            )

            coVerify(inverse = true) { appsFlyerRepository.storeNavigationDeeplink(any()) }
        }
    }

    @Nested
    inner class CampaignDeeplink {

        @Test
        fun `GIVEN campaign value WHEN handle THEN value stored`() = runTest {
            // Act
            handler.handle(conversionData = conversionData(deepLinkValue = CAMPAIGN_VALUE))

            // Assert
            coVerify { appsFlyerRepository.storeNavigationDeeplink(CAMPAIGN_VALUE) }
        }

        @Test
        fun `GIVEN campaign deeplink WHEN handleDeeplink THEN value stored`() = runTest {
            // Act
            handler.handle(createDeepLink(deepLinkValue = CAMPAIGN_VALUE))

            // Assert
            coVerify { appsFlyerRepository.storeNavigationDeeplink(CAMPAIGN_VALUE) }
        }

        @Test
        fun `GIVEN campaign prefix without key WHEN handle THEN nothing stored`() = runTest {
            // Act
            handler.handle(conversionData = conversionData(deepLinkValue = "tpay_for_"))

            // Assert
            coVerify(inverse = true) { appsFlyerRepository.storeNavigationDeeplink(any()) }
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ConversionDataReplay {

        @Test
        fun `GIVEN not a first launch WHEN handle THEN nothing stored`() = runTest {
            // Act
            handler.handle(conversionData = conversionData(deepLinkValue = CAMPAIGN_VALUE, isFirstLaunch = false))

            // Assert
            coVerify(inverse = true) { appsFlyerRepository.storeNavigationDeeplink(any()) }
            coVerify(inverse = true) { appsFlyerRepository.storeIfAbsent(value = any()) }
        }

        @Test
        fun `GIVEN no first launch flag WHEN handle THEN nothing stored`() = runTest {
            // Act
            handler.handle(conversionData = mapOf("deep_link_value" to CAMPAIGN_VALUE))

            // Assert
            coVerify(inverse = true) { appsFlyerRepository.storeNavigationDeeplink(any()) }
        }

        @Test
        fun `GIVEN first launch flag as string WHEN handle THEN navigation deeplink stored`() = runTest {
            // Act
            handler.handle(conversionData = conversionData(deepLinkValue = CAMPAIGN_VALUE, isFirstLaunch = "true"))

            // Assert
            coVerify(exactly = 1) { appsFlyerRepository.storeNavigationDeeplink(CAMPAIGN_VALUE) }
        }

        @Test
        fun `GIVEN deferred deeplink handled by UDL WHEN handle THEN navigation deeplink stored once`() = runTest {
            // Arrange
            handler.handle(createDeepLink(deepLinkValue = CAMPAIGN_VALUE, isDeferred = true))

            // Act
            handler.handle(conversionData = conversionData(deepLinkValue = CAMPAIGN_VALUE))

            // Assert
            coVerify(exactly = 1) { appsFlyerRepository.storeNavigationDeeplink(CAMPAIGN_VALUE) }
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN handled deferred UDL without refcode WHEN conversion data brings one THEN it is stored`(
            model: HandledDeferredLinkModel,
        ) = runTest {
            // Arrange
            every { deepLinkValueHandler.handle(any()) } returns model.isTakenByHandler
            handler.handle(model.deepLink)

            // Act
            handler.handle(conversionData = conversionData(refcode = SUCCESS_REFCODE, campaign = SUCCESS_CAMPAIGN))

            // Assert
            coVerify(exactly = 1) {
                appsFlyerRepository.storeIfAbsent(
                    value = AppsFlyerConversionData(refcode = SUCCESS_REFCODE, campaign = SUCCESS_CAMPAIGN),
                )
            }
        }

        private fun provideTestModels(): List<HandledDeferredLinkModel> = listOf(
            HandledDeferredLinkModel(
                name = "Tangem Pay onboarding",
                deepLink = createDeepLink(deepLinkValue = "tpay_mobileonboard", isDeferred = true),
            ),
            HandledDeferredLinkModel(
                name = "Tangem Pay campaign",
                deepLink = createDeepLink(deepLinkValue = CAMPAIGN_VALUE, isDeferred = true),
            ),
            HandledDeferredLinkModel(
                name = "Tangem Pay af_dp",
                deepLink = createDeepLink(deepLinkValue = null, afDp = DIRECT_URI, isDeferred = true),
            ),
            HandledDeferredLinkModel(
                name = "value taken by a feature handler",
                deepLink = createDeepLink(deepLinkValue = UNMATCHED_VALUE, isDeferred = true),
                isTakenByHandler = true,
            ),
        )

        @Test
        fun `GIVEN direct deeplink handled by UDL WHEN handle THEN first launch data still handled`() = runTest {
            // Arrange
            handler.handle(createDeepLink(deepLinkValue = CAMPAIGN_VALUE, isDeferred = false))

            // Act
            handler.handle(conversionData = conversionData(deepLinkValue = "referral", refcode = SUCCESS_REFCODE))

            // Assert
            coVerify(exactly = 1) { appsFlyerRepository.storeNavigationDeeplink("referral") }
            coVerify(exactly = 1) {
                appsFlyerRepository.storeIfAbsent(AppsFlyerConversionData(refcode = SUCCESS_REFCODE, campaign = null))
            }
        }

        @Test
        fun `GIVEN deeplink without deferred flag handled by UDL WHEN handle THEN treated as direct`() = runTest {
            // Arrange
            handler.handle(createDeepLink(deepLinkValue = CAMPAIGN_VALUE, isDeferred = null))

            // Act
            handler.handle(conversionData = conversionData(deepLinkValue = CAMPAIGN_VALUE))

            // Assert
            coVerify(exactly = 2) { appsFlyerRepository.storeNavigationDeeplink(CAMPAIGN_VALUE) }
        }
    }

    data class HandledDeferredLinkModel(
        val name: String,
        val deepLink: AppsFlyerDeepLink,
        val isTakenByHandler: Boolean = false,
    ) {
        override fun toString(): String = name
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class DeepLinkValueHandoff {

        @Test
        fun `GIVEN unmatched value in deferred UDL WHEN conversion data follows THEN handed over once`() = runTest {
            // Arrange
            every { deepLinkValueHandler.handle(UNMATCHED_VALUE) } returns true
            handler.handle(createDeepLink(deepLinkValue = UNMATCHED_VALUE, isDeferred = true))

            // Act
            handler.handle(conversionData = conversionData(deepLinkValue = UNMATCHED_VALUE))

            // Assert
            verify(exactly = 1) { deepLinkValueHandler.handle(UNMATCHED_VALUE) }
        }

        @Test
        fun `GIVEN handler rejects value WHEN deferred UDL and conversion data arrive THEN both are handed over`() =
            runTest {
                // Arrange
                handler.handle(createDeepLink(deepLinkValue = UNMATCHED_VALUE, isDeferred = true))

                // Act
                handler.handle(conversionData = conversionData(deepLinkValue = UNMATCHED_VALUE))

                // Assert
                verify(exactly = 2) { deepLinkValueHandler.handle(UNMATCHED_VALUE) }
            }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN link with no unmatched deep_link_value WHEN handle THEN handler is not asked`(
            model: HandlerNotAskedModel,
        ) = runTest {
            // Act
            handler.handle(deepLink = model.deepLink)

            // Assert
            verify(exactly = 0) { deepLinkValueHandler.handle(any()) }
        }

        private fun provideTestModels(): List<HandlerNotAskedModel> = listOf(
            HandlerNotAskedModel(
                name = "Tangem Pay campaign",
                deepLink = createDeepLink(deepLinkValue = CAMPAIGN_VALUE),
            ),
            HandlerNotAskedModel(
                name = "known target",
                deepLink = createDeepLink(deepLinkValue = "tpay_mobileonboard"),
            ),
            HandlerNotAskedModel(
                name = "unmatched value with deferred Tangem Pay af_dp",
                deepLink = createDeepLink(deepLinkValue = UNMATCHED_VALUE, afDp = DIRECT_URI, isDeferred = true),
            ),
            HandlerNotAskedModel(
                name = "unmatched value only in af_dp",
                deepLink = createDeepLink(deepLinkValue = null, afDp = UNMATCHED_VALUE),
            ),
        )

        @Test
        fun `GIVEN direct link with spaced unmatched value WHEN handle THEN raw value is handed over`() = runTest {
            // Act
            handler.handle(createDeepLink(deepLinkValue = " $UNMATCHED_VALUE "))

            // Assert
            verify(exactly = 1) { deepLinkValueHandler.handle(" $UNMATCHED_VALUE ") }
        }
    }

    data class HandlerNotAskedModel(val name: String, val deepLink: AppsFlyerDeepLink) {
        override fun toString(): String = name
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class DeferredDirectDeeplink {

        @ParameterizedTest
        @ProvideTestModels
        fun handle(model: AfDpModel) = runTest {
            // Arrange
            val params = buildMap<String?, Any?> {
                model.isFirstLaunch?.let { put("is_first_launch", it) }
                model.deepLinkValue?.let { put("deep_link_value", it) }
                model.afDp?.let { put("af_dp", it) }
            }

            // Act
            handler.handle(conversionData = params)

            // Assert
            if (model.expectedStored == null) {
                coVerify(inverse = true) { appsFlyerRepository.storeNavigationDeeplink(any()) }
            } else {
                coVerify(exactly = 1) { appsFlyerRepository.storeNavigationDeeplink(model.expectedStored) }
            }
        }

        private fun provideTestModels(): List<AfDpModel> = listOf(
            AfDpModel(afDp = DIRECT_URI, expectedStored = DIRECT_URI),
            AfDpModel(afDp = "$DIRECT_URI?utm=ads", expectedStored = "$DIRECT_URI?utm=ads"),
            AfDpModel(afDp = "$DIRECT_URI/step", expectedStored = "$DIRECT_URI/step"),
            AfDpModel(afDp = "https://tangem.com/pay-app", expectedStored = null),
            AfDpModel(afDp = "tangem://main", expectedStored = null),
            AfDpModel(afDp = "tangem://onboard-visa-evil", expectedStored = null),
            AfDpModel(deepLinkValue = "null", afDp = DIRECT_URI, expectedStored = DIRECT_URI),
            AfDpModel(deepLinkValue = "unknown_value", afDp = DIRECT_URI, expectedStored = DIRECT_URI),
            AfDpModel(
                deepLinkValue = "https://tangem.com/landing",
                afDp = DIRECT_URI,
                expectedStored = DIRECT_URI,
            ),
            AfDpModel(deepLinkValue = DIRECT_URI, expectedStored = DIRECT_URI),
            AfDpModel(afDp = DIRECT_URI, isFirstLaunch = false, expectedStored = null),
            AfDpModel(afDp = DIRECT_URI, isFirstLaunch = "true", expectedStored = DIRECT_URI),
            AfDpModel(afDp = DIRECT_URI, isFirstLaunch = "false", expectedStored = null),
            AfDpModel(afDp = DIRECT_URI, isFirstLaunch = null, expectedStored = null),
            AfDpModel(afDp = "$DIRECT_URI?ref=<script>", expectedStored = null),
            AfDpModel(afDp = "tangem://main<script>", expectedStored = null),
            AfDpModel(afDp = "javascript://x", expectedStored = null),
            AfDpModel(afDp = "file:///etc/passwd", expectedStored = null),
            AfDpModel(afDp = "not_a_deeplink", expectedStored = null),
            AfDpModel(afDp = "", expectedStored = null),
            AfDpModel(afDp = " ", expectedStored = null),
            AfDpModel(afDp = "null", expectedStored = null),
            AfDpModel(afDp = null, expectedStored = null),
        )

        @Test
        fun `GIVEN af_dp in deferred udl payload WHEN handleDeeplink THEN direct uri stored`() = runTest {
            // Act
            handler.handle(createDeepLink(deepLinkValue = null, afDp = DIRECT_URI, isDeferred = true))

            // Assert
            coVerify(exactly = 1) { appsFlyerRepository.storeNavigationDeeplink(DIRECT_URI) }
        }

        @Test
        fun `GIVEN af_dp in direct udl payload WHEN handleDeeplink THEN direct uri not stored`() = runTest {
            // Act
            handler.handle(createDeepLink(deepLinkValue = null, afDp = DIRECT_URI, isDeferred = false))

            // Assert
            coVerify(inverse = true) { appsFlyerRepository.storeNavigationDeeplink(any()) }
        }

        @Test
        fun `GIVEN known value in direct udl payload WHEN handleDeeplink THEN still stored`() = runTest {
            // Act
            handler.handle(createDeepLink(deepLinkValue = "referral", afDp = null, isDeferred = false))

            // Assert
            coVerify(exactly = 1) { appsFlyerRepository.storeNavigationDeeplink("referral") }
        }

        @Test
        fun `GIVEN known value in af_dp WHEN handle THEN navigation slot used`() = runTest {
            // Act
            handler.handle(conversionData = mapOf("is_first_launch" to true, "af_dp" to "referral"))

            // Assert
            coVerify(exactly = 1) { appsFlyerRepository.storeNavigationDeeplink("referral") }
            coVerify(exactly = 1) { appsFlyerRepository.storeNavigationDeeplink(any()) }
        }

        @Test
        fun `GIVEN known deep_link_value and af_dp uri WHEN handle THEN deep_link_value wins`() = runTest {
            // Act
            handler.handle(
                conversionData = mapOf(
                    "is_first_launch" to true,
                    "deep_link_value" to "referral",
                    "af_dp" to DIRECT_URI,
                ),
            )

            // Assert
            coVerify(exactly = 1) { appsFlyerRepository.storeNavigationDeeplink("referral") }
            coVerify(exactly = 1) { appsFlyerRepository.storeNavigationDeeplink(any()) }
        }

        @Test
        fun `GIVEN replayed payload WHEN handle THEN neither navigation nor referral stored`() = runTest {
            // Act
            handler.handle(
                conversionData = mapOf(
                    "is_first_launch" to false,
                    "deep_link_value" to "referral",
                    "deep_link_sub1" to SUCCESS_REFCODE,
                ),
            )

            // Assert
            coVerify(inverse = true) { appsFlyerRepository.storeNavigationDeeplink(any()) }
            coVerify(inverse = true) { appsFlyerRepository.storeIfAbsent(any()) }
        }

        @Test
        fun `GIVEN udl already handled deferred link WHEN handle THEN conversion data skipped`() = runTest {
            // Arrange
            handler.handle(createDeepLink(deepLinkValue = null, afDp = DIRECT_URI, isDeferred = true))
            clearMocks(appsFlyerRepository)

            // Act
            handler.handle(conversionData = mapOf("is_first_launch" to true, "af_dp" to DIRECT_URI))

            // Assert
            coVerify(inverse = true) { appsFlyerRepository.storeNavigationDeeplink(any()) }
        }

        @Test
        fun `GIVEN conversion data handled first WHEN deferred udl link arrives THEN udl value stored`() = runTest {
            // Arrange
            handler.handle(conversionData = mapOf("is_first_launch" to true, "af_dp" to DIRECT_URI))
            clearMocks(appsFlyerRepository)

            // Act
            handler.handle(createDeepLink(deepLinkValue = "referral", afDp = null, isDeferred = true))

            // Assert
            coVerify(exactly = 1) { appsFlyerRepository.storeNavigationDeeplink("referral") }
        }

        @Test
        fun `GIVEN deferred udl link yields nothing WHEN handle follows THEN conversion data still processed`() =
            runTest {
                // Arrange
                handler.handle(
                    createDeepLink(deepLinkValue = "unknown_value", afDp = null, isDeferred = true),
                )
                clearMocks(appsFlyerRepository)

                // Act
                handler.handle(conversionData = mapOf("is_first_launch" to true, "af_dp" to DIRECT_URI))

                // Assert
                coVerify(exactly = 1) { appsFlyerRepository.storeNavigationDeeplink(DIRECT_URI) }
            }

        @Test
        fun `GIVEN udl link is not deferred WHEN handle follows THEN conversion data still processed`() = runTest {
            // Arrange
            handler.handle(createDeepLink(deepLinkValue = null, afDp = DIRECT_URI, isDeferred = false))
            clearMocks(appsFlyerRepository)

            // Act
            handler.handle(conversionData = mapOf("is_first_launch" to true, "af_dp" to DIRECT_URI))

            // Assert
            coVerify(exactly = 1) { appsFlyerRepository.storeNavigationDeeplink(DIRECT_URI) }
        }
    }

    data class AfDpModel(
        val deepLinkValue: String? = null,
        val afDp: String? = null,
        val isFirstLaunch: Any? = true,
        val expectedStored: String? = null,
    )

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class MarketingUidBinding {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN deep_link_sub3 WHEN handle THEN valid uid bound for any deep_link_value`(model: UidModel) =
            runTest {
                // Act
                model.handle(handler)

                // Assert
                val expectedUid = model.expectedUid
                if (expectedUid == null) {
                    coVerify(inverse = true) { marketingUidBindingRepository.bind(any()) }
                } else {
                    coVerify(exactly = 1) { marketingUidBindingRepository.bind(expectedUid) }
                }
            }

        private fun provideTestModels(): List<UidModel> = listOf(
            UidModel.Udl(createDeepLink(deepLinkValue = "referral", uid = UID), expectedUid = UID),
            UidModel.Udl(createDeepLink(deepLinkValue = "tpay_mobileonboard", uid = UID), expectedUid = UID),
            UidModel.Udl(createDeepLink(deepLinkValue = "some_other_deep_link_value", uid = UID), expectedUid = UID),
            UidModel.Udl(createDeepLink(deepLinkValue = null, uid = UID), expectedUid = UID),
            UidModel.Udl(createDeepLink(deepLinkValue = "referral", uid = UID, isDeferred = true), expectedUid = UID),
            UidModel.Udl(createDeepLink(deepLinkValue = "referral", uid = " $UID "), expectedUid = UID),
            UidModel.Udl(createDeepLink(deepLinkValue = "referral", uid = null), expectedUid = null),
            UidModel.Udl(createDeepLink(deepLinkValue = "referral", uid = ""), expectedUid = null),
            UidModel.Udl(createDeepLink(deepLinkValue = "referral", uid = " "), expectedUid = null),
            UidModel.Udl(createDeepLink(deepLinkValue = "referral", uid = "null"), expectedUid = null),
            UidModel.ConversionData(conversionData(deepLinkValue = "referral", uid = UID), expectedUid = UID),
            UidModel.ConversionData(conversionData(uid = UID), expectedUid = UID),
            UidModel.ConversionData(conversionData(uid = UID, isFirstLaunch = false), expectedUid = null),
        )

        @Test
        fun `GIVEN deferred udl link with uid WHEN conversion data follows THEN uid bound once`() = runTest {
            // Arrange
            handler.handle(createDeepLink(deepLinkValue = null, uid = UID, isDeferred = true))

            // Act
            handler.handle(conversionData = conversionData(uid = UID))

            // Assert
            coVerify(exactly = 1) { marketingUidBindingRepository.bind(UID) }
        }

        @Test
        fun `GIVEN conversion data with uid WHEN deferred udl link follows THEN uid bound once`() = runTest {
            // Arrange
            handler.handle(conversionData = conversionData(uid = UID))

            // Act
            handler.handle(createDeepLink(deepLinkValue = null, uid = UID, isDeferred = true))

            // Assert
            coVerify(exactly = 1) { marketingUidBindingRepository.bind(UID) }
        }

        @Test
        fun `GIVEN deferred udl link without uid handled WHEN conversion data with uid follows THEN uid bound`() =
            runTest {
                // Arrange
                handler.handle(createDeepLink(deepLinkValue = "referral", uid = null, isDeferred = true))

                // Act
                handler.handle(conversionData = conversionData(deepLinkValue = "referral", uid = UID))

                // Assert
                coVerify(exactly = 1) { marketingUidBindingRepository.bind(UID) }
                coVerify(exactly = 1) { appsFlyerRepository.storeNavigationDeeplink("referral") }
            }

        @Test
        fun `GIVEN links with different uids WHEN handle THEN each uid bound`() = runTest {
            // Act
            handler.handle(createDeepLink(deepLinkValue = "referral", uid = UID))
            handler.handle(createDeepLink(deepLinkValue = "referral", uid = OTHER_UID))

            // Assert
            coVerify(exactly = 1) { marketingUidBindingRepository.bind(UID) }
            coVerify(exactly = 1) { marketingUidBindingRepository.bind(OTHER_UID) }
        }
    }

    sealed interface UidModel {

        val expectedUid: String?

        fun handle(handler: AppsFlyerReferralParamsHandler)

        data class Udl(val deepLink: AppsFlyerDeepLink, override val expectedUid: String?) : UidModel {
            override fun handle(handler: AppsFlyerReferralParamsHandler) = handler.handle(deepLink = deepLink)
        }

        data class ConversionData(
            val params: Map<String?, Any?>,
            override val expectedUid: String?,
        ) : UidModel {
            override fun handle(handler: AppsFlyerReferralParamsHandler) = handler.handle(conversionData = params)
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ShopPromoCodes {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN sub4 and sub5 values WHEN handle udl THEN only present codes stored trimmed`(
            model: ShopPromoCodesModel,
        ) = runTest {
            // Arrange
            val deepLink = createDeepLink(
                deepLinkValue = "referral",
                extraPromoCode = model.extraPromoCode,
                deliveryPromoCode = model.deliveryPromoCode,
            )

            // Act
            handler.handle(deepLink = deepLink)

            // Assert
            if (model.expected == null) {
                coVerify(exactly = 0) { shopPromoCodesRepository.saveExtraPromoCodes(any()) }
            } else {
                coVerify(exactly = 1) { shopPromoCodesRepository.saveExtraPromoCodes(model.expected) }
            }
        }

        private fun provideTestModels() = listOf(
            ShopPromoCodesModel(
                extraPromoCode = "SEEDLESS",
                deliveryPromoCode = "FREESHIP",
                expected = ShopExtraPromoCodes(extra = "SEEDLESS", delivery = "FREESHIP"),
            ),
            ShopPromoCodesModel(
                extraPromoCode = " EXTRA5 ",
                deliveryPromoCode = null,
                expected = ShopExtraPromoCodes(extra = "EXTRA5"),
            ),
            ShopPromoCodesModel(
                extraPromoCode = "NULL",
                deliveryPromoCode = "FREESHIP",
                expected = ShopExtraPromoCodes(delivery = "FREESHIP"),
            ),
            ShopPromoCodesModel(extraPromoCode = "null", deliveryPromoCode = " ", expected = null),
            ShopPromoCodesModel(extraPromoCode = "", deliveryPromoCode = null, expected = null),
            ShopPromoCodesModel(extraPromoCode = null, deliveryPromoCode = null, expected = null),
        )

        @ParameterizedTest
        @MethodSource("provideDeepLinkValues")
        fun `GIVEN any deep_link_value without sub1 WHEN handle udl THEN shop promo codes stored`(
            deepLinkValue: String?,
        ) = runTest {
            // Arrange
            val deepLink = createDeepLink(deepLinkValue = deepLinkValue, extraPromoCode = "SEEDLESS")

            // Act
            handler.handle(deepLink = deepLink)

            // Assert
            coVerify(exactly = 1) {
                shopPromoCodesRepository.saveExtraPromoCodes(ShopExtraPromoCodes(extra = "SEEDLESS"))
            }
            coVerify(exactly = 0) { appsFlyerRepository.storeIfAbsent(value = any()) }
        }

        private fun provideDeepLinkValues(): List<String?> = listOf("referral", "tpay_mobileonboard", "unknown", null)

        @Test
        fun `GIVEN first launch conversion data WHEN handle THEN shop promo codes stored`() = runTest {
            // Arrange
            val params = conversionData(extraPromoCode = "SEEDLESS", deliveryPromoCode = "FREESHIP")

            // Act
            handler.handle(conversionData = params)

            // Assert
            coVerify(exactly = 1) {
                shopPromoCodesRepository.saveExtraPromoCodes(
                    ShopExtraPromoCodes(extra = "SEEDLESS", delivery = "FREESHIP"),
                )
            }
        }

        @RemoveWithToggle("TWI_1940_SHOP_EXTRA_PROMO_CODES_ENABLED")
        @Test
        fun `GIVEN toggle off WHEN links carry codes THEN only the referral code is stored`() = runTest {
            // Arrange
            every { shopPromoCodesFeatureToggles.isShopExtraPromoCodesEnabled } returns false
            val referral = AppsFlyerConversionData(refcode = SUCCESS_REFCODE, campaign = null)

            // Act
            handler.handle(
                deepLink = createDeepLink(
                    deepLinkValue = "referral",
                    refcode = SUCCESS_REFCODE,
                    extraPromoCode = "SEEDLESS",
                ),
            )
            handler.handle(conversionData = conversionData(refcode = SUCCESS_REFCODE, deliveryPromoCode = "FREESHIP"))

            // Assert
            coVerify(exactly = 0) { shopPromoCodesRepository.saveExtraPromoCodes(any()) }
            coVerify(exactly = 2) { appsFlyerRepository.storeIfAbsent(value = referral) }
        }

        @Test
        fun `GIVEN replayed conversion data WHEN handle THEN shop promo codes not stored`() = runTest {
            // Arrange
            val params = conversionData(extraPromoCode = "SEEDLESS", isFirstLaunch = false)

            // Act
            handler.handle(conversionData = params)

            // Assert
            coVerify(exactly = 0) { shopPromoCodesRepository.saveExtraPromoCodes(any()) }
        }

        @Test
        fun `GIVEN deferred udl link handled WHEN conversion data follows THEN shop promo codes stored once`() =
            runTest {
                // Arrange
                handler.handle(
                    deepLink = createDeepLink(
                        deepLinkValue = "referral",
                        extraPromoCode = "SEEDLESS",
                        isDeferred = true,
                    ),
                )

                // Act
                handler.handle(conversionData = conversionData(deepLinkValue = "referral", extraPromoCode = "SEEDLESS"))

                // Assert
                coVerify(exactly = 1) { shopPromoCodesRepository.saveExtraPromoCodes(any()) }
            }
    }

    data class ShopPromoCodesModel(
        val extraPromoCode: String?,
        val deliveryPromoCode: String?,
        val expected: ShopExtraPromoCodes?,
    )

    private fun createDeepLink(
        deepLinkValue: String?,
        refcode: String? = null,
        campaign: String? = null,
        uid: String? = null,
        afDp: String? = null,
        extraPromoCode: String? = null,
        deliveryPromoCode: String? = null,
        isDeferred: Boolean? = false,
    ): AppsFlyerDeepLink = AppsFlyerDeepLink(
        deepLinkValue = deepLinkValue,
        afDp = afDp,
        deepLinkSub1 = refcode,
        deepLinkSub2 = campaign,
        deepLinkSub3 = uid,
        deepLinkSub4 = extraPromoCode,
        deepLinkSub5 = deliveryPromoCode,
        isDeferred = isDeferred,
    )

    private fun conversionData(
        deepLinkValue: String? = null,
        refcode: String? = null,
        campaign: String? = null,
        uid: String? = null,
        extraPromoCode: String? = null,
        deliveryPromoCode: String? = null,
        isFirstLaunch: Any = true,
    ): Map<String?, Any?> = buildMap {
        put("is_first_launch", isFirstLaunch)
        deepLinkValue?.let { put("deep_link_value", it) }
        refcode?.let { put("deep_link_sub1", it) }
        campaign?.let { put("deep_link_sub2", it) }
        uid?.let { put("deep_link_sub3", it) }
        extraPromoCode?.let { put("deep_link_sub4", it) }
        deliveryPromoCode?.let { put("deep_link_sub5", it) }
    }

    private companion object Companion {
        const val SUCCESS_REFCODE = "valid_refcode"
        const val SUCCESS_CAMPAIGN = "valid_campaign"
        const val CAMPAIGN_VALUE = "tpay_for_oxford"
        const val DIRECT_URI = "tangem://onboard-visa"
        const val UID = "6a43ab1e856b0d6f"
        const val OTHER_UID = "0f1e2d3c4b5a6978"
        const val UNMATCHED_VALUE = "offer_tron_swap"
    }
}