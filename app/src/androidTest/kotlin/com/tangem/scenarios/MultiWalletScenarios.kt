package com.tangem.scenarios

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import com.tangem.common.BaseTestCase
import com.tangem.common.constants.TestConstants.WAIT_UNTIL_TIMEOUT
import com.tangem.common.constants.TestConstants.WAIT_UNTIL_TIMEOUT_LONG
import com.tangem.common.constants.TestConstants.WAIT_UNTIL_TIMEOUT_VERY_LONG
import com.tangem.common.extensions.clickAndWaitFor
import com.tangem.common.extensions.clickWithAssertion
import com.tangem.common.extensions.isDisplayedSafely
import com.tangem.core.ui.test.MainScreenTestTags
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.settings.repositories.SettingsRepository
import com.tangem.screens.*
import com.tangem.tap.domain.sdk.mocks.MockContent
import com.tangem.tap.domain.sdk.mocks.MockProvider
import io.qameta.allure.kotlin.Allure.step
import kotlinx.coroutines.runBlocking

private fun BaseTestCase.chooseHardwareWalletInAddWalletSheet() {
    step("Assert 'Add wallet' sheet is displayed") {
        awaitSuccess { onAddWalletBottomSheet { cardOrRingRow.assertIsDisplayed() } }
    }
    step("Click on the hardware wallet option") {
        onAddWalletBottomSheet { cardOrRingRow.performClick() }
    }
}

/** [mockContent] must be set before the 'Add Wallet' click so the mocked card scan is used. */
fun BaseTestCase.addNewCardWallet(mockContent: MockContent) {
    step("Click 'More' button on TopBar") {
        onMainScreenTopBar { moreButton.clickWithAssertion() }
    }
    MockProvider.setMocks(mockContent)
    step("Click on 'Add Wallet' button") {
        onDetailsScreen { addWalletButton.clickWithAssertion() }
    }
    chooseHardwareWalletInAddWalletSheet()
    finishAddressSyncIfShown(or_ = hasTestTag(MainScreenTestTags.MORE_BUTTON))
    // Gate on the top-bar More button, not the container — the bottom Markets sheet can leave the container un-"displayed".
    step("Assert 'Main' screen is displayed with the new wallet") {
        composeTestRule.waitUntil(timeoutMillis = WAIT_UNTIL_TIMEOUT_VERY_LONG) {
            runCatching { onMainScreenTopBar { moreButton.assertIsDisplayed() } }.isSuccess
        }
    }
    // The added card is the newest pager page; its "Synchronize addresses" prompt is off-screen until swiped to.
    step("Synchronize the new card wallet's addresses") {
        composeTestRule.waitUntil(timeoutMillis = WAIT_UNTIL_TIMEOUT_LONG) {
            var shown = false
            onMainScreen { shown = synchronizeAddressesButton.isDisplayedSafely() }
            if (!shown) onMainScreen { swipeToAdjacentWallet(toPrevious = false) }
            shown
        }
        // A click on the freshly shown page can be lost, and derivation takes ~15 s, so re-click when it stays.
        val synchronized = (1..SYNC_ADDRESSES_CLICK_ATTEMPTS).any {
            waitForIdle()
            var shown = false
            onMainScreen { shown = synchronizeAddressesButton.isDisplayedSafely() }
            if (shown) onMainScreen { synchronizeAddressesButton.clickWithAssertion() }
            runCatching {
                composeTestRule.waitUntil(timeoutMillis = WAIT_UNTIL_TIMEOUT_LONG) {
                    var generated = false
                    onMainScreen { generated = !synchronizeAddressesButton.isDisplayedSafely() }
                    generated
                }
            }.isSuccess
        }
        check(synchronized) { "'Synchronize addresses' is still shown after $SYNC_ADDRESSES_CLICK_ATTEMPTS clicks" }
    }
}

fun BaseTestCase.addNewCardWalletWithoutSync(mockContent: MockContent) {
    step("Click 'More' button on TopBar") {
        onMainScreenTopBar { moreButton.clickWithAssertion() }
    }
    MockProvider.setMocks(mockContent)
    step("Click on 'Add Wallet' button") {
        onDetailsScreen { addWalletButton.clickWithAssertion() }
    }
    chooseHardwareWalletInAddWalletSheet()
    finishAddressSyncIfShown(or_ = hasTestTag(MainScreenTestTags.MORE_BUTTON))
    step("Assert 'Main' screen is displayed with the new wallet") {
        composeTestRule.waitUntil(timeoutMillis = WAIT_UNTIL_TIMEOUT_VERY_LONG) {
            runCatching { onMainScreenTopBar { moreButton.assertIsDisplayed() } }.isSuccess
        }
    }
}

fun BaseTestCase.clickDisplayedTokenOnMain(tokenName: String) {
    step("Click on token '$tokenName' on the visible wallet") {
        onMainScreen { clickDisplayedToken(tokenName) }
    }
}

fun BaseTestCase.switchToPreviousWallet() {
    step("Swipe wallet card to the previous wallet") {
        onMainScreen { swipeToAdjacentWallet(toPrevious = true) }
        awaitSuccess { onMainScreen { assertOnScreenPageSettled() } }
    }
}

fun BaseTestCase.switchToNextWallet() {
    step("Swipe wallet card to the next wallet") {
        onMainScreen { swipeToAdjacentWallet(toPrevious = false) }
        awaitSuccess { onMainScreen { assertOnScreenPageSettled() } }
    }
}

/** Picks a [token] the recipient [walletName] already holds, via the wallet tab. */
fun BaseTestCase.selectReceiveTokenOnWallet(token: String, walletName: String) {
    step("Click on 'Choose token' button") {
        onSwapTokenScreen { chooseTokenButton.performClick() }
    }
    step("Select wallet tab '$walletName'") {
        onBuyTokenScreen { walletTab(walletName).performClick() }
    }
    step("Click on token with name '$token'") {
        onBuyTokenScreen { tokenWithTitle(token).performClick() }
    }
}

fun BaseTestCase.selectTokenInAccountOnWalletTab(walletName: String, accountName: String, tokenName: String) {
    step("Select wallet tab '$walletName'") {
        awaitSuccess { onBuyTokenScreen { walletTab(walletName).assertIsDisplayed() } }
        onBuyTokenScreen { walletTab(walletName).performClick() }
    }
    // The tab and its token list come from one state update, so a selected tab means its list is shown.
    step("Assert wallet tab '$walletName' is selected") {
        awaitSuccess { onBuyTokenScreen { walletTab(walletName).assertIsSelected() } }
    }
    selectTokenInAccount(accountName = accountName, tokenName = tokenName)
}

// An expanded account shows a header that is not a token row, so only a collapsed one can be clicked open.
fun BaseTestCase.selectTokenInAccount(accountName: String, tokenName: String) {
    step("Expand account '$accountName' unless '$tokenName' is displayed") {
        awaitSuccess {
            onSwapSelectTokenScreen {
                if (!tokenWithName(tokenName).isDisplayedSafely()) tokenWithName(accountName).assertIsDisplayed()
            }
        }
        var isTokenShown = false
        onSwapSelectTokenScreen { isTokenShown = tokenWithName(tokenName).isDisplayedSafely() }
        if (!isTokenShown) {
            onSwapSelectTokenScreen {
                tokenWithName(accountName).clickAndWaitFor(composeTestRule) {
                    onSwapSelectTokenScreen { tokenWithName(tokenName).assertIsDisplayed() }
                }
            }
        }
    }
    step("Click on token '$tokenName'") {
        onSwapSelectTokenScreen { tokenWithName(tokenName).performClick() }
    }
}

/** Adds [token] to [recipientWalletName] which lacks it, via market search. */
fun BaseTestCase.addMissingReceiveTokenToWallet(token: String, recipientWalletName: String) {
    step("Click on 'Choose token' button") {
        onSwapTokenScreen { chooseTokenButton.performClick() }
    }
    step("Type '$token' in search field") {
        onSwapSelectTokenScreen {
            searchBarBlock.performClick()
            searchBarBlock.performTextInput(token)
        }
    }
    step("Click on market token '$token'") {
        composeTestRule.waitUntil(timeoutMillis = WAIT_UNTIL_TIMEOUT_LONG) {
            runCatching { onSwapSelectTokenScreen { marketsTokenWithName(token).performClick() } }.isSuccess
        }
    }
    step("Select recipient wallet '$recipientWalletName'") {
        composeTestRule.waitUntil(timeoutMillis = WAIT_UNTIL_TIMEOUT_LONG) {
            runCatching { onAddToPortfolioScreen { selectedWalletRow.performClick() } }.isSuccess
        }
        composeTestRule.waitUntil(timeoutMillis = WAIT_UNTIL_TIMEOUT_LONG) {
            runCatching { onAddToPortfolioScreen { walletOption(recipientWalletName).performClick() } }.isSuccess
        }
    }
    step("Select network '$token'") {
        composeTestRule.waitUntil(timeoutMillis = WAIT_UNTIL_TIMEOUT_LONG) {
            runCatching { onAddToPortfolioScreen { networkRow.performClick() } }.isSuccess
        }
        composeTestRule.waitUntil(timeoutMillis = WAIT_UNTIL_TIMEOUT_LONG) {
            runCatching { onAddToPortfolioScreen { networkOption(token).performClick() } }.isSuccess
        }
    }
    step("Click on 'Confirm' button") {
        onAddToPortfolioScreen { confirmButton.performClick() }
    }
}

private const val SYNC_ADDRESSES_CLICK_ATTEMPTS = 2

@OptIn(ExperimentalTestApi::class)
fun BaseTestCase.clickWalletOnWelcomeScreen(walletName: String) {
    composeTestRule.waitUntilAtLeastOneExists(hasText(walletName), timeoutMillis = WAIT_UNTIL_TIMEOUT)
    onWelcomeScreen { walletItem(walletName).performClick() }
}

fun BaseTestCase.lockWalletsByAutoLockTimer(
    userWalletsListRepository: UserWalletsListRepository,
    settingsRepository: SettingsRepository,
) {
    runBlocking {
        userWalletsListRepository.lockAllWallets().onLeft { throw AssertionError("Unable to lock wallets: $it") }
        settingsRepository.setShouldOpenWelcomeScreenOnResume(value = true)
    }
}