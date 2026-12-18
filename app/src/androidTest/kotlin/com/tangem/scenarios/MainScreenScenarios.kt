package com.tangem.scenarios

import android.os.SystemClock
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import com.tangem.common.BaseTestCase
import com.tangem.common.constants.TestConstants.WAIT_UNTIL_TIMEOUT_LONG
import com.tangem.common.extensions.SwipeDirection
import com.tangem.common.extensions.clickWithAssertion
import com.tangem.common.extensions.extractText
import com.tangem.common.extensions.parseNumericBalance
import com.tangem.common.extensions.swipeVertical
import com.tangem.core.ui.test.MainScreenTestTags
import com.tangem.screens.MainScreenPageObject
import com.tangem.screens.onAddAndManageBottomSheet
import com.tangem.screens.onMainScreen
import com.tangem.screens.onOrganizeTokensScreen
import com.tangem.screens.onWarningBottomSheet
import io.qameta.allure.kotlin.Allure.step
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import java.math.BigDecimal

private const val ACCOUNT_EXPAND_ATTEMPTS = 3
private const val ACCOUNT_EXPAND_TIMEOUT_MILLIS = 5_000L
private const val BALANCE_RELOAD_TIMEOUT_MILLIS = 10_000L
private const val WALLET_UPDATE_DEBOUNCE_MILLIS = 10_000L
private val CRYPTO_AMOUNT_REGEX = """\d[\d,]*(\.\d+)?""".toRegex()

fun BaseTestCase.openOrganizeTokensScreen() {
    step("Swipe to 'Add & Manage' button") {
        swipeVertical(SwipeDirection.UP)
        swipeVertical(SwipeDirection.UP)
    }
    step("Click on 'Add & Manage' button") {
        onMainScreen { addAndManageButton().clickWithAssertion() }
    }
    step("Click on 'Organize tokens' button in bottom sheet") {
        onAddAndManageBottomSheet { organizeTokensButton.clickWithAssertion() }
    }
}

fun BaseTestCase.getMainScreenTokensOrder(): List<String> {
    var tokens: List<String> = emptyList()
    step("Read displayed token titles from 'Main' screen") {
        onMainScreen { collapseOnScreenPageHeader() }
        var previous: List<String> = emptyList()
        awaitSuccess(timeoutMillis = WAIT_UNTIL_TIMEOUT_LONG) {
            onMainScreen { tokens = getDisplayedTokenTitles() }
            val settled = tokens.isNotEmpty() && tokens == previous
            previous = tokens
            require(settled) { "Token list not settled yet: $tokens" }
        }
    }
    return tokens
}

fun BaseTestCase.waitUntilMainScreenTokenBalanceLoaded(tokenTitle: String) {
    awaitSuccess(timeoutMillis = WAIT_UNTIL_TIMEOUT_LONG) {
        var balance = ""
        onMainScreen { balance = tokenFiatAmountText(tokenTitle).extractText() }
        require(balance.any(Char::isDigit)) { "Balance for '$tokenTitle' is not loaded yet: '$balance'" }
    }
}

fun BaseTestCase.awaitLoadedTokenFiatBalance(tokenTitle: String): BigDecimal {
    var fiatBalance = BigDecimal.ZERO
    awaitSuccess {
        var balanceText = ""
        onMainScreen { balanceText = tokenFiatAmountInAnyAccount(tokenTitle).extractText() }
        if (balanceText.none(Char::isDigit)) {
            throw AssertionError("Fiat balance of '$tokenTitle' is not loaded yet: '$balanceText'")
        }
        fiatBalance = balanceText.parseNumericBalance()
    }
    return fiatBalance
}

fun BaseTestCase.awaitTokenCryptoAmountInAccount(accountName: String, tokenName: String, expectedAmount: String) {
    awaitSuccess(timeoutMillis = WAIT_UNTIL_TIMEOUT_LONG) {
        var amount: String? = null
        onMainScreen { amount = tokenCryptoAmountInAccount(accountName, tokenName) }
        if (amount?.contains(expectedAmount) != true) {
            throw AssertionError("'$tokenName' in '$accountName' shows '$amount' instead of '$expectedAmount'")
        }
    }
}

fun BaseTestCase.assertOrganizeTokensMatch(expectedTokens: List<String>) {
    step("Open 'Organize tokens' bottom-sheet") {
        onMainScreen { clickDisplayedAddAndManageButton() }
        onAddAndManageBottomSheet { organizeTokensButton.clickWithAssertion() }
    }
    step("Assert 'Organize tokens' list matches the main screen order") {
        onOrganizeTokensScreen {
            // Legacy rows append the symbol ("Bitcoin BTC"); redesigned rows are name-only, and a name may
            // itself contain a space ("POL (ex-MATIC)"). Match on name, tolerating a trailing symbol.
            val organizeTokens = getDisplayedTokenTitles()
            assertEquals(expectedTokens.size, organizeTokens.size)
            expectedTokens.zip(organizeTokens).forEach { (mainTitle, organizeTitle) ->
                assertTrue(
                    "Organize token '$organizeTitle' does not match main-screen title '$mainTitle'",
                    organizeTitle == mainTitle || organizeTitle.startsWith("$mainTitle "),
                )
            }
        }
    }
    step("Return to 'Main' screen") {
        onOrganizeTokensScreen { cancelButton.clickWithAssertion() }
    }
}

/**
 * Pulls the 'Main' screen to refresh.
 *
 * Compose Test gesture on purpose: the shared UiAutomator-based `pullToRefresh()` does not reach the
 * refresh container, so `onRefresh` never fires and nothing is re-fetched.
 */
fun BaseTestCase.pullToRefreshMainScreen() {
    composeTestRule.onNode(hasTestTag(MainScreenTestTags.SCREEN_CONTAINER))
        .performTouchInput {
            swipeDown(startY = 0f, endY = visibleSize.height.toFloat() * 6f, durationMillis = 800)
        }
    waitForIdle()
}

// The SDK debounces wallet updates for 10 s, so a pull right after the last update keeps the old balance.
fun BaseTestCase.waitForWalletUpdateDebounce() {
    val readyAt = SystemClock.elapsedRealtime() + WALLET_UPDATE_DEBOUNCE_MILLIS
    composeTestRule.waitUntil(timeoutMillis = WALLET_UPDATE_DEBOUNCE_MILLIS * 2) {
        SystemClock.elapsedRealtime() >= readyAt
    }
}

// A new hot wallet gets this one-off sheet once its balance turns positive, so it shows up only when that load wins.
fun BaseTestCase.closeFinishWalletActivationSheetIfShown() {
    var isShown = false
    onWarningBottomSheet { isShown = isFinishWalletActivationShown() }
    if (!isShown) return
    step("Click on 'Later' button") {
        onWarningBottomSheet { finishWalletActivationLaterButton.performClick() }
    }
    step("Assert 'Finalize wallet setup' sheet is not displayed") {
        awaitSuccess { onWarningBottomSheet { finishWalletActivationTitle.assertDoesNotExist() } }
    }
}

fun BaseTestCase.revealTokenInAccountOnMain(tokenName: String, accountName: String) {
    revealAccountContentOnMain(accountName, "token '$tokenName'") { isTokenOnScreenPage(tokenName) }
}

fun BaseTestCase.revealAccountTokensOnMain(accountName: String) {
    revealAccountContentOnMain(accountName, "its tokens") { hasTokenRowsOnScreenPage() }
}

// The expanded state of an account is persisted, so a click can collapse it instead; retry until the content shows.
private fun BaseTestCase.revealAccountContentOnMain(
    accountName: String,
    content: String,
    isRevealed: MainScreenPageObject.() -> Boolean,
) {
    fun isContentShown(): Boolean {
        var isShown = false
        onMainScreen { isShown = isRevealed() }
        return isShown
    }
    step("Collapse header") {
        onMainScreen { collapseOnScreenPageHeader() }
    }
    step("Expand account '$accountName' and reveal $content") {
        repeat(ACCOUNT_EXPAND_ATTEMPTS) {
            if (isContentShown()) return@step
            runCatching { onMainScreen { clickOnScreenAccountSection(accountName) } }
            runCatching { composeTestRule.waitUntil(ACCOUNT_EXPAND_TIMEOUT_MILLIS) { isContentShown() } }
        }
        if (!isContentShown()) throw AssertionError("Account '$accountName' does not show $content")
    }
}

fun BaseTestCase.readDisplayedTokenBalance(tokenName: String): BigDecimal {
    var balance: BigDecimal? = null
    step("Read '$tokenName' balance on 'Main' screen") {
        awaitAssert(timeoutMillis = WAIT_UNTIL_TIMEOUT_LONG) {
            balance = readDisplayedTokenBalanceOrNull(tokenName)
                ?: throw AssertionError("Balance of '$tokenName' is not loaded on 'Main' screen")
        }
    }
    return checkNotNull(balance)
}

fun BaseTestCase.pullToRefreshDisplayedWallet() {
    onMainScreen { pullToRefreshOnScreenPage() }
    waitForIdle()
}

fun BaseTestCase.refreshMainUntilTokenBalance(
    tokenName: String,
    expectation: String,
    condition: (BigDecimal) -> Boolean,
) {
    step("Refresh 'Main' until '$tokenName' balance $expectation") {
        // One pull can land before the switched balance mock reaches the app, so pull until the value changes.
        composeTestRule.waitUntil(timeoutMillis = WAIT_UNTIL_TIMEOUT_LONG) {
            closeFinishWalletActivationSheetIfShown()
            runCatching { pullToRefreshDisplayedWallet() }
            runCatching {
                composeTestRule.waitUntil(BALANCE_RELOAD_TIMEOUT_MILLIS) {
                    readDisplayedTokenBalanceOrNull(tokenName)?.let(condition) == true
                }
            }.isSuccess
        }
    }
}

private fun BaseTestCase.readDisplayedTokenBalanceOrNull(tokenName: String): BigDecimal? {
    var amountText: String? = null
    onMainScreen { amountText = onScreenTokenCryptoAmount(tokenName) }
    return amountText
        ?.let { CRYPTO_AMOUNT_REGEX.find(it)?.value }
        ?.replace(",", "")
        ?.toBigDecimalOrNull()
}