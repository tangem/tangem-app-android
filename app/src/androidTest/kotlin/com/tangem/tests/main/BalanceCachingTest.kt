package com.tangem.tests.main

import com.tangem.common.BaseTestCase
import com.tangem.common.constants.TestConstants.WAIT_UNTIL_TIMEOUT_LONG
import com.tangem.common.extensions.extractText
import com.tangem.common.extensions.parseNumericBalance
import com.tangem.common.utils.setWireMockScenarioState
import com.tangem.scenarios.openTokenDetailsFromTokenList
import com.tangem.scenarios.openMainScreen
import com.tangem.scenarios.pullToRefreshMainScreen
import com.tangem.scenarios.pullToRefreshTokenDetails
import com.tangem.scenarios.synchronizeAddresses
import com.tangem.scenarios.waitForWalletUpdateDebounce
import com.tangem.screens.onOutdatedDataBanner
import com.tangem.screens.onTokenDetailsScreen
import dagger.hilt.android.testing.HiltAndroidTest
import io.qameta.allure.kotlin.AllureId
import io.qameta.allure.kotlin.junit4.DisplayName
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

@HiltAndroidTest
class BalanceCachingTest : BaseTestCase() {

    @AllureId("140")
    @DisplayName("Balance caching: 'Balances may be outdated' banner displaying")
    @Test
    fun balanceCachingOutdatedBalancesBannerDisplayingTest() {
        val bitcoinBalanceScenario = "bitcoin_utxo"
        val bitcoinBalanceState = "BalanceError"
        val providersScenario = "networks_providers"
        val bitcoinMockOnlyState = "BitcoinMockOnly"

        // Bitcoin has five providers: a failing mock alone just makes the SDK fall through to the real ones.
        // The provider list is read at app launch, so it has to be selected before the app starts.
        setupHooks(
            additionalBeforeAppLaunchSection = {
                setWireMockScenarioState(providersScenario, bitcoinMockOnlyState)
            }
        ).run {
            step("Open 'Main Screen'") {
                openMainScreen()
            }
            step("Synchronize addresses") {
                synchronizeAddresses()
            }
            step("Set WireMock scenario: '$bitcoinBalanceScenario' to state: '$bitcoinBalanceState'") {
                setWireMockScenarioState(bitcoinBalanceScenario, bitcoinBalanceState)
            }
            step("Wait until the wallet can be updated again") { waitForWalletUpdateDebounce() }
            step("Pull to refresh to trigger a failing balance update over cached data") {
                pullToRefreshMainScreen()
            }
            step("Assert outdated balances notification is displayed") {
                flakySafely { onOutdatedDataBanner { message.assertIsDisplayed() } }
            }
        }
    }

    @AllureId("143")
    @DisplayName("Balance caching: Actions with tokens with outdated balances")
    @Test
    fun balanceCachingActionsWithTokensWithOutdatedBalancesTest() {
        val bitcoinBalanceScenario = "bitcoin_utxo"
        val bitcoinBalanceState = "BalanceError"
        val providersScenario = "networks_providers"
        val bitcoinMockOnlyState = "BitcoinMockOnly"
        val bitcoinBalanceUpdatedState = "Balance"
        val tokenWithOutdatedBalance = "Bitcoin"

        // Bitcoin has five providers: a failing mock alone just makes the SDK fall through to the real ones.
        // The provider list is read at app launch, so it has to be selected before the app starts.
        setupHooks(
            additionalBeforeAppLaunchSection = {
                setWireMockScenarioState(providersScenario, bitcoinMockOnlyState)
            }
        ).run {
            step("Open 'Main Screen'") {
                openMainScreen()
            }
            step("Synchronize addresses") {
                synchronizeAddresses()
            }
            step("Set WireMock scenario: '$bitcoinBalanceScenario' to state: '$bitcoinBalanceState'") {
                setWireMockScenarioState(bitcoinBalanceScenario, bitcoinBalanceState)
            }
            step("Wait until the wallet can be updated again") { waitForWalletUpdateDebounce() }
            step("Pull to refresh to trigger a failing balance update over cached data") {
                pullToRefreshMainScreen()
            }
            step("Click on '$tokenWithOutdatedBalance' token with outdated balance") {
                openTokenDetailsFromTokenList(tokenWithOutdatedBalance)
            }
            step("Assert 'Balances may be outdated' banner is displayed on 'Token details' screen") {
                flakySafely {
                    onOutdatedDataBanner {
                        title.assertIsDisplayed()
                        message.assertIsDisplayed()
                    }
                }
            }
            var outdatedFiatBalance = ""
            step("Read the outdated '$tokenWithOutdatedBalance' balance on 'Token details' screen") {
                onTokenDetailsScreen { outdatedFiatBalance = fiatBalance.extractText() }
            }
            step("Set WireMock scenario: '$bitcoinBalanceScenario' to state: '$bitcoinBalanceUpdatedState'") {
                setWireMockScenarioState(bitcoinBalanceScenario, bitcoinBalanceUpdatedState)
            }
            step("Wait until the wallet can be updated again") { waitForWalletUpdateDebounce() }
            step("Pull to refresh 'Token details' screen until the balance is updated") {
                flakySafely(WAIT_UNTIL_TIMEOUT_LONG, intervalMs = 2_000) {
                    pullToRefreshTokenDetails()
                    onTokenDetailsScreen {
                        val current = fiatBalance.extractText()
                        if (current == outdatedFiatBalance) {
                            throw AssertionError("Balance is still '$current' — the refresh has not landed yet")
                        }
                    }
                }
            }
            step("Assert 'Balances may be outdated' banner is not displayed on 'Token details' screen") {
                flakySafely {
                    onOutdatedDataBanner {
                        title.assertDoesNotExist()
                        message.assertDoesNotExist()
                    }
                }
            }
        }
    }

    @AllureId("144")
    @DisplayName("Balance caching: Correct balance displaying with active staking")
    @Test
    fun balanceCachingCorrectBalanceDisplayingWithStakingTest() {
        val tokenName = "POL (ex-MATIC)"
        val stakingEthScenario = "staking_eth_pol_balances"
        val stakingEthState = "Staked"
        var totalBalance = BigDecimal.ZERO
        var stakedAmount = BigDecimal.ZERO

        setupHooks().run {
            step("Set WireMock scenario: '$stakingEthScenario' to state: '$stakingEthState'") {
                setWireMockScenarioState(stakingEthScenario, stakingEthState)
            }

            step("Open 'Main Screen'") {
                openMainScreen()
            }
            step("Synchronize addresses") {
                synchronizeAddresses()
            }
            step("Click on '$tokenName' token") {
                openTokenDetailsFromTokenList(tokenName)
            }
            step("Get Total balance") {
                flakySafely {
                    onTokenDetailsScreen {
                        totalBalanceSwitcher.assertIsDisplayed()
                        totalBalance = fiatBalance.extractText().parseNumericBalance()
                    }
                }
            }
            step("Get staked amount") {
                flakySafely {
                    onTokenDetailsScreen {
                        stakingFiatAmount.assertIsDisplayed()
                        stakedAmount = stakingFiatAmount.extractText().parseNumericBalance()
                    }
                }
            }
            step("Assert Total balance != Staked amount") {
                assertTrue(
                    "Total balance $totalBalance and Staked amount $stakedAmount should not be equal",
                    totalBalance.compareTo(stakedAmount) != 0
                )
            }
        }
    }
}