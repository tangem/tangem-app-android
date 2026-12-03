package com.tangem.tests.polymarket

import com.tangem.common.BaseTestCase
import com.tangem.common.constants.TestConstants.WAIT_UNTIL_TIMEOUT_LONG
import com.tangem.common.constants.TestConstants.WAIT_UNTIL_TIMEOUT_WALLET_CREATION
import com.tangem.common.extensions.clickWithAssertion
import com.tangem.core.analytics.api.AppsFlyerDeepLink
import com.tangem.core.analytics.api.AppsFlyerDeepLinkHandler
import com.tangem.core.configtoggle.FeatureToggles
import com.tangem.domain.appsflyer.AppsFlyerDeeplink
import com.tangem.scenarios.POLYMARKET_AB_TEST_ON
import com.tangem.scenarios.POLYMARKET_AB_TEST_PROPERTY
import com.tangem.scenarios.openMainScreenWithNewHotWallet
import com.tangem.screens.onIntroductionScreen
import com.tangem.screens.onMainScreen
import com.tangem.screens.onPolymarketOnboardingScreen
import dagger.hilt.android.testing.HiltAndroidTest
import io.qameta.allure.kotlin.junit4.DisplayName
import org.junit.Test
import javax.inject.Inject

@HiltAndroidTest
class PolymarketDeeplinkTest : BaseTestCase() {

    override val featureToggleOverrides = mapOf(
        FeatureToggles.TWI_1700_POLYMARKET_PHASE_TWO_ENABLED.rawName to true,
    )

    @Inject
    lateinit var appsFlyerDeepLinkHandler: AppsFlyerDeepLinkHandler

    private val predictionsDeepLink = AppsFlyerDeeplink.Predictions.deepLinkValue
    private val deferredPredictionsDeepLink = AppsFlyerDeepLink(
        deepLinkValue = predictionsDeepLink,
        afDp = null,
        deepLinkSub1 = null,
        deepLinkSub2 = null,
        deepLinkSub3 = null,
        deepLinkSub4 = null,
        deepLinkSub5 = null,
        isDeferred = true,
    )

    @Test
    @DisplayName("Polymarket: deferred OneLink. Predictions open once the first wallet is created")
    fun deferredOneLinkOpensPredictionsAfterWalletCreationTest() {
        setupHooks(
            additionalBeforeAppLaunchSection = {
                System.setProperty(POLYMARKET_AB_TEST_PROPERTY, POLYMARKET_AB_TEST_ON)
            },
            additionalAfterSection = { System.clearProperty(POLYMARKET_AB_TEST_PROPERTY) },
        ).run {
            step("Assert 'Introduction' screen is displayed") {
                flakySafely(WAIT_UNTIL_TIMEOUT_LONG) {
                    onIntroductionScreen { createWalletButton.assertIsDisplayed() }
                }
            }
            step("Deliver the deferred AppsFlyer deep link '$predictionsDeepLink'") {
                appsFlyerDeepLinkHandler.handle(deferredPredictionsDeepLink)
            }
            step("Assert 'Introduction' screen is still displayed") {
                onIntroductionScreen { createWalletButton.assertIsDisplayed() }
            }
            step("Click on 'Create wallet' button") {
                onIntroductionScreen { createWalletButton.clickWithAssertion() }
            }
            step("Click on 'Create seed phrase wallet' option") {
                onIntroductionScreen { createSeedPhraseWalletOption.clickWithAssertion() }
            }
            step("Assert Predictions 'Welcome' screen is displayed without any tap") {
                flakySafely(WAIT_UNTIL_TIMEOUT_WALLET_CREATION) {
                    onPolymarketOnboardingScreen { welcomeScreen.assertIsDisplayed() }
                }
            }
        }
    }

    @Test
    @DisplayName("Polymarket: deferred OneLink. Predictions do not open while the experiment is off")
    fun deferredOneLinkKeepsMainScreenWhenPredictionsUnavailableTest() {
        setupHooks().run {
            step("Assert 'Introduction' screen is displayed") {
                flakySafely(WAIT_UNTIL_TIMEOUT_LONG) {
                    onIntroductionScreen { createWalletButton.assertIsDisplayed() }
                }
            }
            step("Deliver the deferred AppsFlyer deep link '$predictionsDeepLink'") {
                appsFlyerDeepLinkHandler.handle(deferredPredictionsDeepLink)
            }
            step("Create a new mobile wallet and open 'Main' screen") {
                openMainScreenWithNewHotWallet()
            }
            step("Assert 'Main' screen is displayed") {
                onMainScreen { screenContainer.assertIsDisplayed() }
            }
            step("Assert Predictions 'Welcome' screen is not displayed") {
                onPolymarketOnboardingScreen { welcomeScreen.assertDoesNotExist() }
            }
        }
    }
}